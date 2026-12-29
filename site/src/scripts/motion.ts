import { gsap } from 'gsap';
import { ScrollTrigger } from 'gsap/ScrollTrigger';
import Lenis from 'lenis';

gsap.registerPlugin(ScrollTrigger);

const EASE = 'expo.out';
// Keep in step with the media queries in Stage.astro, Lyrics.astro and Desktop.astro.
const DESKTOP = '(min-width: 860px) and (min-height: 560px)';
let lenis: Lenis | null = null;

export function initMotion() {
  initNav();
  initMenu();
  bindToTop();
  // .js-motion is only set when the visitor allows motion (see Base.astro).
  if (!document.documentElement.classList.contains('js-motion')) return;

  // Smooth scroll driven by GSAP's ticker so ScrollTrigger reads the same frame.
  lenis = new Lenis({ lerp: 0.1, anchors: true, autoRaf: false });
  lenis.on('scroll', ScrollTrigger.update);
  gsap.ticker.add((time) => lenis?.raf(time * 1000));
  gsap.ticker.lagSmoothing(0);

  intro();
  // ScrollTriggers are created in page order, top to bottom.
  initStage();
  initLyrics();
  initDesktop();
  initMaterial();
  initCards();
  initTogether();
  initFooter();
  initMagnetic();
  document.fonts.ready.then(() => ScrollTrigger.refresh());
}

const scrub = (trigger: string | Element, start: string, end: string): ScrollTrigger.Vars => ({ trigger, start, end, scrub: 0.6 });

/* The one orchestrated moment: the rings slide in and interlock while the phones are dealt from the middle.
   The copy is readable from the first frame. */
function intro() {
  if (!document.querySelector('[data-hero]')) return;
  gsap.from('[data-hero-rings] [data-ring="left"]', { x: -620, duration: 1.8, ease: EASE });
  gsap.from('[data-hero-rings] [data-ring="right"]', { x: 620, duration: 1.8, ease: EASE });
  gsap.utils.toArray<HTMLElement>('[data-card]').forEach((card) => {
    const i = Number(card.dataset.card);
    gsap.from(card.querySelector('[data-card-body]'), {
      xPercent: i * -60,
      yPercent: 45 + Math.abs(i) * 12,
      rotation: i * -5,
      duration: 1.5,
      delay: Math.abs(i) * 0.09,
      ease: EASE,
    });
  });
  gsap.from('[data-hero-copy] > *', { y: 28, duration: 1.1, stagger: 0.06, ease: EASE });
}

/* Resting pose of a hero phone, i steps away from the middle. Keep in step with .card in Hero.astro. */
const FAN = (i: number) => ({ x: 0, y: 0, xPercent: i * 72, yPercent: Math.abs(i) * 6, rotation: i * 5, scale: 1 - Math.abs(i) * 0.1 });

/* Hero and colour fields. The fan rises and opens, its middle phone glides to the spot shared by the
   fields, then each colour opens as a circle from that phone, which no longer moves. */
