//! Intégration au système d'iOS, l'équivalent de MPRIS / SMTC sur ordinateur :
//! - la session audio « lecture » : le son continue écran verrouillé, en arrière-plan et avec le bouton silencieux ;
//! - le lecteur de l'écran verrouillé, du Centre de contrôle, de CarPlay et des écouteurs (titre, pochette, position,
//!   lecture / pause, suivant, précédent, déplacement dans le titre) ;
//! - les interruptions (appel, alarme, Siri) et les écouteurs débranchés.
//!
//! Ailleurs qu'iOS, toutes ces fonctions existent mais ne font rien : l'appli n'a pas à les entourer de `cfg`.

/// Commande reçue du système (écran verrouillé, Centre de contrôle, écouteurs, CarPlay).
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Remote {
    Play,
    Pause,
    Toggle,
    Next,
    Previous,
    /// Position choisie sur la barre de l'écran verrouillé.
    Seek { position_ms: i64 },
}

/// Ce qui arrive à la sortie audio.
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Audio {
    /// Un appel, une alarme ou Siri a pris le son : iOS a arrêté la sortie.
    Interrupted,
    /// L'interruption est finie. `resume` : iOS suggère de reprendre la lecture (vrai après un appel, pas quand une
    /// autre appli a pris la main pour de bon).
    Resumed { resume: bool },
    /// Les écouteurs (filaires ou Bluetooth) ont été débranchés : la musique ne doit pas partir dans le haut-parleur.
    Unplugged,
}

/// Le titre affiché sur l'écran verrouillé.
#[derive(Debug, Clone, Default, PartialEq)]
pub struct Info {
    pub title: String,
    pub artist: String,
    pub album: String,
    pub duration_ms: i64,
    pub position_ms: i64,
    pub playing: bool,
}

/// Ce que l'utilisateur touche dans les barres natives de l'iPhone (onglets, mini lecteur), ou ce qu'elles annoncent.
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Chrome {
    /// Onglet choisi : 0 Accueil, 1 Rechercher, 2 Bibliothèque.
    Tab(usize),
    /// Toucher sur le mini lecteur : ouvrir le lecteur plein écran.
    OpenPlayer,
    Toggle,
    Next,
    /// Hauteur (en points) que les barres couvrent en bas de l'écran : la page la laisse libre.
    Inset(f64),
}

#[cfg(target_os = "ios")]
mod imp;
#[cfg(target_os = "ios")]
pub mod chrome;

#[cfg(target_os = "ios")]
pub use imp::{activate, set_artwork, set_now_playing, setup};

/// Prépare la session audio et branche les commandes du système. À appeler une fois, sur le fil principal.
#[cfg(not(target_os = "ios"))]
pub fn setup(_remote: impl Fn(Remote) + Send + Sync + 'static, _audio: impl Fn(Audio) + Send + Sync + 'static) {}

/// (Ré)active la session audio, par exemple après une interruption.
#[cfg(not(target_os = "ios"))]
pub fn activate() {}

/// Le titre de l'écran verrouillé, ou `None` pour l'effacer.
#[cfg(not(target_os = "ios"))]
pub fn set_now_playing(_info: Option<Info>) {}

/// La pochette du titre affiché (JPEG, PNG ou WebP), ou `None` pour l'enlever.
#[cfg(not(target_os = "ios"))]
pub fn set_artwork(_image: Option<Vec<u8>>) {}
