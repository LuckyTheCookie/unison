import { choice } from "$lib/i18n/choice.svelte";

// Tauri doesn't have a Node.js server to do proper SSR
// so we use adapter-static with a fallback to index.html to put the site in SPA mode
// See: https://svelte.dev/docs/kit/single-page-apps
// See: https://v2.tauri.app/start/frontend/sveltekit/ for more info
export const ssr = false;

/** La partie Rust connaît la langue avant que l'accueil demande ses rangées à YouTube Music. */
export const load = () => choice.tell();