function initStage() {
  const stage = document.querySelector<HTMLElement>('[data-stage]');
  const hold = stage?.querySelector<HTMLElement>('[data-hold]');
  const fan = stage?.querySelector<HTMLElement>('[data-fan]');
  const spot = stage?.querySelector<HTMLElement>('[data-spot]');
  if (!stage || !hold || !fan || !spot) return;
  const panels = gsap.utils.toArray<HTMLElement>('[data-panel]', stage);
  const cards = gsap.utils.toArray<HTMLElement>('[data-card]', stage);
  const middle = cards.find((c) => c.dataset.card === '0')!;

  // Centre of the shared phone, inside the pinned screen.
  const target = () => {
    const h = hold.getBoundingClientRect();
    const s = spot.getBoundingClientRect();
    return { x: s.left + s.width / 2 - h.left, y: s.top + s.height / 2 - h.top };
  };
  const circle = (radius: number) => () => `circle(${radius}% at ${target().x}px ${target().y}px)`;
  // Offsets from the fan's own layout, which transforms do not change.
  const toX = () => target().x - hold.clientWidth / 2;
  const toY = () => target().y - (fan.offsetTop + middle.offsetHeight / 2);

  const mm = gsap.matchMedia();
  mm.add(DESKTOP, () => {
    const tl = gsap.timeline({
      defaults: { ease: 'power2.inOut', duration: 1 },
      scrollTrigger: { trigger: stage, start: 'top top', end: 'bottom bottom', scrub: 0.8, invalidateOnRefresh: true },
    });

    // 1. The copy leaves, the fan rises to full height and opens into a row.
    tl.to('[data-hero-copy]', { y: -120, autoAlpha: 0, duration: 0.6, ease: 'power1.in' }, 0.12);
    tl.fromTo('[data-hero-rings]', { y: 0, scale: 1, rotation: 0 }, { y: () => toY() * 0.55, scale: 1.12, rotation: -8, duration: 1.2 }, 0.12);
    cards.forEach((card) => {
      const i = Number(card.dataset.card);
      const row = { y: toY, xPercent: i * 96, yPercent: Math.abs(i) * 3, rotation: i * 2.5, scale: 1 - Math.abs(i) * 0.08 };
      tl.fromTo(card, FAN(i), { ...row, duration: 1.2 }, 0.12);
      // 2. After a rest, the others leave by the sides while the middle one glides to the shared spot.
      if (i === 0) tl.to(card, { x: toX, duration: 0.95 }, 1.75);
      else tl.to(card, { x: () => Math.sign(i) * hold.clientWidth * 0.95, rotation: i * 9, duration: 0.95, ease: 'power2.in' }, 1.6);
    });
    tl.to('[data-hero-rings]', { x: toX, scale: 0.8, rotation: 20, duration: 1.1 }, 1.65);

    // 3. The colours.
    panels.forEach((panel, i) => {
      const label = `panel${i}`;
      // Each field rests on screen for a while before the next one opens.
      tl.addLabel(label, i ? '+=0.75' : 2.72)
        .fromTo(panel, { clipPath: circle(0) }, { clipPath: circle(150) }, label)
        .from(panel.querySelector('[data-panel-copy]')!.children, { y: 70, autoAlpha: 0, stagger: 0.08, duration: 0.55, ease: 'power3.out' }, `${label}+=0.4`)
        .from(panel.querySelector('[data-halo]'), { scale: 0.4, duration: 0.9, ease: 'power3.out' }, `${label}+=0.2`);
    });
    tl.to({}, { duration: 0.6 });

    return initParallax(stage, cards);
  });

  // Elsewhere the fan simply opens a little as it scrolls by.
  mm.add(`not all and ${DESKTOP}`, () => {
    cards.forEach((card) => {
      const i = Number(card.dataset.card);
      gsap.fromTo(card, FAN(i), { xPercent: i * 88, rotation: i * 8, ease: 'none', scrollTrigger: { trigger: fan, start: 'top 60%', end: 'bottom top', scrub: 0.6 } });
    });
  });
}

/* The hero's phones and rings lean gently towards the pointer, the front ones more. */
function initParallax(stage: HTMLElement, cards: HTMLElement[]) {
  if (!matchMedia('(pointer: fine)').matches) return;
  const follow = (el: Element, depth: number) => ({
    x: gsap.quickTo(el, 'x', { duration: 0.9, ease: 'power3' }),
    y: gsap.quickTo(el, 'y', { duration: 0.9, ease: 'power3' }),
    depth,
  });
  const layers = cards.map((c) => follow(c.querySelector('[data-card-body]')!, 34 - 11 * Math.abs(Number(c.dataset.card))));
  layers.push(follow(stage.querySelector('[data-hero-rings] svg')!, -26));
  const move = (px: number, py: number) =>
    layers.forEach((l) => {
      l.x(px * l.depth);
      l.y(py * l.depth);
    });
  // Centred again before the first colour opens, so the middle phone lines up with the next one.
  const resting = () => window.scrollY > window.innerHeight * 1.2;
  const onMove = (e: PointerEvent) => (resting() ? move(0, 0) : move(e.clientX / window.innerWidth - 0.5, e.clientY / window.innerHeight - 0.5));
  const onScroll = () => resting() && window.scrollY < window.innerHeight * 3 && move(0, 0);
  stage.addEventListener('pointermove', onMove);
  window.addEventListener('scroll', onScroll, { passive: true });
  return () => {
    stage.removeEventListener('pointermove', onMove);
    window.removeEventListener('scroll', onScroll);
  };
}

