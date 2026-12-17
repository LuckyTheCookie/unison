//! Qobuz, source lossless intégrée (dans l'esprit de Flacora). La recherche passe par Jumo-DL
//! (`jumo-dl.pages.dev`, API keyless qui relaie les objets Qobuz natifs) ; l'adresse directe du fichier FLAC
//! vient de dabmusic (`dabmusic.xyz/api`, keyless aussi). Mêmes identifiants de titres que l'app Android
//! (`src:qobuz::id`, l'identifiant numérique Qobuz) et même comportement : la source sait seulement chercher
//! des titres et donner leur flux, le catalogue reste celui de YouTube Music.
//!
//! Aucune API Qobuz « sans compte » n'est stable dans le temps (les tokens partagés se font bloquer) : les deux
//! adresses de base sont donc des constantes, qu'un proxy compatible peut remplacer sans toucher au reste.
use crate::addon::{self, StreamInfo};
use crate::matcher;
use serde_json::Value;
use unison_core::model::Track;

/// Identifiant de la source, réservé : une source importée ne peut pas le prendre.
pub const ID: &str = "qobuz";
pub const NAME: &str = "Qobuz";

/// Recherche : Jumo-DL renvoie des objets Qobuz natifs (`tracks.items`), sans clé — mais vérifie Referer et
/// User-Agent, qu'on envoie donc comme un navigateur.
const SEARCH_BASE: &str = "https://jumo-dl.pages.dev";
const SEARCH_REFERER: &str = "https://jumo-dl.pages.dev/";
const SEARCH_UA: &str =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/144.0.0.0 Safari/537.36";
/// Flux : dabmusic donne l'adresse directe du fichier FLAC à partir de l'identifiant Qobuz, sans clé.
const STREAM_BASE: &str = "https://dabmusic.xyz/api";

/// Qualité Qobuz (format_id) : 27 = FLAC 24 bits jusqu'à 192 kHz ; 5 = MP3 320 (économie de données ; 6 = FLAC 16 bits CD).
pub const BEST_QUALITY: &str = "27";
pub const LOW_QUALITY: &str = "5";

const MAX_QUERY: usize = 200;
const MAX_BYTES: usize = 2 * 1024 * 1024;

/// Les identifiants de titres Qobuz sont numériques.
fn valid_id(t: &str) -> bool {
    !t.is_empty() && t.len() <= 20 && t.bytes().all(|b| b.is_ascii_digit())
}

fn clean(s: &str) -> String {
    s.chars().filter(|c| !c.is_control()).take(300).collect::<String>().trim().to_string()
}

/// Un titre à partir d'un objet Qobuz natif (`tracks.items[i]`).
fn track_of(o: &Value) -> Option<Track> {
    let id = o.get("id").and_then(|v| v.as_i64().map(|n| n.to_string()).or_else(|| v.as_str().map(String::from)))?;
    if !valid_id(&id) {
        return None;
    }
    let title_base = clean(o.get("title").and_then(Value::as_str)?);
    if title_base.is_empty() {
        return None;
    }
    let version = o.get("version").and_then(Value::as_str).map(clean).filter(|v| !v.is_empty());
    let title = match version {
        Some(v) => format!("{title_base} ({v})"),
        None => title_base,
    };
    let album = o.get("album");
    let artist = o
        .pointer("/performer/name")
        .and_then(Value::as_str)
        .or_else(|| o.pointer("/artist/name").and_then(Value::as_str))
        .or_else(|| album.and_then(|a| a.pointer("/artist/name")).and_then(Value::as_str))
        .map(clean)
        .unwrap_or_default();
    let seconds = o.get("duration").and_then(Value::as_f64).unwrap_or(0.0) as i64;
    let cover = album
        .and_then(|a| a.get("image"))
        .and_then(|img| ["large", "small", "thumbnail"].iter().find_map(|k| img.get(*k).and_then(Value::as_str)))
        .filter(|u| u.starts_with("https://") && u.len() <= 2048)
        .unwrap_or("")
        .to_string();
    Some(Track {
        id: addon::make_id(ID, &id),
        title,
        artist,
        album: clean(album.and_then(|a| a.get("title")).and_then(Value::as_str).unwrap_or("")),
        cover,
        duration_ms: seconds.clamp(0, 24 * 3_600) * 1000,
        explicit: o.get("parental_warning").and_then(Value::as_bool).unwrap_or(false),
    })
}

