//! Fournisseurs de paroles (BetterLyrics, LyricsPlus, NetEase, LRCLIB) et dépôt qui les interroge ensemble.
use serde::Deserialize;
use std::collections::{BTreeMap, HashMap, HashSet};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::Duration;
use tokio::sync::Mutex;
use unison_core::lyrics::{karaoke, lrc, norm_title, query, LyricLine, LyricWord, Lyrics};
use unison_core::model::Track;

const PROVIDER_TIMEOUT: Duration = Duration::from_secs(9);
const UA: &str = "Unison/1.0 (lecteur de paroles)";
const BROWSER_UA: &str = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/140 Safari/537.36";

#[derive(Default, Debug)]
pub struct Found {
    pub best: Option<Lyrics>,
    /// Repli : paroles à la ligne (NetEase) ou texte simple (LRCLIB).
    pub fallback: Option<Lyrics>,
}

/// Réponses qui veulent dire « pas de paroles pour ce titre », et non « service en panne ».
const NOT_FOUND: [u16; 4] = [400, 404, 410, 422];

fn fits_duration(lines: &[LyricLine], track: &Track) -> bool {
    track.duration_ms <= 0 || lines.last().map(|l| l.time_ms).unwrap_or(0) <= track.duration_ms + 10_000
}

fn enough(lines: &[LyricLine]) -> bool {
    lines.iter().filter(|l| !l.text.trim().is_empty()).count() >= 3
}

fn word_lyrics(lines: Vec<LyricLine>, source: &str) -> Lyrics {
    let ws = lines.iter().any(|l| l.words.is_some());
    Lyrics { lines, synced: true, source: source.into(), word_synced: ws }
}

/// QQ Music met les auteurs en première ligne (« Tate McRae/Ryan Tedder/… »).
fn is_credits(text: &str) -> bool {
    let names: Vec<&str> = text.split('/').collect();
    names.len() >= 3 && names[1..].iter().all(|n| n.starts_with(|c: char| !c.is_whitespace())) && !names[0].ends_with(char::is_whitespace)
}

// ---------- TTML (Apple Music) ----------

pub mod ttml {
    use super::*;

    pub fn time(value: &str) -> Option<i64> {
        let v = value.trim().trim_end_matches('s');
        if v.is_empty() {
            return None;
        }
        let parts: Vec<&str> = v.split(':').collect();
        let seconds: f64 = parts.last()?.parse().ok()?;
        let minutes: i64 = if parts.len() >= 2 { parts[parts.len() - 2].parse().ok()? } else { 0 };
        let hours: i64 = if parts.len() >= 3 { parts[parts.len() - 3].parse().ok()? } else { 0 };
        Some((hours * 3600 + minutes * 60) * 1000 + (seconds * 1000.0).round() as i64)
    }

    fn is_bg(e: roxmltree::Node) -> bool {
        e.attributes().any(|a| a.name() == "role" && a.value() == "x-bg")
    }

    fn collect(node: roxmltree::Node, runs: &mut Vec<LyricWord>) {
        for child in node.children() {
            if child.is_text() {
                let t = child.text().unwrap_or("");
                if t.chars().any(char::is_whitespace) {
                    if let Some(last) = runs.last_mut() {
                        if !last.text.ends_with(' ') {
                            last.text.push(' ');
                        }
                    }
                }
            } else if child.is_element() {
                if is_bg(child) {
                    continue;
                }
                let begin = child.attribute("begin").and_then(time);
                let end = child.attribute("end").and_then(time);
                let has_spans = child.descendants().skip(1).any(|d| d.is_element() && d.tag_name().name() == "span");
                if let (Some(b), false) = (begin, has_spans) {
                    let t: String = child.descendants().filter(|d| d.is_text()).filter_map(|d| d.text()).collect();
                    if !t.is_empty() {
                        runs.push(LyricWord { start_ms: b, end_ms: end.unwrap_or(b + 1).max(b + 1), text: t });
                    }
                } else {
                    collect(child, runs);
                }
            }
        }
    }