/* The player. The scroll plays the song: words light up one by one, and once a line is sung the lyrics move up
   to the next one while the light behind changes colour. */
function initLyrics() {
  const section = document.querySelector<HTMLElement>('[data-lyrics]');
  const view = section?.querySelector<HTMLElement>('[data-view]');
  const list = section?.querySelector<HTMLElement>('[data-lines]');
  const elapsed = section?.querySelector<HTMLElement>('[data-elapsed]');
  const left = section?.querySelector<HTMLElement>('[data-left]');
  if (!section || !view || !list || !elapsed || !left) return;
  const lines = gsap.utils.toArray<HTMLElement>('[data-line]', section);
  const glows = gsap.utils.toArray<HTMLElement>('[data-glow]', section);
  const SECONDS = 218;
  const clock = (s: number) => `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;

  const mm = gsap.matchMedia();
  mm.add({ desktop: DESKTOP, small: `not all and ${DESKTOP}` }, (ctx) => {
    const pinned = Boolean(ctx.conditions?.desktop);
    const state = { at: 0 };
    let live = pinned;

    // The line being sung stays at the same height; the others fade and blur with distance. Styles are written
    // directly: gsap.set() would be recorded by matchMedia and restored when the layout changes.
    let centres: number[] = [];
    const measure = () => (centres = lines.map((l) => l.offsetTop + l.offsetHeight / 2));
    const move = () => {
      if (!live) return;
      const from = Math.floor(state.at);
      const to = Math.min(from + 1, lines.length - 1);
      const centre = gsap.utils.interpolate(centres[from], centres[to], state.at - from);
      list.style.transform = `translate3d(0, ${view.clientHeight * 0.44 - centre}px, 0)`;
      lines.forEach((line, i) => {
        const d = Math.abs(i - state.at);
        line.classList.toggle('sung', d < 0.5);
        line.style.transform = `scale(${1 - Math.min(d, 1) * 0.06})`;
        line.style.opacity = String(Math.max(0.12, 1 - Math.min(d, 1) * 0.4 - Math.max(0, d - 1) * 0.16));
        line.style.filter = d < 0.05 ? 'none' : `blur(${Math.min(d * 1.3, 5)}px)`;
      });
    };

    const tl = gsap.timeline({
      defaults: { ease: 'none' },
      scrollTrigger: {
        ...(pinned ? scrub(section, 'top 35%', 'bottom bottom') : scrub(view, 'top 70%', 'bottom 60%')),
        onRefresh: () => {
          if (!pinned) return;
          measure();
          move();
        },
      },
      onUpdate: () => {
        if (pinned) move();
        const s = Math.round(tl.progress() * SECONDS);
        elapsed.textContent = clock(s);
        left.textContent = `−${clock(SECONDS - s)}`;
      },
    });
    const starts: number[] = [];
    lines.forEach((line, i) => {
      starts.push(tl.duration());
      line.querySelectorAll('.w').forEach((word) => {
        const duration = 0.25 + word.textContent!.length * 0.07;
        tl.fromTo(word, { '--p': '0%', y: pinned ? '0.05em' : 0 }, { '--p': '120%', y: 0, duration }, '>-0.1');
        if (pinned) tl.fromTo(word, { '--glow': 0 }, { '--glow': 0.6, duration }, '<');
      });
      if (i === lines.length - 1) return;
      // Moving on takes its own time, so a sung line stays in place for a moment.
      const label = `next${i}`;
      tl.addLabel(label, '+=0.25');
      if (pinned) tl.to(state, { at: i + 1, duration: 0.7, ease: 'power2.inOut' }, label);
      else tl.to({}, { duration: 0.1 }, label);
      glows.forEach((glow, k) => {
        const lit = (i + 1) % glows.length === k;
        tl.to(glow, { opacity: lit ? 1 : 0.4, scale: lit ? 1.25 : 0.9, xPercent: (k - 1) * (lit ? -22 : 8), duration: 0.8, ease: 'sine.inOut' }, label);
      });
    });
    tl.to({}, { duration: 0.5 });
    tl.fromTo('[data-progress]', { scaleX: 0 }, { scaleX: 1, duration: tl.duration() }, 0);
    if (pinned) {
      measure();
      move();
    }

    // Click a line to jump to it.
    const cleanups = lines.map((line, i) => {
      const button = line.querySelector('button');
      if (!button) return () => {};
      const jump = () => {
        const st = tl.scrollTrigger!;
        const y = st.start + ((starts[i] + 0.15) / tl.duration()) * (st.end - st.start);
        lenis?.scrollTo(y, { duration: 1.1 });
      };
      button.disabled = false;
      button.addEventListener('click', jump);
      return () => button.removeEventListener('click', jump);
    });
    return () => {
      cleanups.forEach((off) => off());
      live = false; // the timeline renders once more while it reverts
      [list, ...lines].forEach((el) => el.removeAttribute('style'));
      lines.forEach((line) => line.classList.remove('sung'));
    };
  });
}

/* The desktop app. Its window stands up and takes the screen, then the player slides over the home page. */
function initDesktop() {
  const section = document.querySelector<HTMLElement>('[data-desktop]');
  const hold = section?.querySelector<HTMLElement>('[data-desktop-hold]');
  const stand = section?.querySelector<HTMLElement>('[data-window]')?.parentElement;
  if (!section || !hold || !stand) return;
  const mm = gsap.matchMedia();
  mm.add(DESKTOP, () => {
    // From its place under the copy to the middle of the screen, a little lower because of the nav.
    const rise = () => hold.clientHeight / 2 + 34 - (stand.offsetTop + stand.offsetHeight / 2);
    gsap.fromTo('[data-window]', { y: 160, rotationX: 48 }, { y: 0, rotationX: 24, ease: 'none', scrollTrigger: scrub(section, 'top 90%', 'top top') });
    gsap
      .timeline({
        defaults: { ease: 'power2.inOut', duration: 1 },
        scrollTrigger: { ...scrub(section, 'top top', 'bottom bottom'), invalidateOnRefresh: true },
      })
      .to('[data-desktop-copy]', { y: -110, autoAlpha: 0, duration: 0.55, ease: 'power1.in' }, 0.12)
      .to(stand, { y: rise }, 0.12)
      .fromTo('[data-window]', { rotationX: 24 }, { rotationX: 0, immediateRender: false }, 0.12)
      .fromTo('[data-window-player]', { yPercent: 102, y: 0 }, { yPercent: 0, duration: 0.9 }, 1.6)
      .to({}, { duration: 0.7 });
  });
  mm.add(`not all and ${DESKTOP}`, () => {
    gsap.fromTo('[data-window-player]', { yPercent: 102, y: 0 }, { yPercent: 0, ease: 'power1.inOut', scrollTrigger: scrub(stand, 'center 70%', 'center 38%') });
  });
}

/* The shapes behind the phones turn with the scroll, as they do behind a playing cover in the app. */
function initMaterial() {
  if (!document.querySelector('[data-material]')) return;
  gsap.fromTo(
    '[data-material] [data-shape]',
    { rotation: (i) => (i % 2 ? 60 : -60), scale: 0.8 },
    { rotation: 0, scale: 1, ease: 'none', scrollTrigger: scrub('[data-material]', 'top bottom', 'bottom bottom') },
  );
}

/* Each card plays its own small drawing. */
function initCards() {
  if (!document.querySelector('[data-cards]')) return;
  const at = (t: string) => scrub(t, 'top 92%', 'top 48%');
  gsap.from('[data-wrapped] i', { scaleY: 0.15, stagger: 0.05, scrollTrigger: at('[data-wrapped]') });
  gsap.from('[data-blind] path', { scaleY: 0.2, transformOrigin: '50% 50%', stagger: 0.06, scrollTrigger: at('[data-blind]') });
  gsap.fromTo('[data-import] path', { strokeDasharray: 1, strokeDashoffset: 1 }, { strokeDashoffset: 0, stagger: 0.15, ease: 'none', scrollTrigger: at('[data-import]') });
  gsap.from('[data-account] [data-arrow]', { x: (_, el) => -28 * Number(el.dataset.arrow), opacity: 0.2, scrollTrigger: at('[data-account]') });
  gsap.from('[data-sources] b', { x: (i) => 60 + i * 50, stagger: 0.12, scrollTrigger: at('[data-sources]') });
}

/* Three playheads drift apart, then lock together as you scroll: what the sync engine does. */
function initTogether() {
  const board = document.querySelector<HTMLElement>('[data-board]');
  const gap = board?.querySelector<HTMLElement>('[data-gap]');
  if (!board || !gap) return;
  const counter = { ms: 412 };
  const tl = gsap.timeline({ defaults: { ease: 'power2.inOut' }, scrollTrigger: scrub('[data-board]', 'top 75%', 'top 18%') });
  board.querySelectorAll<HTMLElement>('[data-playhead]').forEach((head) => {
    tl.fromTo(head, { x: 0, xPercent: 62 + Number(head.dataset.offset) }, { x: 0, xPercent: 62 }, 0);
  });
  tl.fromTo(counter, { ms: 412 }, { ms: 8, onUpdate: () => void (gap.textContent = String(Math.round(counter.ms))) }, 0);
  gap.textContent = '412';
}

function initFooter() {
  gsap.from('[data-footer-rings]', { yPercent: 35, rotation: -8, ease: 'none', scrollTrigger: scrub('[data-footer]', 'top bottom', 'bottom bottom') });
}

/* Main buttons lean towards the pointer. */
function initMagnetic() {
  if (!matchMedia('(pointer: fine)').matches) return;
  document.querySelectorAll<HTMLElement>('[data-magnetic]').forEach((el) => {
    // CSS transitions would fight GSAP over transform.
    el.style.transitionProperty = 'background-color, color';
    const x = gsap.quickTo(el, 'x', { duration: 0.5, ease: 'power3.out' });
    const y = gsap.quickTo(el, 'y', { duration: 0.5, ease: 'power3.out' });
    el.addEventListener('pointermove', (e) => {
      const r = el.getBoundingClientRect();
      x((e.clientX - r.left - r.width / 2) * 0.2);
      y((e.clientY - r.top - r.height / 2) * 0.3);
    });
    el.addEventListener('pointerleave', () => {
      x(0);
      y(0);
    });
  });
}

/* Nav: slides away while scrolling down, marks the section in view. */
function initNav() {
  const nav = document.getElementById('nav');
  if (!nav) return;
  let last = window.scrollY;
  window.addEventListener(
    'scroll',
    () => {
      const y = window.scrollY;
      nav.style.transform = y > last && y > 240 ? 'translateY(-130%)' : '';
      last = y;
    },
    { passive: true }
  );
  // Keyboard users must always see where they are.
  nav.addEventListener('focusin', () => (nav.style.transform = ''));

  const links = document.querySelectorAll<HTMLAnchorElement>('[data-nav-link]');
  const io = new IntersectionObserver(
    (entries) =>
      entries.forEach((entry) => {
        if (entry.isIntersecting) links.forEach((a) => (a.dataset.active = String(a.hash === `#${entry.target.id}`)));
      }),
    { rootMargin: '-45% 0px -50% 0px' }
  );
  document.querySelectorAll('main section[id]').forEach((s) => io.observe(s));
}

