# Unison website

Website of [Unison](https://github.com/LuckyTheCookie/unison), live at **https://unison.lthb.fr**.

- Static Astro 7 site with Tailwind CSS 4, GSAP and Lenis; French at `/`, English at `/en/`.
- `/auth/confirm/` is where Unison account confirmation emails land; it hands the session back to the Android app.
- `/.well-known/assetlinks.json` lets Android open those links straight in the app (App Links).

```sh
bun install
bun run dev
bun run check && bun run build
```

The phone and desktop screenshots live in `src/assets/screens/`; the social preview and icons are rebuilt with
`bun scripts/make-images.ts` (needs Google Chrome).

See [CLAUDE.md](CLAUDE.md) for conventions, the design system and how to deploy.

Album artwork in the screenshots belongs to its respective rights holders and is shown for illustration only.
