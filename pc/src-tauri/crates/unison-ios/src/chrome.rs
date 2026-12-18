//! La barre d'onglets et le mini lecteur de l'iPhone, en vrais composants UIKit posés sur la page : sur iOS 26 ils
//! prennent le verre « Liquid Glass » du système (UITabBar, UIGlassEffect), et le flou habituel avant. Comme sur
//! Android, trois onglets (Accueil, Rechercher, Bibliothèque) et, au-dessus, le titre en cours.
//!
//! Tout se passe sur le fil principal : les vues vivent dans un `thread_local`.
use crate::Chrome;
use block2::RcBlock;
use objc2::rc::Retained;
use objc2::runtime::{AnyClass, ProtocolObject};
use objc2::{MainThreadMarker, MainThreadOnly, define_class, msg_send};
use objc2_core_foundation::CGFloat;
use objc2_foundation::{NSArray, NSData, NSObject, NSObjectProtocol, NSString};
use objc2_ui_kit::{
    NSLayoutConstraint, NSTextAlignment, UIAction, UIBlurEffect, UIBlurEffectStyle, UIButton, UIButtonType, UIColor,
    UIControlContentHorizontalAlignment, UIControlEvents, UIControlState, UIFont, UIFontWeightSemibold, UIFontWeightRegular,
    UIGlassEffect, UIGlassEffectStyle, UIImage, UIImageSymbolConfiguration, UIImageSymbolWeight, UIImageView, UILabel,
    UITabBar, UITabBarDelegate, UITabBarItem, UIUserInterfaceStyle, UIView, UIViewContentMode, UIVisualEffect,
    UIVisualEffectView,
};
use std::cell::RefCell;
use std::ptr::NonNull;

const TABS: [(&str, &str, &str); 3] = [
    ("Accueil", "house", "house.fill"),
    ("Rechercher", "magnifyingglass", "magnifyingglass"),
    ("Bibliothèque", "square.stack", "square.stack.fill"),
];
const MINI_HEIGHT: CGFloat = 56.0;

struct Views {
    root: Retained<UIView>,
    bar: Retained<UITabBar>,
    items: Vec<Retained<UITabBarItem>>,
    mini: Retained<UIVisualEffectView>,
    cover: Retained<UIImageView>,
    title: Retained<UILabel>,
    artist: Retained<UILabel>,
    play: Retained<UIButton>,
    _delegate: Retained<TabDelegate>,
    on: Box<dyn Fn(Chrome)>,
    /// Ce que la page veut voir : onglets, mini lecteur (s'il y a un titre).
    want_bar: bool,
    want_mini: bool,
    has_track: bool,
    playing: bool,
}

thread_local! {
    static VIEWS: RefCell<Option<Views>> = const { RefCell::new(None) };
}

define_class!(
    #[unsafe(super(NSObject))]
    #[thread_kind = MainThreadOnly]
    #[name = "UnisonTabBarDelegate"]
    struct TabDelegate;

    unsafe impl NSObjectProtocol for TabDelegate {}

    unsafe impl UITabBarDelegate for TabDelegate {
        #[unsafe(method(tabBar:didSelectItem:))]
        fn did_select(&self, _bar: &UITabBar, item: &UITabBarItem) {
            let tag = item.tag();
            emit(Chrome::Tab(tag.max(0) as usize));
        }
    }
);

impl TabDelegate {
    fn new(mtm: MainThreadMarker) -> Retained<Self> {
        let this = Self::alloc(mtm).set_ivars(());
        unsafe { msg_send![super(this), init] }
    }
}

fn emit(event: Chrome) {
    // L'appel se fait hors de l'emprunt : le rappel peut lui-même toucher aux vues.
    let on: Option<*const dyn Fn(Chrome)> = VIEWS.with_borrow(|v| v.as_ref().map(|v| &*v.on as *const dyn Fn(Chrome)));
    if let Some(f) = on {
        unsafe { (*f)(event) };
    }
}

fn symbol(name: &str, size: CGFloat, mtm: MainThreadMarker) -> Option<Retained<UIImage>> {
    let _ = mtm;
    let image = UIImage::systemImageNamed(&NSString::from_str(name))?;
    let config = UIImageSymbolConfiguration::configurationWithPointSize_weight(size, UIImageSymbolWeight::Semibold);
    image.imageByApplyingSymbolConfiguration(&config)
}

