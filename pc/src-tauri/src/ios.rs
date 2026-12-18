//! Sur iPhone : la session audio, le lecteur de l'écran verrouillé et du Centre de contrôle, les appels entrants et
//! les écouteurs débranchés (voir la crate `unison-ios`). Le pendant de `mpris.rs` sur ordinateur.
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Instant;
use unison_core::protocol::Cmd;
use unison_ios::{Audio, Chrome, Info, Remote};
use unison_session::{Controller, UiEvent};

struct Last {
    uid: Option<String>,
    playing: bool,
    pos_ms: i64,
    at: Instant,
    blind: bool,
}

pub struct Media {
    app: tauri::AppHandle,
    ctl: Controller,
    last: Arc<Mutex<Last>>,
}

/// Prépare la session audio et branche les commandes du système. Sur le fil principal (`setup` de Tauri).
pub fn start(app: &tauri::AppHandle, ctl: Controller) -> Arc<Media> {
    // Mis en pause par un appel : on reprend à la fin si iOS le propose.
    let paused_by_call = Arc::new(AtomicBool::new(false));
    let c = ctl.clone();
    let remote = move |r: Remote| {
        let playing = c.snapshot().anchor.playing;
        c.dispatch(match r {
            Remote::Play => Cmd::Resume,
            Remote::Pause => Cmd::Pause,
            Remote::Toggle if playing => Cmd::Pause,
            Remote::Toggle => Cmd::Resume,
            Remote::Next => Cmd::Skip,
            Remote::Previous => Cmd::Previous,
            Remote::Seek { position_ms } => Cmd::Seek { position_ms },
        });
    };
    let c = ctl.clone();
    let audio = move |a: Audio| {
        let snap = c.snapshot();
        // À plusieurs, une pause arrêterait tout le monde : la musique continue chez les autres et reprend ici ensuite.
        let alone = !snap.shared();
        match a {
            Audio::Interrupted => {
                if snap.anchor.playing && alone {
                    paused_by_call.store(true, Ordering::Relaxed);
                    c.dispatch(Cmd::Pause);
                }
            }
            Audio::Resumed { resume } => {
                c.engine.restart_output();
                if paused_by_call.swap(false, Ordering::Relaxed) && resume {
                    c.dispatch(Cmd::Resume);
                }
            }
            Audio::Unplugged => {
                if snap.anchor.playing && alone {
                    c.dispatch(Cmd::Pause);
                }
            }
        }
    };
    unison_ios::setup(remote, audio);
    Arc::new(Media { app: app.clone(), ctl, last: Arc::new(Mutex::new(Last { uid: None, playing: false, pos_ms: 0, at: Instant::now(), blind: false })) })
}

impl Media {
    fn show(&self, info: Option<Info>) {
        let _ = self.app.run_on_main_thread(move || unison_ios::set_now_playing(info));
    }

    fn artwork(&self, cover: String, uid: Option<String>) {
        let (app, http, last) = (self.app.clone(), self.ctl.yt.http().clone(), self.last.clone());
        tauri::async_runtime::spawn(async move {
            let bytes = image(&http, &cover).await;
            // Arrivée trop tard : un autre titre est déjà affiché.
            let current = last.lock().unwrap().uid.clone();
            if current == uid {
                let _ = app.run_on_main_thread(move || unison_ios::set_artwork(bytes));
            }
        });
    }