/* Small screens: the section links open full screen. */
function initMenu() {
  const menu = document.querySelector<HTMLDialogElement>('[data-menu]');
  const open = document.querySelector<HTMLButtonElement>('[data-menu-open]');
  if (!menu || !open) return;
  open.hidden = false;
  open.addEventListener('click', () => {
    menu.showModal();
    lenis?.stop();
  });
  menu.addEventListener('close', () => lenis?.start());
  menu.querySelector('[data-menu-close]')?.addEventListener('click', () => menu.close());
  menu.querySelectorAll<HTMLAnchorElement>('a[href^="#"]').forEach((a) =>
    a.addEventListener('click', (e) => {
      e.preventDefault();
      menu.close();
      const target = document.querySelector<HTMLElement>(a.hash);
      if (!target) return;
      lenis?.start();
      if (lenis) lenis.scrollTo(target, { duration: 1.2 });
      else target.scrollIntoView();
    })
  );
  matchMedia('(min-width: 1024px)').addEventListener('change', (e) => e.matches && menu.close());
}

function bindToTop() {
  document.querySelectorAll<HTMLAnchorElement>('[data-to-top]').forEach((a) =>
    a.addEventListener('click', (e) => {
      e.preventDefault();
      if (lenis) lenis.scrollTo(0, { duration: 1.4 });
      else window.scrollTo({ top: 0 });
    })
  );
}