/// Le verre d'iOS 26 s'il existe, sinon le flou sombre des barres système.
fn glass(mtm: MainThreadMarker) -> Retained<UIVisualEffect> {
    if AnyClass::get(c"UIGlassEffect").is_some() {
        let effect = UIGlassEffect::effectWithStyle(UIGlassEffectStyle::Regular, mtm);
        effect.setInteractive(true);
        Retained::into_super(effect)
    } else {
        Retained::into_super(UIBlurEffect::effectWithStyle(UIBlurEffectStyle::SystemChromeMaterialDark, mtm))
    }
}

fn button(icon: &str, size: CGFloat, run: impl Fn() + 'static, mtm: MainThreadMarker) -> Retained<UIButton> {
    let b = UIButton::buttonWithType(UIButtonType::System, mtm);
    if let Some(img) = symbol(icon, size, mtm) {
        b.setImage_forState(Some(&img), UIControlState::Normal);
    }
    unsafe { b.setTintColor(Some(&UIColor::whiteColor())) };
    let handler = RcBlock::new(move |_: NonNull<UIAction>| run());
    // UIAction copie le bloc : il peut être relâché ici.
    let action = unsafe { UIAction::actionWithHandler(RcBlock::as_ptr(&handler), mtm) };
    b.addAction_forControlEvents(&action, UIControlEvents::TouchUpInside);
    b.setTranslatesAutoresizingMaskIntoConstraints(false);
    b
}

fn label(size: CGFloat, weight: CGFloat, color: &UIColor, mtm: MainThreadMarker) -> Retained<UILabel> {
    let l = UILabel::new(mtm);
    unsafe {
        l.setFont(Some(&UIFont::systemFontOfSize_weight(size, weight)));
        l.setTextColor(Some(color));
    }
    l.setTextAlignment(NSTextAlignment::Left);
    l.setTranslatesAutoresizingMaskIntoConstraints(false);
    l
}