    pub fn on_event(&self, ev: &UiEvent) {
        match ev {
            UiEvent::State { snapshot } => {
                let blind = self.ctl.in_blind_test();
                let item = snapshot.anchor.item.as_ref();
                let uid = item.map(|i| i.uid.clone());
                let mut last = self.last.lock().unwrap();
                let changed = last.uid != uid || last.blind != blind;
                if !changed && last.playing == snapshot.anchor.playing {
                    return;
                }
                last.uid = uid.clone();
                last.blind = blind;
                last.playing = snapshot.anchor.playing;
                last.pos_ms = snapshot.anchor.position_at(self.ctl.host_now()).max(0);
                last.at = Instant::now();
                let Some(i) = item else {
                    self.show(None);
                    return;
                };
                let t = &i.track;
                // Pendant un blind test, le titre reste caché jusque sur l'écran verrouillé.
                let info = if blind {
                    Info { title: "Blind test".into(), artist: "Unison".into(), playing: last.playing, ..Default::default() }
                } else {
                    Info {
                        title: t.title.clone(),
                        artist: t.artist.clone(),
                        album: t.album.clone(),
                        duration_ms: t.duration_ms,
                        position_ms: last.pos_ms,
                        playing: last.playing,
                    }
                };
                drop(last);
                self.show(Some(info));
                if changed {
                    let _ = self.app.run_on_main_thread(|| unison_ios::set_artwork(None));
                    if !blind && !t.cover.is_empty() {
                        self.artwork(t.cover.clone(), uid);
                    }
                }
            }
            UiEvent::Position { uid, position_ms, playing, .. } => {
                let mut last = self.last.lock().unwrap();
                if last.uid != *uid || last.blind {
                    return;
                }
                // L'écran verrouillé fait avancer la barre seul : on ne le corrige que s'il s'est écarté (saut, retard).
                let expected = last.pos_ms + if last.playing { last.at.elapsed().as_millis() as i64 } else { 0 };
                if (expected - position_ms).abs() <= 1_500 && last.playing == *playing {
                    return;
                }
                last.pos_ms = *position_ms;
                last.playing = *playing;
                last.at = Instant::now();
                let snap = self.ctl.snapshot();
                let Some(item) = snap.anchor.item.filter(|i| Some(&i.uid) == uid.as_ref()) else { return };
                let t = item.track;
                let info = Info { title: t.title, artist: t.artist, album: t.album, duration_ms: t.duration_ms, position_ms: *position_ms, playing: *playing };
                drop(last);
                self.show(Some(info));
            }
            _ => {}
        }
    }
}

/// Une pochette : téléchargée, ou lue sur le téléphone (titres de « Mes fichiers »).
async fn image(http: &reqwest::Client, cover: &str) -> Option<Vec<u8>> {
    if cover.starts_with("http") {
        let r = http.get(cover).send().await.and_then(|r| r.error_for_status()).ok()?;
        r.bytes().await.ok().map(|b| b.to_vec())
    } else {
        tokio::fs::read(cover.trim_start_matches("file://")).await.ok()
    }
}

/// Pose les onglets et le mini lecteur natifs (verre « Liquid Glass » sur iOS 26) au-dessus de la page. Leurs
/// touchers arrivent à la page sous l'évènement `chrome`.
pub fn install_chrome(app: &tauri::App) {
    use tauri::{Emitter, Manager};
    let Some(window) = app.get_webview_window("main") else { return };
    let handle = app.handle().clone();
    let _ = window.with_webview(move |w| {
        let handle = handle.clone();
        let on = move |c: Chrome| {
            let payload = match c {
                Chrome::Tab(i) => serde_json::json!({ "t": "tab", "i": i }),
                Chrome::OpenPlayer => serde_json::json!({ "t": "open" }),
                Chrome::Toggle => serde_json::json!({ "t": "toggle" }),
                Chrome::Next => serde_json::json!({ "t": "next" }),
                Chrome::Inset(h) => serde_json::json!({ "t": "inset", "h": h }),
            };
            let _ = handle.emit("chrome", payload);
        };
        // SAFETY : `inner` est la WKWebView de la fenêtre, et ce rappel tourne sur le fil principal.
        unsafe { unison_ios::chrome::install(w.inner(), on) };
    });
}

/// Le titre que la page montre dans le mini lecteur.
#[derive(serde::Deserialize)]
pub struct NowChrome {
    title: String,
    artist: String,
    playing: bool,
    cover: String,
}

/// Dernière pochette demandée : une réponse arrivée après un changement de titre est jetée.
static COVER: Mutex<String> = Mutex::new(String::new());

pub fn chrome_now(app: &tauri::AppHandle, http: reqwest::Client, now: Option<NowChrome>) {
    let cover = now.as_ref().map(|n| n.cover.clone()).unwrap_or_default();
    let changed = std::mem::replace(&mut *COVER.lock().unwrap(), cover.clone()) != cover;
    let info = now.map(|n| (n.title, n.artist, n.playing));
    let _ = app.run_on_main_thread(move || unison_ios::chrome::track(info));
    if !changed {
        return;
    }
    let _ = app.run_on_main_thread(|| unison_ios::chrome::cover(None));
    if cover.is_empty() {
        return;
    }
    let app = app.clone();
    tauri::async_runtime::spawn(async move {
        let bytes = image(&http, &cover).await;
        if *COVER.lock().unwrap() == cover {
            let _ = app.run_on_main_thread(move || unison_ios::chrome::cover(bytes.as_deref()));
        }
    });
}

pub fn chrome_show(app: &tauri::AppHandle, bar: bool, mini: bool, tab: Option<usize>) {
    let _ = app.run_on_main_thread(move || unison_ios::chrome::show(bar, mini, tab));
}