    /// L'attribut `name`, quel que soit son espace de noms (`itunes:key`, `xml:lang`).
    fn attribute<'a>(e: roxmltree::Node<'a, '_>, name: &str) -> Option<&'a str> {
        e.attributes().find(|a| a.name() == name).map(|a| a.value())
    }

    /// Les traductions de l'en-tête : pour chaque ligne (`itunes:key`), son texte par langue.
    fn translations(doc: &roxmltree::Document) -> HashMap<String, BTreeMap<String, String>> {
        let mut out: HashMap<String, BTreeMap<String, String>> = HashMap::new();
        for t in doc.descendants().filter(|n| n.tag_name().name() == "translation") {
            let Some(language) = attribute(t, "lang").and_then(|l| l.split('-').next()) else { continue };
            for line in t.children().filter(|n| n.tag_name().name() == "text") {
                let Some(key) = line.attribute("for") else { continue };
                let sung = line.descendants().filter(|d| d.is_text() && !d.ancestors().any(is_bg));
                let text = sung.filter_map(|d| d.text()).collect::<String>().split_whitespace().collect::<Vec<_>>().join(" ");
                if !text.is_empty() {
                    out.entry(key.into()).or_default().insert(language.to_lowercase(), text);
                }
            }
        }
        out
    }

    pub fn parse(text: &str) -> Vec<LyricLine> {
        let Ok(doc) = roxmltree::Document::parse(text) else { return vec![] };
        let given = translations(&doc);
        let mut out = vec![];
        for p in doc.descendants().filter(|n| n.is_element() && n.tag_name().name() == "p") {
            let Some(begin) = p.attribute("begin").and_then(time) else { continue };
            let mut runs = vec![];
            collect(p, &mut runs);
            let translations = attribute(p, "key").and_then(|k| given.get(k)).cloned().unwrap_or_default();
            match karaoke::trimmed(runs) {
                Some(words) => {
                    let t: String = words.iter().map(|w| w.text.as_str()).collect();
                    out.push(LyricLine { time_ms: begin.min(words[0].start_ms), text: t, words: Some(words), translations });
                }
                None => {
                    let t: String = p.descendants().filter(|d| d.is_text()).filter_map(|d| d.text()).collect();
                    out.push(LyricLine { translations, ..LyricLine::plain(begin, t.split_whitespace().collect::<Vec<_>>().join(" ")) });
                }
            }
        }
        out.retain(|l| !l.text.trim().is_empty());
        out.sort_by_key(|l| l.time_ms);
        out
    }
}

// ---------- fournisseurs ----------

#[derive(Clone)]
pub struct Providers {
    http: reqwest::Client,
    lyricsplus_good: Arc<Mutex<Option<String>>>,
    /// Un service n'a pas répondu (coupure, panne) pendant cette recherche.
    failed: Arc<AtomicBool>,
}

const PLUS_MIRRORS: [&str; 2] = ["https://lyricsplus.prjktla.my.id", "https://lyricsplus.binimum.org"];

impl Providers {
    pub fn new(http: reqwest::Client) -> Self {
        Self { http, lyricsplus_good: Default::default(), failed: Default::default() }
    }

    /// Les mêmes services, pour une recherche qui note ses propres pannes.
    fn for_search(&self) -> Self {
        Self { failed: Default::default(), ..self.clone() }
    }

    /// Le texte à `url`, ou `None` si le service n'a rien. Une coupure ou une panne donne aussi `None`, mais se note
    /// dans `failed`.
    async fn get_text(&self, url: &str, params: &[(&str, String)], ua: &str) -> Option<String> {
        let sent = self.http.get(url).query(params).header("User-Agent", ua).timeout(Duration::from_secs(8)).send().await;
        let text = match sent {
            Ok(r) if NOT_FOUND.contains(&r.status().as_u16()) => return None,
            Ok(r) if r.status().is_success() => r.text().await.ok(),
            _ => None,
        };
        if text.is_none() {
            self.failed.store(true, Ordering::Relaxed);
        }
        text
    }

