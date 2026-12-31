//! Lecture réelle de fichiers locaux, dont l'ouverture peut être retardée ou échouer à la demande.
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::time::{Duration, Instant};
use unison_audio::Sink;
use unison_core::model::*;
use unison_core::protocol::Cmd;
use unison_library::Library;
use unison_session::{Config, Controller};

/// WAV mono 16 bits silencieux. Les « téléchargements » sont lus d'après leur contenu, pas leur extension.
fn wav(path: &Path, secs: u32) {
    let rate = 8_000u32;
    let len = rate * secs * 2;
    let mut b = Vec::new();
    b.extend_from_slice(b"RIFF");
    b.extend_from_slice(&(36 + len).to_le_bytes());
    b.extend_from_slice(b"WAVEfmt ");
    b.extend_from_slice(&16u32.to_le_bytes());
    b.extend_from_slice(&1u16.to_le_bytes());
    b.extend_from_slice(&1u16.to_le_bytes());
    b.extend_from_slice(&rate.to_le_bytes());
    b.extend_from_slice(&(rate * 2).to_le_bytes());
    b.extend_from_slice(&2u16.to_le_bytes());
    b.extend_from_slice(&16u16.to_le_bytes());
    b.extend_from_slice(b"data");
    b.extend_from_slice(&len.to_le_bytes());
    b.resize(b.len() + len as usize, 0);
    std::fs::write(path, b).unwrap();
}

struct Dir(PathBuf);
impl Drop for Dir {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.0);
    }
}

/// Titres du dossier de test : l'ouverture de « local:… » attend que le fichier `go` existe.
fn start(rt: &tokio::runtime::Runtime, name: &str) -> (Controller, Dir) {
    let dir = Dir(std::env::temp_dir().join(format!("unison-playback-{name}-{}", std::process::id())));
    std::fs::create_dir_all(&dir.0).unwrap();
    let me = Member { id: "me".into(), name: "Moi".into(), color: 1, is_host: true };
    let c = Controller::start(
        Config { sources: Arc::new(|_| None), me, yt_dlp: "false".into(), downloads_dir: Some(dir.0.clone()), sink: Sink::Discard { rate: 48_000 } },
        Arc::new(Library::in_memory().unwrap()),
        Arc::new(|_| {}),
        rt.handle().clone(),
    )
    .unwrap();
    let base = dir.0.clone();
    c.set_local_files(Arc::new(move |id, _| {
        while !base.join("go").exists() {
            std::thread::sleep(Duration::from_millis(10));
        }
        Some(base.join(format!("{}.wav", id.strip_prefix("local:")?)))
    }));
    c.dispatch(Cmd::Autoplay { on: false });
    (c, dir)
}

fn t(id: &str, secs: i64) -> Track {
    Track { id: id.into(), title: id.into(), artist: "x".into(), duration_ms: secs * 1_000, ..Default::default() }
}

fn wait(f: impl Fn() -> bool, secs: u64) -> bool {
    let end = Instant::now() + Duration::from_secs(secs);
    while Instant::now() < end {
        if f() {
            return true;
        }
        std::thread::sleep(Duration::from_millis(20));
    }
    false
}

fn position(c: &Controller) -> i64 {
    c.current_position().map_or(-1, |p| p.1)
}

/// Un saut demandé pendant le chargement est gardé ; une pause pendant le chargement ne déplace rien.
#[test]
fn seek_while_loading_is_kept() {
    let rt = tokio::runtime::Runtime::new().unwrap();
    let (c, d) = start(&rt, "seek");
    wav(&d.0.join("a.wav"), 60);
    c.dispatch(Cmd::PlayAll { tracks: vec![t("local:a", 60)], index: 0, shuffle: false });
    c.dispatch(Cmd::Seek { position_ms: 30_000 });
    std::thread::sleep(Duration::from_millis(400));
    c.dispatch(Cmd::Pause);
    std::fs::write(d.0.join("go"), "").unwrap();
    assert!(wait(|| position(&c) >= 0, 5), "titre jamais chargé");
    let p = position(&c);
    assert!((29_900..30_200).contains(&p), "position {p}");
}