/// Pose les onglets et le mini lecteur sur `root` (la vue de la page). `on` reçoit les touchers.
///
/// # Safety
/// `root` doit être une `UIView` vivante ; à appeler sur le fil principal.
pub unsafe fn install(root: *mut std::ffi::c_void, on: impl Fn(Chrome) + 'static) {
    let Some(mtm) = MainThreadMarker::new() else { return };
    let Some(webview) = (unsafe { Retained::retain(root.cast::<UIView>()) }) else { return };
    // Balayer depuis le bord gauche revient à la page précédente, comme dans Safari.
    let _: () = unsafe { msg_send![&*webview, setAllowsBackForwardNavigationGestures: true] };
    // Posées à côté de la page (et non dedans) : elles ne défilent pas avec elle.
    let root = webview.superview().unwrap_or(webview);
    // L'appli est sombre : le verre et les icônes suivent, quel que soit le réglage de l'iPhone.
    root.setOverrideUserInterfaceStyle(UIUserInterfaceStyle::Dark);

    // ---- Onglets ----
    let bar = UITabBar::new(mtm);
    bar.setTranslatesAutoresizingMaskIntoConstraints(false);
    unsafe { bar.setTintColor(Some(&UIColor::whiteColor())) };
    let items: Vec<Retained<UITabBarItem>> = TABS
        .iter()
        .enumerate()
        .map(|(i, (title, line, fill))| {
            let item = UITabBarItem::initWithTitle_image_selectedImage(
                UITabBarItem::alloc(mtm),
                Some(&NSString::from_str(title)),
                symbol(line, 18.0, mtm).as_deref(),
                symbol(fill, 18.0, mtm).as_deref(),
            );
            item.setTag(i as isize);
            item
        })
        .collect();
    let refs: Vec<&UITabBarItem> = items.iter().map(|i| &**i).collect();
    bar.setItems_animated(Some(&NSArray::from_slice(&refs)), false);
    bar.setSelectedItem(Some(&items[0]));
    let delegate = TabDelegate::new(mtm);
    bar.setDelegate(Some(ProtocolObject::from_ref(&*delegate)));
    root.addSubview(&bar);

    // ---- Mini lecteur : une capsule de verre au-dessus des onglets ----
    let mini = UIVisualEffectView::initWithEffect(UIVisualEffectView::alloc(mtm), Some(&glass(mtm)));
    mini.setTranslatesAutoresizingMaskIntoConstraints(false);
    let layer = mini.layer();
    layer.setCornerRadius(MINI_HEIGHT / 2.0);
    layer.setMasksToBounds(true);
    let content = mini.contentView();

    let open = button("", 1.0, || emit(Chrome::OpenPlayer), mtm);
    open.setContentHorizontalAlignment(UIControlContentHorizontalAlignment::Fill);
    content.addSubview(&open);

    let cover = UIImageView::new(mtm);
    cover.setTranslatesAutoresizingMaskIntoConstraints(false);
    cover.setContentMode(UIViewContentMode::ScaleAspectFill);
    cover.layer().setCornerRadius(10.0);
    cover.layer().setMasksToBounds(true);
    cover.setBackgroundColor(Some(&UIColor::colorWithWhite_alpha(1.0, 0.08)));
    cover.setUserInteractionEnabled(false);
    content.addSubview(&cover);

    let title = label(15.0, unsafe { UIFontWeightSemibold }, &UIColor::whiteColor(), mtm);
    let artist = label(13.0, unsafe { UIFontWeightRegular }, &UIColor::colorWithWhite_alpha(1.0, 0.65), mtm);
    title.setUserInteractionEnabled(false);
    artist.setUserInteractionEnabled(false);
    content.addSubview(&title);
    content.addSubview(&artist);

    let play = button("play.fill", 21.0, || emit(Chrome::Toggle), mtm);
    let next = button("forward.fill", 19.0, || emit(Chrome::Next), mtm);
    content.addSubview(&play);
    content.addSubview(&next);
    mini.setHidden(true);
    root.addSubview(&mini);

    // ---- Placement ----
    let c = |a: Retained<NSLayoutConstraint>| a;
    let constraints = [
        c(bar.leadingAnchor().constraintEqualToAnchor(&root.leadingAnchor())),
        c(bar.trailingAnchor().constraintEqualToAnchor(&root.trailingAnchor())),
        c(bar.bottomAnchor().constraintEqualToAnchor(&root.bottomAnchor())),
        c(mini.leadingAnchor().constraintEqualToAnchor_constant(&root.safeAreaLayoutGuide().leadingAnchor(), 12.0)),
        c(mini.trailingAnchor().constraintEqualToAnchor_constant(&root.safeAreaLayoutGuide().trailingAnchor(), -12.0)),
        c(mini.bottomAnchor().constraintEqualToAnchor_constant(&bar.topAnchor(), -8.0)),
        c(mini.heightAnchor().constraintEqualToConstant(MINI_HEIGHT)),
        c(open.leadingAnchor().constraintEqualToAnchor(&content.leadingAnchor())),
        c(open.trailingAnchor().constraintEqualToAnchor(&content.trailingAnchor())),
        c(open.topAnchor().constraintEqualToAnchor(&content.topAnchor())),
        c(open.bottomAnchor().constraintEqualToAnchor(&content.bottomAnchor())),
        c(cover.leadingAnchor().constraintEqualToAnchor_constant(&content.leadingAnchor(), 8.0)),
        c(cover.centerYAnchor().constraintEqualToAnchor(&content.centerYAnchor())),
        c(cover.widthAnchor().constraintEqualToConstant(40.0)),
        c(cover.heightAnchor().constraintEqualToConstant(40.0)),
        c(title.leadingAnchor().constraintEqualToAnchor_constant(&cover.trailingAnchor(), 12.0)),
        c(title.trailingAnchor().constraintEqualToAnchor_constant(&play.leadingAnchor(), -4.0)),
        c(title.bottomAnchor().constraintEqualToAnchor_constant(&content.centerYAnchor(), 1.0)),
        c(artist.leadingAnchor().constraintEqualToAnchor(&title.leadingAnchor())),
        c(artist.trailingAnchor().constraintEqualToAnchor(&title.trailingAnchor())),
        c(artist.topAnchor().constraintEqualToAnchor_constant(&content.centerYAnchor(), 2.0)),
        c(next.trailingAnchor().constraintEqualToAnchor_constant(&content.trailingAnchor(), -10.0)),
        c(next.centerYAnchor().constraintEqualToAnchor(&content.centerYAnchor())),
        c(next.widthAnchor().constraintEqualToConstant(44.0)),
        c(next.heightAnchor().constraintEqualToConstant(44.0)),
        c(play.trailingAnchor().constraintEqualToAnchor(&next.leadingAnchor())),
        c(play.centerYAnchor().constraintEqualToAnchor(&content.centerYAnchor())),
        c(play.widthAnchor().constraintEqualToConstant(44.0)),
        c(play.heightAnchor().constraintEqualToConstant(44.0)),
    ];
    let refs: Vec<&NSLayoutConstraint> = constraints.iter().map(|c| &**c).collect();
    NSLayoutConstraint::activateConstraints(&NSArray::from_slice(&refs), mtm);

    VIEWS.set(Some(Views {
        root,
        bar,
        items,
        mini,
        cover,
        title,
        artist,
        play,
        _delegate: delegate,
        on: Box::new(on),
        want_bar: true,
        want_mini: true,
        has_track: false,
        playing: false,
    }));
    refresh(false);
}

