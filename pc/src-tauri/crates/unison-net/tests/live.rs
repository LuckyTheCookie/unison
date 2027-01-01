use unison_core::model::Track;
use unison_net::innertube::{InnerTube, SearchFilter};
use unison_net::parser::YtItem;

#[tokio::test]
#[ignore = "réseau"]
async fn live_catalog() {
    let yt = InnerTube::new("FR", "fr").unwrap();
    let songs = yt.search("daft punk around the world", SearchFilter::Songs).await.unwrap();
    println!("{} songs", songs.len());
    for i in songs.iter().take(3) { println!("{i:?}"); }
    assert!(songs.iter().any(|i| matches!(i, YtItem::Song(_))));
    let albums = yt.search("random access memories", SearchFilter::Albums).await.unwrap();
    println!("{:?}", albums.first());
    assert!(!albums.is_empty());
    if let Some(YtItem::Album { browse_id, .. }) = albums.first() {
        let page = yt.collection(browse_id).await.unwrap();
        println!("{} / {} / {} tracks", page.title, page.artist, page.tracks.len());
        assert!(!page.tracks.is_empty());
    }
    let home = yt.home().await.unwrap();
    println!("home: {} sections", home.len());
    assert!(!home.is_empty());
    let sugg = yt.suggestions("dafu").await.unwrap();
    println!("{sugg:?}");
}

#[tokio::test]
#[ignore = "réseau"]
async fn live_resolve() {
    let r = unison_net::resolve::Resolver::new("yt-dlp");
    let s = r.resolve("Jb6gcoR266U").await.unwrap();
    println!("{} {} {:?} exp={}", s.itag, s.codec, s.content_length, s.expires_at_ms);
    assert_eq!(s.itag, "140");
    let again = r.resolve("Jb6gcoR266U").await.unwrap();
    assert_eq!(again.url, s.url);
}

#[test]
fn ttml_parses_syllables() {
    let x = r#"<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><body><div>
<p begin="0:01.000" end="0:03.000"><span begin="0:01.000" end="0:01.500">Hel</span><span begin="0:01.500" end="0:02.000">lo</span> <span begin="0:02.000" end="0:03.000">world</span></p>
<p begin="0:04.000"><span ttm:role="x-bg" begin="0:04.000" end="0:05.000">(oh)</span><span begin="0:04.000" end="0:05.000">Yes</span></p>
</div></body></tt>"#;
    let l = unison_net::lyrics::ttml::parse(x);
    assert_eq!(l.len(), 2);
    assert_eq!(l[0].text, "Hello world");
    assert_eq!(l[0].words.as_ref().unwrap().len(), 3);
    assert_eq!(l[1].text, "Yes");
    assert_eq!(unison_net::lyrics::ttml::time("1:23.456"), Some(83_456));
}

#[tokio::test]
#[ignore = "réseau"]
async fn live_lyrics() {
    let yt = InnerTube::new("FR", "fr").unwrap();
    let repo = unison_net::lyrics::LyricsRepository::new(yt.http().clone());
    let t = unison_core::model::Track { id: "Jb6gcoR266U".into(), title: "Around the World".into(), artist: "Daft Punk".into(), album: "Homework".into(), duration_ms: 430_000, ..Default::default() };
    let l = repo.lyrics_for(&t).await;
    println!("{:?}", l.as_ref().map(|l| (&l.source, l.synced, l.word_synced, l.lines.len())));
    assert!(l.is_some());
}

#[tokio::test]
#[ignore]
async fn the_radio_of_a_clip_starts_from_its_song() {
    use unison_net::clips::{is_clip, Clips};
    let yt = InnerTube::new("FR", "fr").unwrap();
    let clips = Clips::open(std::env::temp_dir().join("unison-live-clips.json"));
    let thumb = |id: &str| format!("https://i.ytimg.com/vi/{id}/hq720.jpg");
    for (id, title, artist, cover) in [
        ("Hki6RqI-eMA", "Diet Pepsi", "Addison Rae", thumb("Hki6RqI-eMA")),
        ("G7KNmW9a75Y", "Flowers", "Miley Cyrus", thumb("G7KNmW9a75Y")),
        // Un clip rangé avec la pochette de l'album.
        ("0ijm2Xui5N8", "Ain't In LA", "ADÉLA", "https://yt3.googleusercontent.com/a=w544-h544".into()),
    ] {
        let clip = Track { id: id.into(), title: title.into(), artist: artist.into(), cover, ..Default::default() };
        assert!(yt.radio(id).await.unwrap().iter().all(is_clip));
        let (seed, radio) = clips.radio(&yt, &clip).await.unwrap();
        println!("{title}: {} clips sur {}", radio.iter().filter(|t| is_clip(t)).count(), radio.len());
        assert_ne!(seed, id);
        assert!(radio.iter().filter(|t| is_clip(t)).count() * 4 < radio.len());
    }
    clips.clear();
}

#[tokio::test]
#[ignore = "réseau"]
async fn live_translation() {
    let t = unison_net::translate::Translator::new(reqwest::Client::new());
    let lines = ["Hello my old friend", "Bonjour tout le monde", "사랑해"].map(|l| unison_core::lyrics::LyricLine::plain(0, l));
    let found = t.translate(&lines, "fr").await.unwrap();
    println!("{found:?}");
    assert!(found[0].is_some() && found[1].is_none() && found[2].is_some());
}