    pub async fn better_lyrics(&self, t: &Track) -> Option<Found> {
        let mut p: Vec<(&str, String)> = vec![("s", t.title.clone()), ("a", t.artist.clone())];
        if t.duration_ms > 0 {
            p.push(("d", (t.duration_ms / 1000).to_string()));
        }
        if !t.album.trim().is_empty() {
            p.push(("al", t.album.clone()));
        }
        let body = self.get_text("https://lyrics-api.boidu.dev/getLyrics", &p, BROWSER_UA).await?;
        #[derive(Deserialize)]
        struct R {
            ttml: Option<String>,
        }
        let ttml = serde_json::from_str::<R>(&body).ok()?.ttml?;
        let lines = ttml::parse(&ttml);
        (enough(&lines) && fits_duration(&lines, t)).then(|| Found { best: Some(word_lyrics(lines, "BetterLyrics")), fallback: None })
    }

    async fn plus_fetch(&self, host: &str, t: &Track) -> Option<Lyrics> {
        let mut p: Vec<(&str, String)> = vec![("title", t.title.clone()), ("artist", t.artist.clone())];
        if t.duration_ms > 0 {
            p.push(("duration", (t.duration_ms / 1000).to_string()));
        }
        if !t.album.trim().is_empty() {
            p.push(("album", t.album.clone()));
        }
        let body = self.get_text(&format!("{host}/v2/lyrics/get"), &p, BROWSER_UA).await?;
        #[derive(Deserialize)]
        struct Syl {
            time: Option<i64>,
            duration: Option<i64>,
            text: Option<String>,
        }
        #[derive(Deserialize)]
        struct Line {
            time: Option<i64>,
            text: Option<String>,
            syllabus: Option<Vec<Syl>>,
        }
        #[derive(Deserialize)]
        struct R {
            lyrics: Option<Vec<Line>>,
        }
        let r: R = serde_json::from_str(&body).ok()?;
        let mut lines: Vec<LyricLine> = vec![];
        for line in r.lyrics.unwrap_or_default() {
            let Some(start) = line.time else { continue };
            let runs: Vec<LyricWord> = line
                .syllabus
                .unwrap_or_default()
                .into_iter()
                .filter_map(|s| {
                    let t = s.time?;
                    Some(LyricWord { start_ms: t, end_ms: t + s.duration.unwrap_or(0).max(1), text: s.text? })
                })
                .collect();
            if let Some(words) = karaoke::trimmed(runs) {
                let text: String = words.iter().map(|w| w.text.as_str()).collect();
                lines.push(LyricLine { time_ms: start.min(words[0].start_ms), text, words: Some(words), ..Default::default() });
            } else if let Some(t) = line.text.filter(|t| !t.trim().is_empty()) {
                lines.push(LyricLine::plain(start, t.trim()));
            }
        }
        lines.sort_by_key(|l| l.time_ms);
        if lines.first().is_some_and(|l| is_credits(&l.text)) {
            lines.remove(0);
        }
        (enough(&lines) && fits_duration(&lines, t)).then(|| word_lyrics(lines, "LyricsPlus"))
    }

    pub async fn lyrics_plus(&self, t: &Track) -> Option<Found> {
        let good = self.lyricsplus_good.lock().await.clone();
        let mut hosts: Vec<String> = PLUS_MIRRORS.iter().map(|s| s.to_string()).collect();
        if let Some(g) = good {
            hosts.retain(|h| h != &g);
            hosts.insert(0, g);
        }
        let mut pending: futures::stream::FuturesUnordered<_> = hosts
            .into_iter()
            .map(|h| async move { (h.clone(), self.plus_fetch(&h, t).await) })
            .collect();
        use futures::StreamExt;
        while let Some((host, res)) = pending.next().await {
            if let Some(l) = res {
                *self.lyricsplus_good.lock().await = Some(host);
                return Some(Found { best: Some(l), fallback: None });
            }
        }
        None
    }