/// Titres lus de la réponse de recherche de Jumo-DL (`{ "tracks": { "items": [...] } }`).
pub fn parse_search(text: &str) -> Result<Vec<Track>, String> {
    let root: Value = serde_json::from_str(text).map_err(|_| "Réponse de Qobuz illisible".to_string())?;
    let items = root
        .pointer("/tracks/items")
        .and_then(Value::as_array)
        .or_else(|| root.get("items").and_then(Value::as_array))
        .ok_or("Réponse de Qobuz sans titres")?;
    let mut seen = std::collections::HashSet::new();
    Ok(items.iter().filter_map(track_of).filter(|t| seen.insert(t.id.clone())).take(addon::MAX_TRACKS).collect())
}

/// Adresse du fichier lue de la réponse de dabmusic (`{ "url": "https://…" }`). Le codec est le MP3 en économie de
/// données ([`LOW_QUALITY`]) ou ce qu'annonce `mime_type`, sinon du FLAC — le décodage, lui, devine seul le format.
pub fn parse_stream(text: &str, quality: &str) -> Result<StreamInfo, String> {
    let o: Value = serde_json::from_str(text).map_err(|_| "Réponse de flux illisible".to_string())?;
    if let Some(e) = o.get("error").and_then(Value::as_str) {
        return Err(clean(e));
    }
    let raw = o
        .get("url")
        .and_then(Value::as_str)
        .or_else(|| o.pointer("/data/url").and_then(Value::as_str))
        .ok_or("Flux Qobuz sans adresse")?;
    let url = addon::check_stream_url(raw).ok_or("Adresse de flux refusée")?;
    let mime = o.get("mime_type").and_then(Value::as_str).unwrap_or("").to_lowercase();
    let codec = if mime.ends_with("/flac") {
        "flac"
    } else if mime.contains("mpeg") || mime.ends_with("/mp3") || quality == LOW_QUALITY {
        "mp3"
    } else {
        "flac"
    };
    Ok(StreamInfo { url, headers: vec![], codec: codec.into() })
}

#[derive(Clone)]
pub struct Qobuz {
    http: reqwest::Client,
}

impl Qobuz {
    pub fn new(http: reqwest::Client) -> Self {
        Self { http }
    }

    async fn get(&self, url: String, browser_like: bool) -> Result<String, String> {
        let mut req = self.http.get(url).timeout(std::time::Duration::from_secs(12)).header("Accept", "application/json");
        if browser_like {
            req = req.header("Referer", SEARCH_REFERER).header("User-Agent", SEARCH_UA);
        }
        let r = req.send().await.map_err(|e| e.to_string())?;
        if !r.status().is_success() {
            return Err(format!("Qobuz a répondu {}", r.status()));
        }
        if r.content_length().is_some_and(|l| l > MAX_BYTES as u64) {
            return Err("Réponse trop volumineuse".into());
        }
        // Lu morceau par morceau : une réponse sans Content-Length ne peut pas dépasser la limite en mémoire.
        let mut r = r;
        let mut b = Vec::new();
        while let Some(chunk) = r.chunk().await.map_err(|e| e.to_string())? {
            if b.len() + chunk.len() > MAX_BYTES {
                return Err("Réponse trop volumineuse".into());
            }
            b.extend_from_slice(&chunk);
        }
        String::from_utf8(b).map_err(|_| "Réponse illisible".into())
    }

    pub async fn search(&self, query: &str) -> Result<Vec<Track>, String> {
        let q: String = query.trim().chars().take(MAX_QUERY).collect();
        if q.is_empty() {
            return Ok(vec![]);
        }
        let url = format!("{SEARCH_BASE}/search?query={}&offset=0&limit=50&region=NZ", urlencoding::encode(&q));
        parse_search(&self.get(url, true).await?)
    }

    pub async fn stream(&self, id: &str, quality: &str) -> Result<StreamInfo, String> {
        if !valid_id(id) {
            return Err("Titre Qobuz invalide".into());
        }
        let url = format!("{STREAM_BASE}/stream?trackId={id}&quality={quality}");
        parse_stream(&self.get(url, false).await?, quality)
    }

    /// Flux du même enregistrement que `t` (un titre d'une autre source), si Qobuz l'a.
    pub async fn find(&self, t: &Track, quality: &str) -> Option<StreamInfo> {
        for q in matcher::queries(t) {
            if let Some(hit) = matcher::best(t, self.search(&q).await.ok()?) {
                return self.stream(addon::split_id(&hit.id)?.1, quality).await.ok();
            }
        }
        None
    }
}
