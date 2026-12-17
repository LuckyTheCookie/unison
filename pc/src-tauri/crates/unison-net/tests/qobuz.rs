use unison_net::qobuz::*;

/// Réponse réduite de Jumo-DL : objets Qobuz natifs sous `tracks.items`.
const SEARCH: &str = r#"{"tracks":{"items":[
 {"id":12345,"title":"Bohemian Rhapsody","version":"Remastered 2011","duration":355,"parental_warning":true,
  "performer":{"id":1,"name":"Queen"},
  "album":{"title":"A Night at the Opera","image":{"small":"https://img/s.jpg","large":"https://img/l.jpg"}}},
 {"id":67890,"title":"Sans pochette","duration":200,"artist":{"name":"Divers"},"album":{"title":"X"}},
 {"id":"abc","title":"Identifiant non numérique"},
 {"title":"Sans identifiant","duration":100},
 {"id":12345,"title":"Doublon ignoré"}
]}}"#;

#[test]
fn parses_native_qobuz_tracks() {
    let tracks = parse_search(SEARCH).unwrap();
    assert_eq!(tracks.len(), 2);
    let t = &tracks[0];
    assert_eq!(t.id, "src:qobuz::12345");
    assert_eq!(t.title, "Bohemian Rhapsody (Remastered 2011)");
    assert_eq!(t.artist, "Queen");
    assert_eq!(t.album, "A Night at the Opera");
    assert_eq!(t.cover, "https://img/l.jpg");
    assert_eq!(t.duration_ms, 355_000);
    assert!(t.explicit);
    // Repli sur « artist.name » sans « performer », pochette absente laissée vide.
    assert_eq!(tracks[1].artist, "Divers");
    assert_eq!(tracks[1].cover, "");
}

#[test]
fn reads_direct_flac_url() {
    let info = parse_stream(r#"{"url":"https://streaming.qobuz.com/file?uid=1&sig=x"}"#, BEST_QUALITY).unwrap();
    assert_eq!(info.url.as_str(), "https://streaming.qobuz.com/file?uid=1&sig=x");
    assert_eq!(info.codec, "flac");
    // Variante imbriquée.
    let nested = parse_stream(r#"{"data":{"url":"https://streaming.qobuz.com/x"}}"#, BEST_QUALITY).unwrap();
    assert_eq!(nested.url.as_str(), "https://streaming.qobuz.com/x");
    // Économie de données (format_id 5) : étiqueté MP3.
    let mp3 = parse_stream(r#"{"url":"https://streaming.qobuz.com/y"}"#, LOW_QUALITY).unwrap();
    assert_eq!(mp3.codec, "mp3");
}

#[test]
fn rejects_bad_stream_responses() {
    assert!(parse_stream(r#"{"error":"not available"}"#, BEST_QUALITY).is_err());
    assert!(parse_stream(r#"{"url":"http://insecure.example/x"}"#, BEST_QUALITY).is_err());
    assert!(parse_stream(r#"{}"#, BEST_QUALITY).is_err());
    assert!(parse_stream("pas du json", BEST_QUALITY).is_err());
}

#[tokio::test]
#[ignore = "réseau"]
async fn live_search_and_stream() {
    let hits = Qobuz::new(reqwest::Client::new()).search("daft punk get lucky").await.unwrap();
    assert!(!hits.is_empty(), "la recherche Qobuz n'a rien renvoyé");
    for hit in hits.iter().take(5) {
        let (_, id) = unison_net::addon::split_id(&hit.id).unwrap();
        if let Ok(info) = Qobuz::new(reqwest::Client::new()).stream(id, BEST_QUALITY).await {
            let r = reqwest::Client::new().get(info.url).header("Range", "bytes=0-1023").send().await.unwrap();
            if r.status().is_success() {
                return;
            }
        }
    }
    panic!("aucun flux Qobuz lisible");
}
