import { links } from './site';

export interface Release {
  /** Empty when GitHub could not be reached at build time. */
  version: string;
  /** Full Android version. */
  apk: string;
  /** Android version without proprietary libraries. */
  foss: string;
  appimage: string;
  deb: string;
  rpm: string;
  windows: string;
}

const files: Record<Exclude<keyof Release, 'version'>, RegExp> = {
  apk: /^(?!.*\.fdroid\.apk$).*\.apk$/,
  foss: /\.fdroid\.apk$/,
  appimage: /\.AppImage$/,
  deb: /\.deb$/,
  rpm: /\.rpm$/,
  windows: /\.exe$/,
};

let cached: Promise<Release> | undefined;

/**
 * Latest release, read once at build time from the GitHub API. File names carry the version, so
 * /releases/latest/download/<name> cannot be hard-coded; a missing file falls back to the release page.
 */
export function latestRelease(): Promise<Release> {
  cached ??= (async () => {
    let tag = '';
    let assets: { name: string; browser_download_url: string }[] = [];
    try {
      const res = await fetch('https://api.github.com/repos/LuckyTheCookie/unison/releases/latest', {
        headers: { Accept: 'application/vnd.github+json', 'User-Agent': 'unison-site-build' },
        signal: AbortSignal.timeout(8000),
      });
      if (res.ok) ({ tag_name: tag, assets } = (await res.json()) as { tag_name: string; assets: typeof assets });
      else console.warn(`[release] GitHub answered ${res.status}: links go to the release page`);
    } catch {
      console.warn('[release] GitHub unreachable: links go to the release page');
    }
    const url = (key: keyof typeof files) => assets.find((a) => files[key].test(a.name))?.browser_download_url ?? links.latest;
    return {
      version: tag.replace(/^v/, ''),
      apk: url('apk'),
      foss: url('foss'),
      appimage: url('appimage'),
      deb: url('deb'),
      rpm: url('rpm'),
      windows: url('windows'),
    };
  })();
  return cached;
}
