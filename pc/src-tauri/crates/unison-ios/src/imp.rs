use crate::{Audio, Info, Remote};
use block2::RcBlock;
use objc2::rc::Retained;
use objc2::runtime::AnyObject;
use objc2::{AnyThread, msg_send};
use objc2_avf_audio::{
    AVAudioSession, AVAudioSessionCategoryPlayback, AVAudioSessionInterruptionNotification, AVAudioSessionInterruptionOptionKey,
    AVAudioSessionInterruptionOptions, AVAudioSessionInterruptionType, AVAudioSessionInterruptionTypeKey,
    AVAudioSessionRouteChangeNotification, AVAudioSessionRouteChangeReason, AVAudioSessionRouteChangeReasonKey,
};
use objc2_core_foundation::CGSize;
use objc2_foundation::{NSData, NSMutableDictionary, NSNotification, NSNotificationCenter, NSNumber, NSString};
use objc2_media_player::{
    MPChangePlaybackPositionCommandEvent, MPMediaItemArtwork, MPMediaItemPropertyAlbumTitle, MPMediaItemPropertyArtist,
    MPMediaItemPropertyArtwork, MPMediaItemPropertyPlaybackDuration, MPMediaItemPropertyTitle, MPNowPlayingInfoCenter,
    MPNowPlayingInfoPropertyElapsedPlaybackTime, MPNowPlayingInfoPropertyPlaybackRate, MPRemoteCommand, MPRemoteCommandEvent,
    MPRemoteCommandCenter, MPRemoteCommandHandlerStatus,
};
use objc2_ui_kit::UIImage;
use std::ptr::NonNull;
use std::sync::{Arc, Mutex};

/// Ce qui est affiché, pour tout redessiner quand une partie change (le système ne garde que le dernier dictionnaire).
static SHOWN: Mutex<(Option<Info>, Option<Vec<u8>>)> = Mutex::new((None, None));

pub fn activate() {
    let session = unsafe { AVAudioSession::sharedInstance() };
    if let Some(category) = unsafe { AVAudioSessionCategoryPlayback }
        && let Err(e) = unsafe { session.setCategory_error(category) }
    {
        eprintln!("[ios] catégorie audio : {e:?}");
    }
    if let Err(e) = unsafe { session.setActive_error(true) } {
        eprintln!("[ios] session audio : {e:?}");
    }
}

pub fn setup(remote: impl Fn(Remote) + Send + Sync + 'static, audio: impl Fn(Audio) + Send + Sync + 'static) {
    activate();
    commands(Arc::new(remote));
    observe(Arc::new(audio));
}

fn commands(remote: Arc<dyn Fn(Remote) + Send + Sync>) {
    let center = unsafe { MPRemoteCommandCenter::sharedCommandCenter() };
    let simple = |command: Retained<MPRemoteCommand>, what: Remote| {
        let remote = remote.clone();
        let handler = RcBlock::new(move |_: NonNull<MPRemoteCommandEvent>| {
            remote(what);
            MPRemoteCommandHandlerStatus::Success
        });
        unsafe {
            command.setEnabled(true);
            // La cible est retenue par la commande, pour toute la vie de l'appli.
            let _ = command.addTargetWithHandler(&handler);
        }
    };
    unsafe {
        simple(center.playCommand(), Remote::Play);
        simple(center.pauseCommand(), Remote::Pause);
        simple(center.togglePlayPauseCommand(), Remote::Toggle);
        simple(center.stopCommand(), Remote::Pause);
        simple(center.nextTrackCommand(), Remote::Next);
        simple(center.previousTrackCommand(), Remote::Previous);
        // Sans ça, iOS met des boutons « reculer / avancer de 15 s » à la place de précédent / suivant.
        center.skipForwardCommand().setEnabled(false);
        center.skipBackwardCommand().setEnabled(false);
    }
    let seek = unsafe { center.changePlaybackPositionCommand() };
    let handler = RcBlock::new(move |event: NonNull<MPRemoteCommandEvent>| {
        let event = unsafe { event.as_ref() };
        match event.downcast_ref::<MPChangePlaybackPositionCommandEvent>() {
            Some(e) => {
                let seconds = unsafe { e.positionTime() };
                remote(Remote::Seek { position_ms: (seconds * 1000.0).max(0.0) as i64 });
                MPRemoteCommandHandlerStatus::Success
            }
            None => MPRemoteCommandHandlerStatus::CommandFailed,
        }
    });
    unsafe {
        seek.setEnabled(true);
        let _ = seek.addTargetWithHandler(&handler);
    }
}

