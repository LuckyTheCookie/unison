//! Quand une synchro relit le compte, et ce qu'elle envoie.
use std::collections::BTreeMap;
use unison_sync::merge::{self, Linked};
use unison_sync::{Marks, Parts, parts_due, shared_cover};

fn marks(favorites: &str, playlists: &str, plays: &str) -> Marks {
    let m = |s: &str| (!s.is_empty()).then(|| s.to_string());
    Marks { favorites: m(favorites), playlists: m(playlists), play_events: m(plays) }
}

const ALL: Parts = Parts { plays: true, favorites: true, playlists: true };
const NONE: Parts = Parts { plays: false, favorites: false, playlists: false };

#[test]
fn everything_is_read_at_launch_or_without_marks() {
    let m = marks("1", "2", "3");
    assert_eq!(parts_due(None, Some(&m), 0), ALL);
    assert_eq!(parts_due(Some((&m, 0)), None, 0), ALL);
}

#[test]
fn only_the_tables_that_moved_are_read() {
    let before = marks("1", "2", "3");
    assert_eq!(parts_due(Some((&before, 0)), Some(&before), 60_000), NONE);
    let after = marks("1", "5", "3");
    assert_eq!(parts_due(Some((&before, 0)), Some(&after), 60_000), Parts { playlists: true, ..NONE });
    let first_favorite = marks("", "2", "3");
    assert_eq!(parts_due(Some((&first_favorite, 0)), Some(&before), 60_000), Parts { favorites: true, ..NONE });
}

#[test]
fn everything_is_read_again_every_half_hour() {
    let m = marks("1", "2", "3");
    assert_eq!(parts_due(Some((&m, 0)), Some(&m), 30 * 60_000 - 1), NONE);
    assert_eq!(parts_due(Some((&m, 0)), Some(&m), 30 * 60_000), ALL);
}

#[test]
fn marks_are_read_from_the_server_answer() {
    let m: Marks = serde_json::from_str(r#"{"favorites":"2026-12-11T16:01:30.895+00:00","playlists":null,"play_events":"x"}"#).unwrap();
    assert_eq!(m, Marks { favorites: Some("2026-12-11T16:01:30.895+00:00".into()), playlists: None, play_events: Some("x".into()) });
}

#[test]
fn playlists_unchanged_only_when_every_one_matches_its_link() {
    let link = |pid, sig: &str| Linked { pid, signature: sig.into(), changed_at: 0 };
    let base: BTreeMap<String, Linked> = [("u".to_string(), link(1, "a")), ("v".to_string(), link(2, "b"))].into();
    let local = |rows: &[(i64, &str)]| rows.iter().map(|(p, s)| (*p, s.to_string())).collect::<BTreeMap<_, _>>();
    assert!(merge::playlists_unchanged(&local(&[(1, "a"), (2, "b")]), &base));
    assert!(!merge::playlists_unchanged(&local(&[(1, "a"), (2, "edited")]), &base));
    assert!(!merge::playlists_unchanged(&local(&[(1, "a")]), &base));
    assert!(!merge::playlists_unchanged(&local(&[(1, "a"), (2, "b"), (3, "new")]), &base));
}

#[test]
fn only_web_covers_are_shared() {
    assert_eq!(shared_cover("https://lh3.googleusercontent.com/x"), "https://lh3.googleusercontent.com/x");
    assert_eq!(shared_cover("asset://localhost/%2Fhome%2Fa%2Fcovers%2Fx.jpg"), "");
    assert_eq!(shared_cover("content://media/external/audio/albumart/3"), "");
    assert_eq!(shared_cover(""), "");
}
