//! La chanson derrière un clip vidéo : sa pochette d'album, et un meilleur départ pour les recommandations
//! (la radio d'un clip ne donne que des clips). Le titre lu, gardé ou partagé reste le clip.
use crate::innertube::{InnerTube, Result, SearchFilter};
use crate::matcher::{base_title, best, main_artist, normalize};
use crate::parser::YtItem;
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::Mutex;
use tokio::sync::Semaphore;
use unison_core::model::Track;

const MAX_KNOWN: usize = 2_000;
const MAX_SEARCHES: usize = 3;
/// Au-delà, ce n'est plus la même chanson avec quelques scènes en plus.
const MAX_GAP_MS: i64 = 90_000;

/// Un clip a pour pochette une image de la vidéo, une chanson celle de son album.
pub fn is_clip(t: &Track) -> bool {
    t.id.len() == 11 && t.cover.contains("ytimg.com/")
}

/// Certaines chaînes écrivent « Artiste - Titre ».
fn song_title(t: &Track) -> &str {
    match t.title.split_once(" - ") {
        Some((before, after)) if [t.artist.as_str(), main_artist(&t.artist)].iter().any(|a| normalize(a) == normalize(before)) => after,
        _ => &t.title,
    }
}

/// La même chanson par le même artiste. Un clip a souvent une intro ou une fin en plus : sa durée ne compte pas.
pub fn pick(clip: &Track, songs: Vec<Track>) -> Option<Track> {
    if clip.artist.trim().is_empty() {
        return None;
    }
    let want = Track { title: song_title(clip).into(), duration_ms: 0, ..clip.clone() };
    best(&want, songs.into_iter().filter(|s| s.id != clip.id && !s.artist.trim().is_empty() && !s.cover.is_empty() && !is_clip(s)).collect())
}

fn mostly_clips(tracks: &[Track]) -> bool {
    tracks.iter().filter(|t| is_clip(t)).count() * 2 > tracks.len()
}

/// Même titre et même artiste, qu'il s'agisse du clip ou de la chanson.
pub fn same_song_key(t: &Track) -> String {
    format!("{}\n{}", normalize(&base_title(song_title(t))), normalize(main_artist(&t.artist)))
}

/// Les réponses trouvées, gardées d'un lancement à l'autre ; `None` (pas de chanson sûre) jusqu'à la fermeture.
pub struct Clips {
    file: PathBuf,
    known: Mutex<HashMap<String, Option<Track>>>,
    searches: Semaphore,
}

impl Clips {
    pub fn open(file: PathBuf) -> Self {
        let known = std::fs::read(&file).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or_default();
        Self { file, known: Mutex::new(known), searches: Semaphore::new(MAX_SEARCHES) }
    }

    /// La chanson de `clip`, ou `None`. Une panne de réseau n'est pas retenue.
    pub async fn song(&self, yt: &InnerTube, clip: &Track) -> Result<Option<Track>> {
        if !is_clip(clip) {
            return Ok(None);
        }
        if let Some(k) = self.known(clip) {
            return Ok(k);
        }
        let _turn = self.searches.acquire().await;
        self.find(yt, clip).await
    }

    /// Vrai si une chanson est peut-être à jouer à la place de `t` : un clip, ou un titre que sa radio a trahi.
    pub fn may_have_audio(&self, t: &Track) -> bool {
        is_clip(t) || self.known(t).flatten().is_some()
    }

    /// La chanson à jouer à la place de `clip`. Sans attendre son tour derrière les pochettes de l'accueil.
    pub async fn audio(&self, yt: &InnerTube, clip: &Track) -> Result<Option<Track>> {
        if !self.may_have_audio(clip) {
            return Ok(None);
        }
        let close = |s: &Track| clip.duration_ms <= 0 || s.duration_ms <= 0 || (clip.duration_ms - s.duration_ms).abs() <= MAX_GAP_MS;
        Ok(self.find(yt, clip).await?.filter(close))
    }

    async fn find(&self, yt: &InnerTube, clip: &Track) -> Result<Option<Track>> {
        if let Some(k) = self.known(clip) {
            return Ok(k);
        }
        let query = format!("{} {}", base_title(song_title(clip)), main_artist(&clip.artist));
        let hits = yt.search(query.trim(), SearchFilter::Songs).await?;
        let song = pick(clip, hits.into_iter().filter_map(|i| if let YtItem::Song(t) = i { Some(t) } else { None }).collect());
        self.remember(&clip.id, song.clone());
        Ok(song)
    }