    pub async fn netease(&self, t: &Track) -> Option<Found> {
        let q = format!("{} {}", t.title, t.artist);
        let body = self.get_text(
            "https://music.163.com/api/search/get",
            &[("s", q), ("type", "1".into()), ("limit", "15".into())],
            BROWSER_UA,
        )
        .await?;
        #[derive(Deserialize, Default)]
        struct Artist {
            #[serde(default)]
            name: String,
        }
        #[derive(Deserialize, Default)]
        struct Song {
            #[serde(default)]
            id: i64,
            #[serde(default)]
            name: String,
            #[serde(default)]
            artists: Vec<Artist>,
            #[serde(default)]
            duration: i64,
        }
        #[derive(Deserialize, Default)]
        struct Res {
            #[serde(default)]
            songs: Vec<Song>,
        }
        #[derive(Deserialize)]
        struct Search {
            result: Option<Res>,
        }
        #[derive(Deserialize)]
        struct L {
            lyric: Option<String>,
        }
        #[derive(Deserialize)]
        struct LR {
            lrc: Option<L>,
            yrc: Option<L>,
        }
        let songs = serde_json::from_str::<Search>(&body).ok()?.result.unwrap_or_default().songs;
        let want = norm_title(&t.title);
        let artist = norm_title(&t.artist);
        let mut best: Vec<&Song> = songs
            .iter()
            .filter(|s| norm_title(&s.name) == want)
            .filter(|s| {
                artist.is_empty()
                    || s.artists.iter().any(|a| {
                        let n = norm_title(&a.name);
                        n.contains(&artist) || artist.contains(&n)
                    })
            })
            .collect();
        if t.duration_ms > 0 {
            best.sort_by_key(|s| (s.duration - t.duration_ms).abs());
        }
        let mut found = Found::default();
        for song in best.into_iter().take(3) {
            if t.duration_ms > 0 && (song.duration - t.duration_ms).abs() > 10_000 {
                continue;
            }
            let Some(txt) = self.get_text(
                "https://music.163.com/api/song/lyric/v1",
                &[("id", song.id.to_string()), ("lv", "1".into()), ("yv", "1".into())],
                BROWSER_UA,
            )
            .await
            else {
                continue;
            };
            let Ok(resp) = serde_json::from_str::<LR>(&txt) else { continue };
            if let Some(yrc) = resp.yrc.and_then(|l| l.lyric).filter(|s| !s.trim().is_empty()) {
                let mut lines = lrc::parse_yrc(&yrc);
                lines.retain(|l| !lrc::is_credit(&l.text));
                if enough(&lines) {
                    found.best = Some(Lyrics { lines, synced: true, source: "NetEase".into(), word_synced: true });
                    return Some(found);
                }
            }
            if found.fallback.is_some() {
                continue;
            }
            if let Some(l) = resp.lrc.and_then(|l| l.lyric).filter(|s| !s.trim().is_empty()) {
                let mut lines = lrc::parse(&l);
                lines.retain(|l| !lrc::is_credit(&l.text));
                if enough(&lines) {
                    found.fallback = Some(Lyrics { lines, synced: true, source: "NetEase".into(), word_synced: false });
                }
            }
        }
        (found.best.is_some() || found.fallback.is_some()).then_some(found)
    }

