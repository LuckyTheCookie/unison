//! Un ordinateur qui change de compte ne mélange pas les bibliothèques sans demander.
use std::sync::Arc;
use unison_core::model::Track;
use unison_library::Library;
use unison_net::account::Account;
use unison_sync::Syncer;

#[tokio::test]
async fn another_accounts_library_waits_for_a_choice() {
    let dir = std::env::temp_dir().join(format!("unison-switch-{}", std::process::id()));
    let _ = std::fs::remove_dir_all(&dir);
    std::fs::create_dir_all(&dir).unwrap();
    std::fs::write(
        dir.join("account.json"),
        r#"{"userId":"user-b","email":"b@b.fr","accessToken":"t","refreshToken":"r","expiresAt":99999999999999}"#,
    )
    .unwrap();
    std::fs::write(dir.join("sync.json"), r#"{"userId":"user-a"}"#).unwrap();
    let library = Arc::new(Library::in_memory().unwrap());
    let a = Track { id: "a".into(), title: "A".into(), artist: "X".into(), duration_ms: 200_000, ..Default::default() };
    library.add_favorites(&[a.clone()]).unwrap();
    library.record_play(&a, None, false).unwrap();
    let pid = library.create_playlist("Route").unwrap();
    library.append_to_playlist(pid, &[a]).unwrap();
    let offline = "http://127.0.0.1:1";
    let account = Arc::new(Account::with_server(dir.join("account.json"), offline, "k"));
    let sync = Syncer::with_server(account, library.clone(), dir.join("sync.json"), "pc".into(), offline.into(), "k".into());

    let report = sync.run().await.unwrap();
    assert!(report.other_account);
    assert!(sync.other_account().await);
    assert_eq!(library.favorite_ids().unwrap().len(), 1);

    // Effacer : la synchro qui suit échoue (pas de serveur), mais le choix est fait et la bibliothèque est vide.
    let _ = sync.adopt(false).await;
    assert!(!sync.other_account().await);
    assert!(library.favorite_ids().unwrap().is_empty());
    assert!(library.playlist_rows().unwrap().is_empty());
    assert!(library.history(10).unwrap().is_empty());
}