/// Un titre passé tout de suite n'est pas une écoute ; un titre écouté compte une fois, au bon endroit.
#[test]
fn only_heard_tracks_are_counted() {
    let rt = tokio::runtime::Runtime::new().unwrap();
    let (c, d) = start(&rt, "listen");
    std::fs::write(d.0.join("go"), "").unwrap();
    for id in ["a", "b"] {
        wav(&d.0.join(format!("{id}.wav")), 60);
    }
    // Durée annoncée courte : la moitié suffit pour le Wrapped.
    c.dispatch(Cmd::PlayAll { tracks: vec![t("local:a", 60), t("local:b", 6)], index: 0, shuffle: false });
    assert!(wait(|| position(&c) > 300, 5));
    // Un saut n'est pas de la musique entendue.
    c.dispatch(Cmd::Seek { position_ms: 40_000 });
    assert!(wait(|| position(&c) > 40_300, 5));
    c.dispatch(Cmd::Skip);
    assert!(wait(|| !c.lib.history(10).unwrap().is_empty(), 10), "titre écouté absent");
    let ids: Vec<String> = c.lib.history(10).unwrap().into_iter().map(|h| h.track.id).collect();
    assert_eq!(ids, ["local:b"]);
    assert!(c.lib.play_events().unwrap().is_empty(), "compté trop tôt dans le Wrapped");
    assert!(wait(|| !c.lib.play_events().unwrap().is_empty(), 10), "absent du Wrapped");
    std::thread::sleep(Duration::from_millis(300));
    assert_eq!(c.lib.play_events().unwrap().len(), 1);
    assert_eq!(c.lib.history(10).unwrap()[0].plays, 1);
}

/// Un titre préparé puis retiré de la file ne s'enchaîne pas à la fin du titre en cours.
#[test]
fn removed_next_track_is_not_played() {
    let rt = tokio::runtime::Runtime::new().unwrap();
    let (c, d) = start(&rt, "removed");
    std::fs::write(d.0.join("go"), "").unwrap();
    for id in ["a", "b"] {
        wav(&d.0.join(format!("{id}.wav")), 2);
    }
    c.dispatch(Cmd::PlayAll { tracks: vec![t("local:a", 2), t("local:b", 2)], index: 0, shuffle: false });
    let b = c.snapshot().queue[0].uid.clone();
    assert!(wait(|| position(&c) > 500, 5));
    c.dispatch(Cmd::Remove { uid: b.clone() });
    assert!(!wait(|| c.current_position().is_some_and(|(uid, _)| uid == b), 3), "titre retiré joué quand même");
}

const CLIP: &str = "clipclipcli";
const SONG: &str = "songsongson";

fn clip() -> Track {
    Track { id: CLIP.into(), title: "A".into(), artist: "B".into(), cover: "https://i.ytimg.com/vi/x/hq720.jpg".into(), duration_ms: 70_000, ..Default::default() }
}

fn song() -> Track {
    Track { id: SONG.into(), cover: "https://yt3.googleusercontent.com/a".into(), duration_ms: 60_000, ..clip() }
}

/// La chanson du clip est déjà connue (pas de réseau ici), et son fichier est là.
fn with_song(c: &Controller, d: &Dir) {
    std::fs::write(d.0.join("clips.json"), serde_json::json!({ CLIP: song() }).to_string()).unwrap();
    c.set_clips(Arc::new(unison_net::clips::Clips::open(d.0.join("clips.json"))));
    wav(&d.0.join(format!("{SONG}.m4a")), 60);
}

fn current(c: &Controller) -> Track {
    c.snapshot().anchor.item.unwrap().track
}

/// Seul, un clip joue sa chanson et en prend la durée, mais reste le même titre (favoris, historique).
#[test]
fn a_clip_plays_its_song() {
    let rt = tokio::runtime::Runtime::new().unwrap();
    let (c, d) = start(&rt, "clip");
    with_song(&c, &d);
    c.dispatch(Cmd::PlayAll { tracks: vec![clip()], index: 0, shuffle: false });
    assert!(wait(|| position(&c) > 200, 5), "la chanson ne démarre pas");
    assert!(wait(|| current(&c).duration_ms == 60_000, 2));
    assert_eq!(current(&c).id, CLIP);
    assert_eq!(rt.block_on(c.heard_as(&clip())).map(|t| t.id).as_deref(), Some(SONG));
}

/// Un clip téléchargé reste le clip.
#[test]
fn a_downloaded_clip_stays_the_clip() {
    let rt = tokio::runtime::Runtime::new().unwrap();
    let (c, d) = start(&rt, "clip-saved");
    with_song(&c, &d);
    wav(&d.0.join(format!("{CLIP}.m4a")), 70);
    c.dispatch(Cmd::PlayAll { tracks: vec![clip()], index: 0, shuffle: false });
    assert!(wait(|| position(&c) > 200, 5));
    assert_eq!(current(&c).duration_ms, 70_000);
    assert_eq!(rt.block_on(c.heard_as(&clip())), None);
}