/// Montre ou cache les vues selon ce que veut la page et s'il y a un titre, puis dit à la page la hauteur couverte.
fn refresh(animated: bool) {
    let inset = VIEWS.with_borrow(|v| {
        let v = v.as_ref()?;
        let bar_alpha: CGFloat = if v.want_bar { 1.0 } else { 0.0 };
        let mini_shown = v.want_bar && v.want_mini && v.has_track;
        let apply = {
            let (bar, mini) = (v.bar.clone(), v.mini.clone());
            move || {
                bar.setAlpha(bar_alpha);
                mini.setAlpha(if mini_shown { 1.0 } else { 0.0 });
            }
        };
        if mini_shown {
            v.mini.setHidden(false);
        }
        v.bar.setUserInteractionEnabled(v.want_bar);
        v.mini.setUserInteractionEnabled(mini_shown);
        if animated {
            let block = RcBlock::new(apply);
            UIView::animateWithDuration_animations(0.25, &block, MainThreadMarker::new()?);
        } else {
            apply();
        }
        v.root.layoutIfNeeded();
        let height = v.root.bounds().size.height;
        let top = if mini_shown { v.mini.frame().origin.y } else { v.bar.frame().origin.y };
        Some(if v.want_bar { (height - top).max(0.0) } else { 0.0 })
    });
    if let Some(h) = inset {
        emit(Chrome::Inset(h));
    }
}

/// La page choisit : onglets visibles ou non (lecteur plein écran, blind test…), et l'onglet allumé.
pub fn show(bar: bool, mini: bool, tab: Option<usize>) {
    VIEWS.with_borrow_mut(|v| {
        let Some(v) = v.as_mut() else { return };
        v.want_bar = bar;
        v.want_mini = mini;
        match tab.and_then(|t| v.items.get(t)) {
            Some(item) => v.bar.setSelectedItem(Some(item)),
            None => v.bar.setSelectedItem(None),
        }
    });
    refresh(true);
}

/// Le titre du mini lecteur, ou `None` quand rien n'est en lecture.
pub fn track(now: Option<(String, String, bool)>) {
    let changed = VIEWS.with_borrow_mut(|v| {
        let Some(v) = v.as_mut() else { return false };
        let had = v.has_track;
        v.has_track = now.is_some();
        if let Some((title, artist, playing)) = &now {
            v.title.setText(Some(&NSString::from_str(title)));
            v.artist.setText(Some(&NSString::from_str(artist)));
            if v.playing != *playing || !had {
                v.playing = *playing;
                if let Some(mtm) = MainThreadMarker::new()
                    && let Some(img) = symbol(if *playing { "pause.fill" } else { "play.fill" }, 21.0, mtm)
                {
                    v.play.setImage_forState(Some(&img), UIControlState::Normal);
                }
            }
        }
        had != v.has_track
    });
    if changed {
        refresh(true);
    }
}

/// La pochette du mini lecteur.
pub fn cover(bytes: Option<&[u8]>) {
    VIEWS.with_borrow(|v| {
        let Some(v) = v.as_ref() else { return };
        let image = bytes.and_then(|b| UIImage::imageWithData(&NSData::with_bytes(b)));
        v.cover.setImage(image.as_deref());
    });
}
