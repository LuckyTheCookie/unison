# Unison website

Marketing site for **Unison** (music player for Android, Linux, Windows and iPhone, with shared listening) and the
landing page for Supabase account emails. Served at **https://unison.lthb.fr**.

## Stack

- Astro 7 (static output), Tailwind CSS 4 (`@tailwindcss/vite`), GSAP 3 (ScrollTrigger), Lenis.
- Package manager: **bun**. Never mix in npm/pnpm lockfiles.
- i18n: English is the default at `/`, French lives at `/fr/`, reached only through the FR link: no language detection
  outside the auth pages. `.htaccess` redirects the former `/en/` addresses. Every user-facing string goes through
  `src/i18n/{fr,en}.ts`; never hard-code copy in components.

## Commands

```sh
bun install
bun run dev       # http://localhost:4321
bun run check     # astro check (types), must pass before any PR
bun run build     # static build in dist/
bun run preview
bun scripts/make-images.ts   # icons and social preview (needs Google Chrome)
```

## Layout

```
src/
  components/        Nav, Rings (logo), Phone (screenshot in a drawn phone), Privacy
  components/sections/  one file per page section; Stage.astro pins Hero.astro and the colour fields
  assets/screens/    real app screenshots: phone (1080x2400, English), desktop-*.jpg
  data/              site.ts (links), release.ts (every file of the latest release, fetched at build time)
  i18n/              fr.ts, en.ts, index.ts
  layouts/Base.astro head, SEO, JSON-LD, motion bootstrap
  pages/             index.astro, fr/index.astro, privacy.astro, confidentialite.astro,
                     auth/confirm.astro, auth/reset.astro, 404.astro
  data/privacy.ts    privacy policy text (GDPR), both languages; bump `updated` on any change
  scripts/motion.ts  all GSAP/Lenis code
  styles/global.css  design tokens
  styles/auth.css    colour of the auth pages, one per outcome
public/.well-known/assetlinks.json   Android App Links (package fr.lulu.unison)
.htaccess            deployed next to dist/ on o2switch
```

## Rules

- Code, comments, commit messages and this file are written in **English**. Site copy is French + English.
- Never push to `main`: create a branch and open a PR (`gh pr create`). `main` is the deployed state.
- Secrets: the Supabase **publishable** key may appear in client code (it is meant to be public). Never commit a
  `service_role`/secret key, an access token, a keystore or a password.
- Images: screenshots live in `src/assets/` and go through `astro:assets` (`<Image>`), never raw `<img>`
  pointing at a remote URL. The site makes no third-party request at runtime except the Supabase Auth call on
  `/auth/confirm`.
- Accessibility floor: keyboard focus visible, `prefers-reduced-motion` respected (the `js-motion` class on `<html>`
  is only set when motion is allowed, and hidden-before-reveal styles are scoped to it), text contrast AA, every
  decorative element `aria-hidden`.
- Keep comments short and only where the why is not obvious.

## Design system

Taken from the store posters: flat colour fields, the two interlocking rings of the icon drawn huge, real screenshots.

| Token | Value | Use |
| --- | --- | --- |
| `--color-night` | `#1A0B3D` | page background, text on light fields (`.ink`), dark buttons |
| `--color-deep` | `#12072B` | nav, lyrics, footer |
| `--color-rose` | `#FF6FB5` | left ring, player, desktop and Together fields |
| `--color-sky` | `#7FD8FF` | right ring, home field, downloads, confirmed account |
| `--color-violet` | `#B36BFF` | library field, new password |
| `--color-lavender` | `#E9DCFF` | feature cards |
| `--color-orange` | `#FFAD4F` | Material field, first cover |
| `--color-coral` | `#FF8C92` | Material field, second cover; car section |
| `--color-paper` | `#FFFFFF` | text on dark fields |