/// Entier (`NSUInteger`) rangé sous `key` dans les infos de la notification.
fn number(note: &NSNotification, key: Option<&'static NSString>) -> Option<usize> {
    let info = note.userInfo()?;
    let value = info.objectForKey(key?)?;
    let n = value.downcast::<NSNumber>().ok()?;
    Some(n.unsignedIntegerValue())
}

fn observe(audio: Arc<dyn Fn(Audio) + Send + Sync>) {
    let center = NSNotificationCenter::defaultCenter();
    let on_interruption = {
        let audio = audio.clone();
        RcBlock::new(move |note: NonNull<NSNotification>| {
            let note = unsafe { note.as_ref() };
            let kind = number(note, unsafe { AVAudioSessionInterruptionTypeKey });
            if kind == Some(AVAudioSessionInterruptionType::Began.0) {
                audio(Audio::Interrupted);
            } else if kind == Some(AVAudioSessionInterruptionType::Ended.0) {
                let options = number(note, unsafe { AVAudioSessionInterruptionOptionKey }).unwrap_or(0);
                activate();
                audio(Audio::Resumed { resume: options & AVAudioSessionInterruptionOptions::ShouldResume.0 != 0 });
            }
        })
    };
    let on_route = RcBlock::new(move |note: NonNull<NSNotification>| {
        let note = unsafe { note.as_ref() };
        if number(note, unsafe { AVAudioSessionRouteChangeReasonKey }) == Some(AVAudioSessionRouteChangeReason::OldDeviceUnavailable.0) {
            audio(Audio::Unplugged);
        }
    });
    unsafe {
        // Les observateurs vivent aussi longtemps que l'appli : on ne les retire jamais.
        let a = center.addObserverForName_object_queue_usingBlock(AVAudioSessionInterruptionNotification, None, None, &on_interruption);
        let b = center.addObserverForName_object_queue_usingBlock(AVAudioSessionRouteChangeNotification, None, None, &on_route);
        std::mem::forget(a);
        std::mem::forget(b);
    }
}

pub fn set_now_playing(info: Option<Info>) {
    let mut shown = SHOWN.lock().unwrap();
    if info.is_none() {
        shown.1 = None;
    }
    shown.0 = info;
    publish(&shown.0, shown.1.as_deref());
}

pub fn set_artwork(image: Option<Vec<u8>>) {
    let mut shown = SHOWN.lock().unwrap();
    shown.1 = image;
    publish(&shown.0, shown.1.as_deref());
}

fn publish(info: &Option<Info>, image: Option<&[u8]>) {
    let center = unsafe { MPNowPlayingInfoCenter::defaultCenter() };
    let Some(info) = info else {
        unsafe { center.setNowPlayingInfo(None) };
        return;
    };
    let dict: Retained<NSMutableDictionary<NSString, AnyObject>> = NSMutableDictionary::new();
    let put = |key: &NSString, value: &AnyObject| unsafe { dict.setObject_forKey(value, objc2::runtime::ProtocolObject::from_ref(key)) };
    unsafe {
        put(MPMediaItemPropertyTitle, &NSString::from_str(&info.title));
        put(MPMediaItemPropertyArtist, &NSString::from_str(&info.artist));
        if !info.album.is_empty() {
            put(MPMediaItemPropertyAlbumTitle, &NSString::from_str(&info.album));
        }
        if info.duration_ms > 0 {
            put(MPMediaItemPropertyPlaybackDuration, &NSNumber::new_f64(info.duration_ms as f64 / 1000.0));
        }
        put(MPNowPlayingInfoPropertyElapsedPlaybackTime, &NSNumber::new_f64(info.position_ms.max(0) as f64 / 1000.0));
        put(MPNowPlayingInfoPropertyPlaybackRate, &NSNumber::new_f64(if info.playing { 1.0 } else { 0.0 }));
        if let Some(artwork) = image.and_then(artwork) {
            put(MPMediaItemPropertyArtwork, &artwork);
        }
        center.setNowPlayingInfo(Some(&dict));
    }
}

fn artwork(bytes: &[u8]) -> Option<Retained<MPMediaItemArtwork>> {
    let data = NSData::with_bytes(bytes);
    let image: Retained<UIImage> = UIImage::imageWithData(&data)?;
    let size: CGSize = unsafe { image.size() };
    let kept = image.clone();
    let handler = RcBlock::new(move |_: CGSize| -> NonNull<UIImage> { NonNull::from(&*kept) });
    // Le constructeur avec un `UIImage` n'est pas exposé par objc2 pour iOS : on l'appelle directement.
    let artwork: Retained<MPMediaItemArtwork> =
        unsafe { msg_send![MPMediaItemArtwork::alloc(), initWithBoundsSize: size, requestHandler: &*handler] };
    Some(artwork)
}
