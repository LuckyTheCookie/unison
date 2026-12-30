use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};
use unison_audio::Sink;
use unison_core::model::*;
use unison_core::protocol::Cmd;
use unison_library::Library;
use unison_session::{Config, Controller, UiEvent};

fn track(id: &str, secs: i64) -> Track {
    Track { id: id.into(), title: id.into(), artist: "x".into(), duration_ms: secs * 1000, ..Default::default() }
}

#[test]
#[ignore = "réseau"]
fn plays_chains_and_records() {
    let rt = tokio::runtime::Runtime::new().unwrap();
    let events: Arc<Mutex<Vec<UiEvent>>> = Default::default();
    let ev = events.clone();
    let ui: unison_session::UiSink = Arc::new(move |e| ev.lock().unwrap().push(e));
    let lib = Arc::new(Library::in_memory().unwrap());
    let c = Controller::start(
        Config { sources: Arc::new(|_| None), me: Member { id: "me".into(), name: "Lulu".into(), color: 1, is_host: true }, yt_dlp: "yt-dlp".into(), downloads_dir: None, sink: Sink::Discard { rate: 48_000 } },
        lib.clone(),
        ui,
        rt.handle().clone(),
    )
    .unwrap();
    // Around the World (7:10) puis Veridis Quo (5:45)
    c.play_tracks(vec![track("Jb6gcoR266U", 430), track("qe8Q7mjxjig", 346)], 0, false, None);
    let wait = |cond: &dyn Fn() -> bool, secs: u64| {
        let end = Instant::now() + Duration::from_secs(secs);
        while Instant::now() < end {
            if cond() { return true; }
            std::thread::sleep(Duration::from_millis(100));
        }
        false
    };
    assert!(wait(&|| c.current_position().is_some_and(|p| p.1 > 500), 40), "pas de lecture");
    println!("lecture ok: {:?}", c.current_position());
    // Saut à 4 s de la fin : le suivant doit s'enchaîner tout seul.
    c.dispatch(Cmd::Seek { position_ms: 426_000 });
    assert!(wait(&|| c.snapshot().anchor.item.as_ref().is_some_and(|i| i.track.id == "qe8Q7mjxjig"), 40), "pas d'enchaînement");
    println!("enchaîné: {:?}", c.snapshot().anchor.item.map(|i| i.track.id));
    assert!(wait(&|| c.current_position().is_some_and(|p| p.1 > 300 && p.1 < 20_000), 20), "le suivant ne joue pas");
    println!("suivant: {:?}", c.current_position());
    assert_eq!(c.snapshot().history.len(), 1);
    assert!(lib.history(10).unwrap().len() >= 1);
    // Pause : la position ne bouge plus.
    c.dispatch(Cmd::Pause);
    std::thread::sleep(Duration::from_millis(400));
    let p1 = c.current_position().unwrap().1;
    std::thread::sleep(Duration::from_millis(600));
    let p2 = c.current_position().unwrap().1;
    assert!((p2 - p1).abs() < 40, "{p1} -> {p2}");
    assert!(events.lock().unwrap().iter().any(|e| matches!(e, UiEvent::Position { .. })));
}

/// Un clip lu depuis YouTube joue sa chanson, et un invité la reçoit à la place du clip.
#[test]
#[ignore = "réseau"]
fn a_real_clip_plays_its_song_alone_and_together() {
    use unison_core::{model::*, protocol::Cmd};
    let rt = tokio::runtime::Runtime::new().unwrap();
    let make = |id: &str| {
        let me = Member { id: id.into(), name: id.into(), color: 1, is_host: true };
        let cfg = unison_session::Config { sources: std::sync::Arc::new(|_| None), me, yt_dlp: "yt-dlp".into(), downloads_dir: None, sink: unison_audio::Sink::Discard { rate: 48_000 } };
        let c = unison_session::Controller::start(cfg, std::sync::Arc::new(unison_library::Library::in_memory().unwrap()), std::sync::Arc::new(|_| {}), rt.handle().clone()).unwrap();
        c.set_clips(std::sync::Arc::new(unison_net::clips::Clips::open(std::env::temp_dir().join(format!("unison-live-{id}.json")))));
        c
    };
    let wait = |f: &dyn Fn() -> bool| (0..400).any(|_| f() || { std::thread::sleep(std::time::Duration::from_millis(50)); false });
    let clip = |id: &str, title: &str, artist: &str| Track { id: id.into(), title: title.into(), artist: artist.into(), cover: format!("https://i.ytimg.com/vi/{id}/hq720.jpg"), duration_ms: 180_000, ..Default::default() };
    let (host, guest) = (make("hote"), make("invite"));
    host.dispatch(Cmd::Autoplay { on: false });
    let asked = std::time::Instant::now();
    host.dispatch(Cmd::PlayAll { tracks: vec![clip("Hki6RqI-eMA", "Diet Pepsi", "Addison Rae"), clip("G7KNmW9a75Y", "Flowers", "Miley Cyrus")], index: 0, shuffle: false });
    let current = |c: &unison_session::Controller| c.snapshot().anchor.item.unwrap().track;
    assert!(wait(&|| host.current_position().is_some_and(|p| p.1 > 500)), "pas de son");
    println!("son après {:?}, durée {} s", asked.elapsed(), current(&host).duration_ms / 1000);
    assert_eq!(current(&host).id, "Hki6RqI-eMA");
    assert!(current(&host).duration_ms < 175_000);
    let uri = rt.block_on(unison_session::host_start(&host)).unwrap().to_uri();
    rt.block_on(unison_session::join(&guest, &uri)).unwrap();
    assert!(wait(&|| guest.snapshot().queue.first().is_some_and(|q| q.track.id != "G7KNmW9a75Y")), "la file garde le clip");
    assert_eq!(current(&guest).id, current(&host).id);
    assert_ne!(current(&guest).id, "Hki6RqI-eMA");
    let at = |c: &unison_session::Controller| c.current_position().map_or(-1, |p| p.1);
    assert!(wait(&|| at(&guest) > 0 && (at(&guest) - at(&host)).abs() < 300), "l'invité n'est pas calé : {} / {}", at(&guest), at(&host));
    println!("hôte {} ms, invité {} ms", at(&host), at(&guest));
    for id in ["hote", "invite"] {
        let _ = std::fs::remove_file(std::env::temp_dir().join(format!("unison-live-{id}.json")));
    }
}