- Type: **Montserrat** for titles, buttons and labels, **Inter** for text, **Fredoka** for the wordmark only,
  **Bricolage Grotesque** (the typeface of the app's Material theme) for the title of the Material section only.
- Text on rose, sky, violet and lavender is always night, never white.
- The memorable thing is the stage. The hero deals five phones in front of the giant rings; on large screens the
  fan rises and opens into a row, the side phones leave, and the middle one glides to the spot shared by the three
  colour fields, which then open as circles from it while its screen changes. The phones of the fields must keep the
  same size and place as each other and the same width as the hero's. Leave rests in the timeline: nothing should
  open right after the first scroll.
- The resting pose of the fan is written twice: `.card` in `Hero.astro` (no JS) and `FAN` in `motion.ts`. The
  `DESKTOP` query in `motion.ts` and the media queries in `Stage.astro` and `Lyrics.astro` must also stay identical.
- The lyrics section is the app's player with its lyrics open: cover and controls on the left, left-aligned lyrics on
  the right, white karaoke with a glow. On large screens the scroll plays the song and the light changes with each
  line. Lines are buttons that jump to their moment, enabled by `initLyrics`; the glow colours must stay dark enough
  for white text. Each line tells
  something the lyrics really do, over two screens of scroll at most: no invented song, and never real lyrics. The cover
  (`assets/cover.jpg`) is made for the site.
- The desktop section shows the real app (`desktop-home.jpg`, `desktop-player.jpg`, 1440x900 at 2x scaled to 2400 px),
  captured from the `pc/` interface with demo data and playing the same song. The app is in French only.
- The Material section shows what the theme does: a picked cover floods the section and both phones with its color
  (three light fields, night text on all of them). The scroll plays the covers on large screens, a tap does elsewhere.
- Large shapes that scale or turn are swapped for bitmaps (`toBitmap` in `motion.ts`): Firefox redraws an SVG on the
  processor whenever its scale changes. Measure motion in Firefox as well as Chrome.
- The car section is a road at night. Its sun is car mode's play button and starts or stops the drive.
- The Material and car sections say "version 4": nothing there is available before that release. Their screenshots are
  1080x2400 captures of the app with a clean status bar.
- Listening together is one feature among others: it comes late on the page.
- Below 860 px, with reduced motion or without JavaScript, nothing is pinned and everything is visible.
- Motion: one page-load sequence (rings and phones); everything after that follows the scroll or the pointer.
  UI transitions stay under 300 ms with `--ease-out`; buttons scale to 0.97 on `:active`; hover effects are gated
  behind `(hover: hover) and (pointer: fine)`.
- F-Droid is not mentioned until the app is accepted there.

## Project skills (`.claude/skills/`)

Read the matching `SKILL.md` before working on that area:

| Skill | When |
| --- | --- |
| `frontend-design` | any new section, layout or visual change (two-pass: token plan, then build, then critique with screenshots) |
| `gsap-core`, `gsap-timeline`, `gsap-scrolltrigger` | anything in `src/scripts/motion.ts` (use `gsap.matchMedia()` for breakpoints and reduced motion, ScrollTrigger only on top-level tweens/timelines) |
| `emil-design-eng` | buttons, hovers, transitions, micro-interactions |
| `supabase` | anything touching `/auth/confirm` or the Supabase project (check the changelog and docs first; never rely on memory) |

## Auth email pages (`/auth/confirm`, `/auth/reset`)

- Supabase project ref `oyoweptpwkgniigkcdbh`, custom SMTP `unison@lthb.fr` (o2switch). Templates ("Confirm signup",
  "Reset password") are bilingual and use `{{ .ConfirmationURL }}`: Supabase verifies the token itself and redirects
  to `redirect_to` (or the Site URL) with the session in the URL **fragment**
  (`#access_token=…&refresh_token=…&expires_in=…&type=signup|recovery`) or an error (`#error=…&error_code=otp_expired&…`).
- Auth settings: Site URL `https://unison.lthb.fr`, redirect allow-list `https://unison.lthb.fr/auth/**`.
  The home page forwards any auth fragment to `/auth/confirm/` (or `/auth/reset/` for `type=recovery`), so links
  that fall back to the Site URL still land on the right page.
- `/auth/confirm/` never stores the tokens. On Android it offers "Open Unison", a package-targeted
  `intent://auth/callback?…` that hands the session to the app, which signs the user in. The same page is the
  App Link target (`assetlinks.json`), so the app may open directly.
- `/auth/reset/` sets a new password with `PUT /auth/v1/user` using the recovery session, kept in memory only.
- Never log or send the fragment anywhere; clear it from the address bar with `history.replaceState` once read.
- `/confidentialite/` and `/privacy/` are the privacy policy. The apps link to `/confidentialite/`: never move it. Keep them true to
  what the app and the database actually do.

## Deploy (o2switch, behind Cloudflare)

Always ask before deploying.

```sh
bun run build
ssh -i ~/.ssh/o2switch_ed25519 -o IdentitiesOnly=yes sc1gxow3724@109.234.160.155 \
  'tar czf ~/backup-unison.lthb.fr-$(date +%Y%m%d-%H%M).tgz -C ~ unison.lthb.fr'
rsync -az --delete --exclude cgi-bin --exclude '.well-known/acme-challenge' \
  -e 'ssh -i ~/.ssh/o2switch_ed25519 -o IdentitiesOnly=yes' dist/ .htaccess \
  sc1gxow3724@109.234.160.155:unison.lthb.fr/
```

- Document root: `~/unison.lthb.fr`. SSH only works from whitelisted IPs: on a timeout, ask the user to allow their
  current public IP in cPanel > "Autorisation SSH".
- DNS (Cloudflare zone `lthb.fr`): `unison` A record proxied, `www.unison` DNS-only (Universal SSL does not cover
  two-level subdomains); `.htaccess` redirects www to the apex.
- After deploying, check `https://unison.lthb.fr/.well-known/assetlinks.json` is served as `application/json`.