    /// La radio de `t` et le titre dont elle part : la chanson d'un clip si on la trouve, sinon `t`.
    pub async fn radio(&self, yt: &InnerTube, t: &Track) -> Result<(String, Vec<Track>)> {
        let song = self.song(yt, t).await.ok().flatten();
        let id = song.as_ref().map_or(&t.id, |s| &s.id).clone();
        let tracks = yt.radio(&id).await?;
        // Un clip a parfois la pochette de l'album : c'est sa radio, faite de clips, qui le trahit.
        if song.is_none() && mostly_clips(&tracks) {
            if let Ok(Some(song)) = self.find(yt, t).await {
                let better = yt.radio(&song.id).await?;
                return Ok((song.id, better));
            }
        }
        Ok((id, tracks))
    }

    fn known(&self, clip: &Track) -> Option<Option<Track>> {
        self.known.lock().unwrap().get(&clip.id).cloned()
    }

    fn remember(&self, id: &str, song: Option<Track>) {
        let mut known = self.known.lock().unwrap();
        if known.len() >= MAX_KNOWN {
            known.clear();
        }
        let found = song.is_some();
        known.insert(id.into(), song);
        if found {
            let kept: HashMap<_, _> = known.iter().filter(|(_, s)| s.is_some()).collect();
            if let Ok(json) = serde_json::to_vec(&kept) {
                let _ = std::fs::write(&self.file, json);
            }
        }
    }

    /// Oublie tout : ces réponses disent ce qui a été écouté.
    pub fn clear(&self) {
        self.known.lock().unwrap().clear();
        let _ = std::fs::remove_file(&self.file);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const THUMB: &str = "https://i.ytimg.com/vi/7iNbnineUCI/hqdefault.jpg";

    fn clip(title: &str, artist: &str) -> Track {
        Track { id: "7iNbnineUCI".into(), title: title.into(), artist: artist.into(), cover: THUMB.into(), duration_ms: 240_000, ..Default::default() }
    }

    fn song(title: &str, artist: &str) -> Track {
        Track { id: "songsongson".into(), title: title.into(), artist: artist.into(), cover: "https://yt3.googleusercontent.com/a=w544-h544".into(), duration_ms: 181_000, ..Default::default() }
    }

    #[test]
    fn a_clip_finds_its_song_whatever_its_length() {
        let album = song("The Kids Aren't Alright", "The Offspring");
        for title in ["The Kids Aren't Alright", "The Offspring - The Kids Aren't Alright (Official Music Video)"] {
            assert_eq!(pick(&clip(title, "The Offspring"), vec![song("The Kids Aren't Alright", "Twinkle Twinkle"), album.clone()]), Some(album.clone()));
        }
    }

    #[test]
    fn never_another_artist_version_or_thumbnail() {
        let c = clip("The Kids Aren't Alright", "The Offspring");
        assert_eq!(pick(&c, vec![song("The Kids Aren't Alright", "Twinkle Twinkle")]), None);
        assert_eq!(pick(&c, vec![song("The Kids Aren't Alright (Live)", "The Offspring")]), None);
        assert_eq!(pick(&c, vec![song("Self Esteem", "The Offspring")]), None);
        assert_eq!(pick(&c, vec![Track { cover: THUMB.into(), ..song(&c.title, &c.artist) }]), None);
        assert_eq!(pick(&clip(&c.title, ""), vec![song(&c.title, "The Offspring")]), None);
    }

    #[test]
    fn a_radio_made_of_clips_is_recognised() {
        let (c, s) = (clip("A", "B"), song("A", "B"));
        assert!(mostly_clips(&[c.clone(), c.clone(), s.clone()]));
        assert!(!mostly_clips(&[c, s.clone(), s]));
        assert!(!mostly_clips(&[]));
    }

    #[test]
    fn a_clip_and_its_song_share_a_key() {
        assert_eq!(same_song_key(&clip("Ariana Grande - positions (official video)", "Ariana Grande")), same_song_key(&song("positions", "Ariana Grande")));
        assert_ne!(same_song_key(&song("positions", "Ariana Grande")), same_song_key(&song("pov", "Ariana Grande")));
    }

    #[test]
    fn found_songs_are_kept_on_disk_until_cleared() {
        let file = std::env::temp_dir().join(format!("unison-clips-{}.json", std::process::id()));
        let c = clip("A", "B");
        let clips = Clips::open(file.clone());
        clips.remember("inconnu", None);
        clips.remember(&c.id, Some(song("A", "B")));
        let again = Clips::open(file.clone());
        assert_eq!(again.known(&c), Some(Some(song("A", "B"))));
        assert_eq!(again.known.lock().unwrap().len(), 1);
        again.clear();
        assert!(!file.exists() && again.known(&c).is_none());
    }
}
