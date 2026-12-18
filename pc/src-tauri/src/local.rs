//! Commandes de « Mes fichiers ». Chaque changement relance un parcours, hors du fil de l'interface.
use crate::AppState;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use tauri::State;
use unison_library::local::{LocalMusic, View};

async fn scanned(local: Arc<LocalMusic>) -> Result<View, String> {
    tauri::async_runtime::spawn_blocking(move || {
        local.scan();
        local.view()
    })
    .await
    .map_err(|e| e.to_string())
}

/// Contenu connu, sans parcourir les dossiers.
#[tauri::command]
pub fn local_view(s: State<'_, AppState>) -> View {
    s.local.view()
}

#[tauri::command]
pub async fn local_scan(s: State<'_, AppState>) -> Result<View, String> {
    scanned(s.local.clone()).await
}

#[tauri::command]
pub async fn local_add_folder(s: State<'_, AppState>, path: String) -> Result<View, String> {
    s.local.add_folder(PathBuf::from(path))?;
    scanned(s.local.clone()).await
}

#[tauri::command]
pub async fn local_remove_folder(s: State<'_, AppState>, path: String) -> Result<View, String> {
    s.local.remove_folder(Path::new(&path));
    scanned(s.local.clone()).await
}

#[tauri::command]
pub async fn local_exclude_folder(s: State<'_, AppState>, path: String) -> Result<View, String> {
    s.local.exclude(PathBuf::from(path))?;
    scanned(s.local.clone()).await
}

#[tauri::command]
pub async fn local_include_folder(s: State<'_, AppState>, path: String) -> Result<View, String> {
    s.local.include(Path::new(&path));
    scanned(s.local.clone()).await
}

/// Retire des titres de la liste, sans toucher aux fichiers.
#[tauri::command]
pub fn local_hide(s: State<'_, AppState>, ids: Vec<String>) -> View {
    s.local.hide(ids);
    s.local.view()
}

#[tauri::command]
pub fn local_restore(s: State<'_, AppState>) -> View {
    s.local.restore_hidden();
    s.local.view()
}

/// Sur iPhone, la musique se dépose dans le dossier de l'appli, visible dans Fichiers > Sur mon iPhone > Unison. Son
/// chemin change à chaque mise à jour de l'appli (iOS la déplace) : l'ancien est oublié et le nouveau ajouté.
#[cfg(target_os = "ios")]
pub fn use_documents(local: &LocalMusic) {
    let Some(home) = std::env::var_os("HOME") else { return };
    let docs = PathBuf::from(home).join("Documents");
    let _ = std::fs::create_dir_all(&docs);
    for folder in local.view().folders {
        if !Path::new(&folder).is_dir() {
            local.remove_folder(Path::new(&folder));
        }
    }
    if let Err(e) = local.add_folder(docs) {
        eprintln!("Mes fichiers : {e}");
    }
}