    pub async fn lrclib(&self, t: &Track) -> Option<Found> {
        #[derive(Deserialize, Clone, Default)]
        #[serde(rename_all = "camelCase")]
        struct Item {
            track_name: Option<String>,
            duration: Option<f64>,
            #[serde(default)]
            instrumental: bool,
            plain_lyrics: Option<String>,
            synced_lyrics: Option<String>,
        }
        let seconds = t.duration_ms / 1000;
        let mut p: Vec<(&str, String)> = vec![("artist_name", t.artist.clone()), ("track_name", t.title.clone())];
        if !t.album.trim().is_empty() {
            p.push(("album_name", t.album.clone()));
        }
        if seconds > 0 {
            p.push(("duration", seconds.to_string()));
        }
        let exact = self.get_text("https://lrclib.net/api/get", &p, UA).await.and_then(|b| serde_json::from_str::<Item>(&b).ok());
        let mut candidates: Vec<Item> = vec![];
        let need_search = exact.as_ref().is_none_or(|e| e.synced_lyrics.as_deref().is_none_or(|s| s.trim().is_empty()));
        if let Some(e) = exact {
            candidates.push(e);
        }
        if need_search {
            if let Some(b) =
                self.get_text("https://lrclib.net/api/search", &[("track_name", t.title.clone()), ("artist_name", t.artist.clone())], UA).await
            {
                if let Ok(items) = serde_json::from_str::<Vec<Item>>(&b) {
                    candidates.extend(items);
                }
            }
        }
        let want = norm_title(&t.title);
        let mut ranked: Vec<Item> = candidates
            .into_iter()
            .filter(|c| {
                let n = norm_title(c.track_name.as_deref().unwrap_or(""));
                n == want || n.starts_with(&want) || want.starts_with(&n)
            })
            .collect();
        if seconds > 0 {
            ranked.sort_by(|a, b| {
                let da = a.duration.map(|d| (d - seconds as f64).abs()).unwrap_or(0.0);
                let db = b.duration.map(|d| (d - seconds as f64).abs()).unwrap_or(0.0);
                da.partial_cmp(&db).unwrap_or(std::cmp::Ordering::Equal)
            });
            ranked.retain(|c| c.duration.is_none_or(|d| (d - seconds as f64).abs() <= 8.0));
        }
        if let Some(item) = ranked.iter().find(|i| i.synced_lyrics.as_deref().is_some_and(|s| !s.trim().is_empty())) {
            let lines = lrc::parse(item.synced_lyrics.as_deref().unwrap());
            if !lines.is_empty() {
                return Some(Found { best: Some(word_lyrics(lines, "LRCLIB")), fallback: None });
            }
        }
        let mut found = Found::default();
        if let Some(item) = ranked.iter().find(|i| i.plain_lyrics.as_deref().is_some_and(|s| !s.trim().is_empty())) {
            found.fallback = Some(Lyrics { lines: lrc::plain(item.plain_lyrics.as_deref().unwrap()), synced: false, source: "LRCLIB".into(), word_synced: false });
        }
        if ranked.iter().any(|i| i.instrumental) {
            found.fallback = Some(Lyrics { lines: vec![], synced: false, source: "LRCLIB".into(), word_synced: false });
        }
        found.fallback.is_some().then_some(found)
    }
}

// ---------- dépôt ----------

#[derive(Clone)]
pub struct LyricsRepository {
    providers: Providers,
    cache: Arc<Mutex<HashMap<String, Lyrics>>>,
    missing: Arc<Mutex<HashSet<String>>>,
    translator: crate::translate::Translator,
}

impl LyricsRepository {
    pub fn new(http: reqwest::Client) -> Self {
        Self { translator: crate::translate::Translator::new(http.clone()), providers: Providers::new(http), cache: Default::default(), missing: Default::default() }
    }

    /// La traduction en `to` de chaque ligne de [`Self::lyrics_for`], ou `None` pour celles qui n'en ont pas besoin.
    pub async fn translate(&self, track: &Track, to: &str) -> Result<Vec<Option<String>>, String> {
        match self.lyrics_for(track).await {
            Some(l) => self.translator.translate(&l.lines, to).await,
            None => Ok(vec![]),
        }
    }

