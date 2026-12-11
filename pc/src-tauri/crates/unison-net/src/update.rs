//! Mises à jour depuis les releases GitHub : recherche de la dernière version et téléchargement vérifié.
use serde_json::Value;
use sha2::{Digest, Sha256};
use std::path::Path;
use tokio::io::AsyncWriteExt;

/// Dépôt commun Android + PC. Les versions PC y sont taguées `pc-v…` et publiées sans « Latest »,
/// qui reste réservé à Android (son updater ne lit que la dernière release).
const REPO: &str = "Unison-App/unison";
const TAG_PREFIX: &str = "pc-v";
const MAX_BYTES: u64 = 500 * 1024 * 1024;
const MAX_SIGNATURE_BYTES: usize = 8 * 1024;

/// Clé publique minisign des releases PC. Seule une AppImage signée par la clé secrète correspondante, gardée hors du
/// dépôt et hors de GitHub, s'installe d'elle-même : une release publiée par quelqu'un d'autre (droits d'écriture,
/// jeton volé) ne passe pas. `None` tant que la clé n'a pas été créée : rien ne s'installe automatiquement, l'app
/// renvoie vers la page de la release. Voir `pc/README.md`, « Publier une version ».
pub const PUBLIC_KEY: Option<&str> = None;

#[derive(Debug, Clone, PartialEq)]
pub struct Asset {
    pub url: String,
    pub sha256: String,
    pub size: u64,
    /// La signature minisign du fichier (`<nom>.minisig`, publiée à côté).
    pub signature: String,
}

#[derive(Debug, Clone, PartialEq)]
pub struct Release {
    pub version: String,
    pub notes: String,
    /// Page de la release, pour les installations qui ne se remplacent pas toutes seules.
    pub page: String,
    /// AppImage de cette version, seulement si GitHub en donne l'empreinte et qu'elle est signée.
    pub appimage: Option<Asset>,
}

/// « v1.2.3-beta » → [1, 2, 3].
fn numbers(v: &str) -> Vec<u64> {
    v.trim()
        .trim_start_matches(['v', 'V'])
        .split(['-', '+'])
        .next()
        .unwrap_or("")
        .split('.')
        .map(|p| p.chars().take_while(char::is_ascii_digit).collect::<String>().parse().unwrap_or(0))
        .collect()
}

/// Vrai si `candidate` est strictement plus récente que `current`.
pub fn is_newer(candidate: &str, current: &str) -> bool {
    let (a, b) = (numbers(candidate), numbers(current));
    let at = |v: &[u64], i: usize| v.get(i).copied().unwrap_or(0);
    (0..a.len().max(b.len())).map(|i| (at(&a, i), at(&b, i))).find(|(x, y)| x != y).is_some_and(|(x, y)| x > y)
}

/// Release PC la plus récente dans la liste renvoyée par GitHub (déjà triée du plus récent au plus ancien).
pub fn pick_release(text: &str) -> Option<Release> {
    let list: Value = serde_json::from_str(text).ok()?;
    list.as_array()?.iter().find_map(release_of)
}

/// Lit une release ; `None` pour un brouillon, une préversion, une release Android ou une réponse incomplète.
/// Seules les adresses du dépôt officiel sont acceptées.
pub fn parse_release(text: &str) -> Option<Release> {
    release_of(&serde_json::from_str(text).ok()?)
}

fn release_of(o: &Value) -> Option<Release> {
    let flag = |k: &str| o.get(k).and_then(Value::as_bool).unwrap_or(false);
    if flag("draft") || flag("prerelease") {
        return None;
    }
    let str_of = |v: &Value, k: &str| v.get(k).and_then(Value::as_str).unwrap_or("").to_string();
    let version = str_of(o, "tag_name").strip_prefix(TAG_PREFIX)?.to_string();
    if version.is_empty() {
        return None;
    }
    let repo = format!("https://github.com/{REPO}/releases/");
    let page = Some(str_of(o, "html_url")).filter(|u| u.starts_with(&repo))?;
    let download = |a: &Value| Some(str_of(a, "browser_download_url")).filter(|u| u.starts_with(&format!("{repo}download/")));
    let appimage = o.get("assets").and_then(Value::as_array).and_then(|assets| {
        assets.iter().find_map(|a| {
            let name = str_of(a, "name");
            if !name.ends_with(".AppImage") || !(name.contains("amd64") || name.contains("x86_64")) {
                return None;
            }
            let url = download(a)?;
            let digest = str_of(a, "digest");
            let sha256 = digest.strip_prefix("sha256:").filter(|h| h.len() == 64)?.to_lowercase();
            let signed = format!("{name}.minisig");
            let signature = assets.iter().find(|s| str_of(s, "name") == signed).and_then(download)?;
            Some(Asset { url, sha256, size: a.get("size").and_then(Value::as_u64).unwrap_or(0), signature })
        })
    });
    Some(Release { version, notes: str_of(o, "body").trim().chars().take(4_000).collect(), page, appimage })
}

