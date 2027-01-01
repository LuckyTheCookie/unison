//! Une playlist modifiée ici pendant que la synchro parle au serveur n'est pas écrasée.
use std::io::{Read, Write};
use std::sync::Arc;
use unison_core::model::Track;
use unison_library::Library;
use unison_net::account::Account;
use unison_sync::Syncer;

fn t(id: &str) -> Track {
    Track { id: id.into(), title: id.into(), artist: "X".into(), ..Default::default() }
}

/// Un compte dont la playlist « idb » a changé ailleurs. Au premier envoi d'une playlist, `during` est appelé.
fn server(during: impl Fn() + Send + 'static) -> String {
    let listener = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
    let url = format!("http://{}", listener.local_addr().unwrap());
    let remote = serde_json::json!([
        { "id": "ida", "name": "A", "tracks": [t("a1")], "created_at": 1, "deleted": false, "changed_at": 1 },
        { "id": "idb", "name": "B", "tracks": [t("b1"), t("ailleurs")], "created_at": 1, "deleted": false, "changed_at": 2 },
    ])
    .to_string();
    std::thread::spawn(move || {
        let mut sent = false;
        for socket in listener.incoming() {
            let (mut socket, mut request, mut buf) = (socket.unwrap(), vec![], [0u8; 4096]);
            let (head, length) = loop {
                let n = socket.read(&mut buf).unwrap();
                request.extend_from_slice(&buf[..n]);
                if let Some(end) = request.windows(4).position(|w| w == b"\r\n\r\n") {
                    let head = String::from_utf8_lossy(&request[..end]).to_lowercase();
                    let length = head.lines().find_map(|l| l.strip_prefix("content-length: ")).map_or(0, |v| v.parse().unwrap());
                    break (head, end + 4 + length);
                }
            };
            while request.len() < length {
                let n = socket.read(&mut buf).unwrap();
                request.extend_from_slice(&buf[..n]);
            }
            let (status, answer) = if head.starts_with("get /playlists") {
                ("200 OK", remote.as_str())
            } else if head.starts_with("get ") {
                ("200 OK", "[]")
            } else if head.starts_with("post /rpc/") {
                ("404 Not Found", "")
            } else {
                if head.starts_with("post /playlists") && !std::mem::replace(&mut sent, true) {
                    during();
                }
                ("201 Created", "")
            };
            let _ = write!(socket, "HTTP/1.1 {status}\r\ncontent-length: {}\r\nconnection: close\r\n\r\n{answer}", answer.len());
        }
    });
    url
}

#[tokio::test]
async fn an_edit_made_during_the_sync_is_kept_and_merged_next() {
    let dir = std::env::temp_dir().join(format!("unison-during-{}", std::process::id()));
    let _ = std::fs::remove_dir_all(&dir);
    std::fs::create_dir_all(&dir).unwrap();
    std::fs::write(dir.join("account.json"), r#"{"userId":"u","email":"b@b.fr","accessToken":"t","refreshToken":"r","expiresAt":99999999999999}"#).unwrap();
    let library = Arc::new(Library::in_memory().unwrap());
    let a = library.create_playlist("A").unwrap();
    library.append_to_playlist(a, &[t("a1"), t("a2")]).unwrap();
    let b = library.create_playlist("B").unwrap();
    library.append_to_playlist(b, &[t("b1")]).unwrap();
    // A a changé ici (elle part en premier), B a changé ailleurs.
    let state = serde_json::json!({ "userId": "u", "playlists": {
        "ida": { "pid": a, "signature": "A\na1", "changedAt": 1 },
        "idb": { "pid": b, "signature": "B\nb1", "changedAt": 1 },
    } });
    std::fs::write(dir.join("sync.json"), state.to_string()).unwrap();
    let edited = library.clone();
    let url = server(move || {
        edited.append_to_playlist(b, &[t("ici")]).unwrap();
    });
    let account = Arc::new(Account::with_server(dir.join("account.json"), &url, "k"));
    let sync = Syncer::with_server(account, library.clone(), dir.join("sync.json"), "pc".into(), url, "k".into());
    let ids = || library.playlist_tracks(b).unwrap().into_iter().map(|p| p.track.id).collect::<Vec<_>>();

    sync.run().await.unwrap();
    assert_eq!(ids(), ["b1", "ici"], "modification écrasée");
    sync.run().await.unwrap();
    assert_eq!(ids(), ["b1", "ici", "ailleurs"], "les deux modifications ne sont pas réunies");
    assert!(!dir.join("sync.tmp").exists());
    let _ = std::fs::remove_dir_all(&dir);
}
