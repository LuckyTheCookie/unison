use serde::{Deserialize, Serialize};
use std::path::PathBuf;
use std::sync::Mutex;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Settings {
    pub device_id: String,
    pub name: String,
    pub color: i32,
    pub bass: usize,
    pub volume: f32,
    pub yt_dlp: String,
    pub accent: Option<String>,
    pub discord_enabled: bool,
    pub tray: bool,
    pub sources: Vec<SourceCfg>,
    pub yt_cookies_browser: String,
    /// Dernière langue annoncée par l'interface, pour le démarrage suivant. Le choix lui-même est gardé par l'interface.
    pub language: String,
}

impl Default for Settings {
    fn default() -> Self {
        use rand::Rng;
        let mut r = rand::rng();
        let id: String = (0..16).map(|_| char::from(b"0123456789abcdef"[r.random_range(0..16)])).collect();
        let name = std::env::var("USER").or_else(|_| std::env::var("USERNAME")).unwrap_or_else(|_| "Moi".into());
        Self { device_id: id, name, color: 0xFF8B5CF6u32 as i32, bass: 0, volume: 1.0, yt_dlp: "yt-dlp".into(), accent: None, discord_enabled: false, tray: true, sources: vec![], yt_cookies_browser: String::new(), language: "fr".into() }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct SourceCfg {
    pub id: String,
    pub name: String,
    pub base: String,
}

pub struct Store {
    path: PathBuf,
    cur: Mutex<Settings>,
}

impl Store {
    pub fn load(path: PathBuf) -> Self {
        let cur = match std::fs::read(&path) {
            Ok(bytes) => serde_json::from_slice(&bytes).unwrap_or_else(|_| {
                // Illisible : gardé à côté avant d'être remplacé, pour pouvoir retrouver ses sources et son identifiant.
                let _ = std::fs::copy(&path, path.with_extension("json.bak"));
                Settings::default()
            }),
            Err(_) => Settings::default(),
        };
        let s = Self { path, cur: Mutex::new(cur) };
        s.save();
        s
    }

    pub fn get(&self) -> Settings {
        self.cur.lock().unwrap().clone()
    }

    pub fn update(&self, f: impl FnOnce(&mut Settings)) -> Settings {
        let mut g = self.cur.lock().unwrap();
        f(&mut g);
        let out = g.clone();
        drop(g);
        self.save();
        out
    }

    fn save(&self) {
        if let Some(p) = self.path.parent() {
            let _ = std::fs::create_dir_all(p);
        }
        let tmp = self.path.with_extension("tmp");
        if let Ok(t) = serde_json::to_string_pretty(&*self.cur.lock().unwrap()) {
            if std::fs::write(&tmp, t).is_ok() {
                let _ = std::fs::rename(tmp, &self.path);
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Un fichier abîmé laisse place aux réglages par défaut, mais reste récupérable.
    #[test]
    fn a_broken_file_is_kept_aside() {
        let dir = std::env::temp_dir().join(format!("unison-settings-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let path = dir.join("settings.json");
        std::fs::write(&path, r#"{"deviceId":"abc","na"#).unwrap();
        assert_ne!(Store::load(path.clone()).get().device_id, "abc");
        assert_eq!(std::fs::read_to_string(dir.join("settings.json.bak")).unwrap(), r#"{"deviceId":"abc","na"#);
        // Les nouveaux réglages se relisent ensuite normalement.
        let id = Store::load(path.clone()).get().device_id;
        assert_eq!(Store::load(path).get().device_id, id);
        let _ = std::fs::remove_dir_all(&dir);
    }
}