/// En ouvrant une session, l'hôte met la chanson à la place du clip, sans couper celui qui joue ; les clips à suivre
/// deviennent d'autres éléments de la file.
#[test]
fn a_host_shares_songs_instead_of_clips() {
    let rt = tokio::runtime::Runtime::new().unwrap();
    let (c, d) = start(&rt, "clip-host");
    with_song(&c, &d);
    c.dispatch(Cmd::PlayAll { tracks: vec![clip(), clip()], index: 0, shuffle: false });
    assert!(wait(|| position(&c) > 1_000, 5));
    let before = c.snapshot();
    rt.block_on(unison_session::host_start(&c)).unwrap();
    assert!(wait(|| current(&c).id == SONG && c.snapshot().queue[0].track.id == SONG, 3));
    let after = c.snapshot();
    assert_eq!(after.anchor.item.unwrap().uid, before.anchor.item.unwrap().uid);
    assert_ne!(after.queue[0].uid, before.queue[0].uid);
    assert!(position(&c) >= 1_000, "la lecture a recommencé");
    unison_session::host_stop(&c);
}

/// À plusieurs, un clip lancé tel quel n'est pas remplacé en cours de route chez l'hôte.
#[test]
fn with_guests_the_current_clip_is_left_alone() {
    let logic = unison_core::session_logic::SessionLogic::new();
    let me = |id: &str| Member { id: id.into(), name: id.into(), color: 1, is_host: id == "a" };
    let alone = SessionSnapshot { members: vec![me("a")], ..Default::default() };
    let alone = logic.apply(&alone, &Cmd::PlayAll { tracks: vec![clip(), clip()], index: 0, shuffle: true }, "a");
    let both = SessionSnapshot { members: vec![me("a"), me("b")], ..alone.clone() };
    let (cur, next) = (both.anchor.item.clone().unwrap().uid, both.queue[0].uid.clone());
    assert_eq!(logic.use_audio(&both, &cur, CLIP, &song()).version, both.version);
    let n = logic.use_audio(&both, &next, CLIP, &song());
    assert_eq!(n.queue[0].track.id, SONG);
    assert!(n.queue_order.contains(&n.queue[0].uid) && !n.queue_order.contains(&next));
}

/// Un titre illisible (fichier absent) laisse la place au suivant sans attendre sa durée, même en boucle sur un titre.
#[test]
fn an_unreadable_track_is_passed() {
    let rt = tokio::runtime::Runtime::new().unwrap();
    let (c, d) = start(&rt, "unreadable");
    std::fs::write(d.0.join("go"), "").unwrap();
    wav(&d.0.join("b.wav"), 60);
    c.dispatch(Cmd::Repeat { mode: RepeatMode::One });
    // Durée inconnue : le secours par la durée ne jouerait jamais.
    c.dispatch(Cmd::PlayAll { tracks: vec![t("local:absent", 0), t("local:b", 60)], index: 0, shuffle: false });
    assert!(wait(|| current(&c).id == "local:b" && position(&c) > 200, 8), "file bloquée");
}

/// Trois titres illisibles de suite mettent en pause, sans vider la file ; « lecture » recharge le titre.
#[test]
fn unreadable_tracks_end_in_a_pause_that_can_be_resumed() {
    let rt = tokio::runtime::Runtime::new().unwrap();
    let (c, d) = start(&rt, "unreadable-all");
    std::fs::write(d.0.join("go"), "").unwrap();
    let tracks = ["a", "b", "c", "d"].map(|id| t(&format!("local:{id}"), 60)).to_vec();
    c.dispatch(Cmd::PlayAll { tracks, index: 0, shuffle: false });
    assert!(wait(|| !c.snapshot().anchor.playing, 12), "jamais en pause");
    let s = c.snapshot();
    assert_eq!((s.anchor.item.unwrap().track.id.as_str(), s.queue.len(), s.anchor.position_ms), ("local:c", 1, 0));
    wav(&d.0.join("c.wav"), 60);
    c.dispatch(Cmd::Resume);
    assert!(wait(|| position(&c) > 200, 5), "le titre n'est pas rechargé");
    assert_eq!(current(&c).id, "local:c");
}