    pub async fn lyrics_for(&self, track: &Track) -> Option<Lyrics> {
        if let Some(l) = self.cache.lock().await.get(&track.id) {
            return Some(l.clone());
        }
        if self.missing.lock().await.contains(&track.id) {
            return None;
        }
        let q = query::clean(track);
        let providers = self.providers.for_search();
        let mut handles = vec![];
        for which in 0..4u8 {
            let p = providers.clone();
            let q = q.clone();
            handles.push(tokio::spawn(async move {
                let fut = async {
                    match which {
                        0 => p.better_lyrics(&q).await,
                        1 => p.lyrics_plus(&q).await,
                        2 => p.netease(&q).await,
                        _ => p.lrclib(&q).await,
                    }
                };
                let answer = tokio::time::timeout(PROVIDER_TIMEOUT, fut).await;
                if answer.is_err() {
                    p.failed.store(true, Ordering::Relaxed);
                }
                answer.ok().flatten()
            }));
        }
        let mut answers: Vec<Lyrics> = vec![];
        let mut fallbacks: Vec<Lyrics> = vec![];
        let mut winner: Option<Lyrics> = None;
        let mut failed = false;
        for i in 0..handles.len() {
            match (&mut handles[i]).await {
                Ok(Some(f)) => {
                    if let Some(b) = f.best {
                        if b.word_synced && !karaoke::doubtful(&b) {
                            winner = Some(b);
                            break;
                        }
                        answers.push(b);
                    }
                    fallbacks.extend(f.fallback);
                }
                Ok(None) => {}
                Err(_) => failed = true,
            }
        }
        for h in &handles {
            h.abort();
        }
        // Des paroles douteuses (réparées ensuite) ne servent que faute d'autres paroles synchronisées.
        let found = winner
            .or_else(|| answers.iter().find(|l| l.synced && !karaoke::doubtful(l)).cloned())
            .or_else(|| fallbacks.iter().find(|l| l.synced).cloned())
            .or_else(|| answers.into_iter().find(|l| l.synced))
            .or_else(|| fallbacks.into_iter().next());
        match found {
            Some(l) => {
                let l = if l.synced { karaoke::with_interludes(karaoke::complete(l)) } else { l };
                self.cache.lock().await.insert(track.id.clone(), l.clone());
                Some(l)
            }
            None => {
                // Sans réseau ou service en panne, « introuvable » n'est pas définitif : on réessaiera.
                if !failed && !providers.failed.load(Ordering::Relaxed) {
                    self.missing.lock().await.insert(track.id.clone());
                }
                None
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Répond `status` à toutes les demandes.
    async fn server(status: &'static str) -> String {
        use tokio::io::{AsyncReadExt, AsyncWriteExt};
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        tokio::spawn(async move {
            while let Ok((mut socket, _)) = listener.accept().await {
                let _ = socket.read(&mut [0u8; 4096]).await;
                let _ = socket.write_all(format!("HTTP/1.1 {status}\r\ncontent-length: 0\r\nconnection: close\r\n\r\n").as_bytes()).await;
            }
        });
        url
    }

    #[tokio::test]
    async fn a_missing_answer_is_told_apart_from_an_outage() {
        for (status, failed) in [("404 Not Found", false), ("200 OK", false), ("503 Service Unavailable", true), ("429 Too Many Requests", true)] {
            let p = Providers::new(reqwest::Client::new());
            p.get_text(&server(status).await, &[], UA).await;
            assert_eq!(p.failed.load(Ordering::Relaxed), failed, "{status}");
        }
    }

    /// Sans réseau, le titre n'est pas retenu comme « sans paroles ».
    #[tokio::test]
    async fn an_outage_is_not_remembered() {
        let http = reqwest::Client::builder().proxy(reqwest::Proxy::all("http://127.0.0.1:1").unwrap()).build().unwrap();
        let repo = LyricsRepository::new(http);
        let track = Track { id: "a".into(), title: "A".into(), artist: "B".into(), ..Default::default() };
        assert!(repo.lyrics_for(&track).await.is_none());
        assert!(repo.missing.lock().await.is_empty());
    }
}
