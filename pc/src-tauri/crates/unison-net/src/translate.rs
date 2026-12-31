//! Traduction des paroles, seulement quand on la demande : celle donnée avec les paroles, sinon Google Traduction.
use std::collections::{HashMap, HashSet};
use std::sync::{Arc, Mutex};
use std::time::Duration;
use unison_core::lyrics::LyricLine;

/// L'adresse des extensions de Google : sans clé, une traduction par `q`, avec la langue reconnue.
const SERVER: &str = "https://translate.googleapis.com/translate_a/t";
/// Lignes envoyées à la fois.
const BATCH: usize = 100;
/// Lignes gardées en mémoire, toutes langues confondues.
const KEPT: usize = 10_000;

#[derive(Clone)]
pub struct Translator {
    http: reqwest::Client,
    server: String,
    /// Par langue et texte : un refrain, ou un titre réécouté, n'est pas redemandé.
    known: Arc<Mutex<HashMap<(String, String), String>>>,
}

impl Translator {
    pub fn new(http: reqwest::Client) -> Self {
        Self::with_server(http, SERVER.into())
    }

    pub fn with_server(http: reqwest::Client, server: String) -> Self {
        Self { http, server, known: Default::default() }
    }

    /// Une traduction par ligne ; `None` si la ligne est vide, ou déjà dans la langue `to`.
    pub async fn translate(&self, lines: &[LyricLine], to: &str) -> Result<Vec<Option<String>>, String> {
        let key = |text: &str| (to.to_string(), text.to_string());
        let missing: Vec<String> = {
            let (known, mut seen) = (self.known.lock().unwrap(), HashSet::new());
            lines
                .iter()
                .filter(|l| !l.translations.contains_key(to))
                .map(|l| l.text.trim())
                .filter(|t| t.chars().any(char::is_alphabetic) && !known.contains_key(&key(t)) && seen.insert(*t))
                .map(str::to_string)
                .collect()
        };
        for batch in missing.chunks(BATCH) {
            let translated = self.ask(batch, to).await?;
            let mut known = self.known.lock().unwrap();
            if known.len() > KEPT {
                known.clear();
            }
            known.extend(batch.iter().map(|t| key(t)).zip(translated));
        }
        let known = self.known.lock().unwrap();
        let translated = |l: &LyricLine| {
            let text = l.text.trim();
            let t = l.translations.get(to).or_else(|| known.get(&key(text)))?;
            (t.to_lowercase() != text.to_lowercase()).then(|| t.clone())
        };
        Ok(lines.iter().map(translated).collect())
    }

    async fn ask(&self, lines: &[String], to: &str) -> Result<Vec<String>, String> {
        let form: Vec<(&str, &str)> = lines.iter().map(|l| ("q", l.as_str())).collect();
        let sent = self.http.post(&self.server).query(&[("client", "gtx"), ("sl", "auto"), ("tl", to)]).form(&form).timeout(Duration::from_secs(10)).send().await;
        let answer = sent.and_then(|r| r.error_for_status()).map_err(|e| e.to_string())?;
        let answer: Vec<(String, String)> = answer.json().await.map_err(|e| e.to_string())?;
        if answer.len() != lines.len() {
            return Err("Réponse inattendue du traducteur".into());
        }
        // Une ligne déjà dans la bonne langue reste telle quelle, plutôt que reformulée.
        Ok(answer.into_iter().zip(lines).map(|((text, from), line)| if from == to { line.clone() } else { text }).collect())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use tokio::io::{AsyncReadExt, AsyncWriteExt};

    /// Répond `answer` à toutes les demandes, et note leur corps.
    async fn server(status: &'static str, answer: &'static str) -> (String, Arc<Mutex<Vec<String>>>) {
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        let asked: Arc<Mutex<Vec<String>>> = Default::default();
        let log = asked.clone();
        tokio::spawn(async move {
            while let Ok((mut socket, _)) = listener.accept().await {
                let (mut request, mut buf) = (String::new(), [0u8; 4096]);
                let body = loop {
                    let n = socket.read(&mut buf).await.unwrap();
                    request.push_str(&String::from_utf8_lossy(&buf[..n]));
                    let Some((head, body)) = request.split_once("\r\n\r\n") else { continue };
                    let length = head.to_lowercase().lines().find_map(|l| l.strip_prefix("content-length: ")?.parse::<usize>().ok()).unwrap_or(0);
                    if n == 0 || body.len() >= length {
                        break body.to_string();
                    }
                };
                log.lock().unwrap().push(body);
                let _ = socket.write_all(format!("HTTP/1.1 {status}\r\ncontent-length: {}\r\nconnection: close\r\n\r\n{answer}", answer.len()).as_bytes()).await;
            }
        });
        (url, asked)
    }

    fn lines(texts: &[&str]) -> Vec<LyricLine> {
        texts.iter().map(|t| LyricLine::plain(0, *t)).collect()
    }

    /// Chaque ligne garde sa traduction, les refrains ne partent qu'une fois, et rien n'est redemandé.
    #[tokio::test]
    async fn each_line_gets_its_translation_once() {
        let (url, asked) = server("200 OK", r#"[["Bonjour","en"],["Salut toi","fr"]]"#).await;
        let t = Translator::with_server(reqwest::Client::new(), url);
        let song = lines(&["Hello", "", "Salut à toi", "Hello", "♪"]);
        for _ in 0..2 {
            assert_eq!(t.translate(&song, "fr").await.unwrap(), [Some("Bonjour".into()), None, None, Some("Bonjour".into()), None]);
        }
        assert_eq!(*asked.lock().unwrap(), ["q=Hello&q=Salut+%C3%A0+toi"]);
    }

    /// Une traduction donnée avec les paroles suffit : rien n'est envoyé.
    #[tokio::test]
    async fn a_given_translation_is_used_as_is() {
        let t = Translator::with_server(reqwest::Client::new(), "http://127.0.0.1:1".into());
        let mut song = lines(&["안녕"]);
        song[0].translations.insert("en".into(), "Hi".into());
        assert_eq!(t.translate(&song, "en").await.unwrap(), [Some("Hi".into())]);
        assert!(t.translate(&song, "fr").await.is_err());
    }

    /// Une panne, ou une réponse décalée, n'affiche rien plutôt que la traduction d'une autre ligne.
    #[tokio::test]
    async fn a_bad_answer_is_an_error() {
        for (status, answer) in [("429 Too Many Requests", ""), ("200 OK", r#"[["Bonjour","en"]]"#), ("200 OK", "<html>")] {
            let (url, _) = server(status, answer).await;
            assert!(Translator::with_server(reqwest::Client::new(), url).translate(&lines(&["Hello", "World"]), "fr").await.is_err(), "{status}");
        }
    }

    #[test]
    fn apple_lyrics_keep_their_translations() {
        let ttml = r#"<tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><head><metadata><iTunesMetadata><translations>
            <translation type="subtitle" xml:lang="en-US"><text for="L2">Second <span ttm:role="x-bg">(oh)</span></text><text for="L1">First</text></translation></translations></iTunesMetadata></metadata></head>
            <body><div><p begin="1.0" end="2.0" itunes:key="L1"><span begin="1.0" end="2.0">하나</span></p><p begin="3.0" end="4.0" itunes:key="L2">둘</p><p begin="5.0" end="6.0" itunes:key="L3">셋</p></div></body></tt>"#;
        let given: Vec<_> = crate::lyrics::ttml::parse(ttml).into_iter().map(|l| l.translations.get("en").cloned()).collect();
        assert_eq!(given, [Some("First".into()), Some("Second".into()), None]);
    }
}