fn client() -> Result<reqwest::Client, String> {
    reqwest::Client::builder().user_agent("Unison-Linux").connect_timeout(std::time::Duration::from_secs(15)).build().map_err(|e| e.to_string())
}

/// Dernière release publiée, ou `None` s'il n'y en a pas encore.
pub async fn latest() -> Result<Option<Release>, String> {
    let r = client()?
        .get(format!("https://api.github.com/repos/{REPO}/releases?per_page=30"))
        .header("Accept", "application/vnd.github+json")
        .timeout(std::time::Duration::from_secs(20))
        .send()
        .await
        .map_err(|_| "Impossible de joindre GitHub. Vérifie ta connexion.".to_string())?;
    if r.status().as_u16() == 404 {
        return Ok(None);
    }
    if !r.status().is_success() {
        return Err(format!("GitHub a répondu {}", r.status()));
    }
    Ok(pick_release(&r.text().await.map_err(|e| e.to_string())?))
}

/// Télécharge `asset` et remplace `target` par ce fichier, rendu exécutable. `target` n'est touché que si le
/// téléchargement est complet, son empreinte correcte et sa signature valide pour la clé publique `key`.
pub async fn replace_with(asset: &Asset, target: &Path, key: &str, progress: impl Fn(f32)) -> Result<(), String> {
    let mut part = target.as_os_str().to_owned();
    part.push(".new");
    let part = std::path::PathBuf::from(part);
    let result = async {
        let mut r = client()?.get(&asset.url).send().await.map_err(|e| e.to_string())?;
        if !r.status().is_success() {
            return Err(format!("Téléchargement refusé ({})", r.status()));
        }
        let total = r.content_length().unwrap_or(asset.size);
        let mut file = tokio::fs::File::create(&part).await.map_err(|e| format!("Écriture impossible : {e}"))?;
        let mut hash = Sha256::new();
        let (mut done, mut shown) = (0u64, 0u64);
        while let Some(chunk) = r.chunk().await.map_err(|e| e.to_string())? {
            done += chunk.len() as u64;
            if done > MAX_BYTES {
                return Err("Fichier trop volumineux".into());
            }
            hash.update(&chunk);
            file.write_all(&chunk).await.map_err(|e| format!("Écriture impossible : {e}"))?;
            if total > 0 && done * 100 / total != shown {
                shown = done * 100 / total;
                progress((done as f32 / total as f32).min(1.0));
            }
        }
        file.flush().await.map_err(|e| e.to_string())?;
        drop(file);
        let signature = fetch_signature(&asset.signature).await?;
        let bytes = tokio::fs::read(&part).await.map_err(|e| e.to_string())?;
        verify(&bytes, &signature, key)?;
        install(&part, target, hash, &asset.sha256).await
    }
    .await;
    if result.is_err() {
        let _ = tokio::fs::remove_file(&part).await;
    }
    result
}

async fn fetch_signature(url: &str) -> Result<String, String> {
    let r = client()?.get(url).timeout(std::time::Duration::from_secs(20)).send().await.map_err(|e| e.to_string())?;
    if !r.status().is_success() {
        return Err(format!("Signature introuvable ({})", r.status()));
    }
    let bytes = r.bytes().await.map_err(|e| e.to_string())?;
    if bytes.len() > MAX_SIGNATURE_BYTES {
        return Err("Signature invalide".into());
    }
    String::from_utf8(bytes.to_vec()).map_err(|_| "Signature invalide".to_string())
}

/// Vérifie que `data` a été signé (minisign, empreinte BLAKE2b) par la clé secrète de `key`.
pub fn verify(data: &[u8], signature: &str, key: &str) -> Result<(), String> {
    let key = minisign_verify::PublicKey::from_base64(key).map_err(|_| "Clé de mise à jour invalide".to_string())?;
    let signature = minisign_verify::Signature::decode(signature).map_err(|_| "Signature invalide".to_string())?;
    key.verify(data, &signature, false).map_err(|_| "Signature incorrecte : mise à jour refusée".to_string())
}

async fn install(part: &Path, target: &Path, hash: Sha256, expected: &str) -> Result<(), String> {
    let actual: String = hash.finalize().iter().map(|b| format!("{b:02x}")).collect();
    if actual != expected {
        return Err("Fichier corrompu (empreinte différente)".into());
    }
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        tokio::fs::set_permissions(part, std::fs::Permissions::from_mode(0o755)).await.map_err(|e| e.to_string())?;
    }
    // Renommer est atomique : l'ancienne version reste intacte tant que la nouvelle n'est pas en place.
    tokio::fs::rename(part, target).await.map_err(|e| format!("Remplacement impossible : {e}"))
}
