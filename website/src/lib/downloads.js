// The homepage's DOWNLOAD cards: every platform PokeDaisy ships on, each with its files and its install guide.
// A file is looked up by name in the newest release that has it (getReleases: published, not pre-releases), so a
// platform's files show up by themselves once a release carries them (docs/RELEASING.md's list); until then the row
// reads SOON.
import { msg } from '../i18n/index.js';

/**
 * [match]: the release file's name, exact or a test. [icon]: a pixel.js sprite. [label]: who the file is for.
 * [guide]: the manual page on installing it (/docs/<page>/); [localGuide]: that page comes in every site language.
 */
export const PLATFORMS = [
  {
    id: 'android', name: 'ANDROID', icon: 'android', guide: '/docs/install/',
    text: msg('Android 8.0 or newer: dual-screen handhelds, one-screen handhelds and phones.'),
    files: [
      { match: (n) => n.endsWith('.apk'), icon: 'android', label: msg('The app (APK)') },
    ],
  },
  {
    id: 'linux', name: 'LINUX', icon: 'tux', guide: '/docs/linux-install/', localGuide: true,
    text: msg('Steam Deck, Linux PCs and Linux handhelds, or the cores alone for RetroArch.'),
    files: [
      { match: 'pokedaisy-linux-x86_64.zip', icon: 'desktop', label: msg('Steam Deck and Linux PCs') },
      { match: 'pokedaisy-linux-aarch64.zip', icon: 'handheld', label: msg('TrimUI handhelds (CrossMix, NextUI)') },
      { match: 'pokedaisy-portmaster-aarch64.zip', icon: 'handheld', label: msg('PortMaster handhelds (ROCKNIX, Knulli, muOS)') },
      { match: 'PokeDaisy-NXRedux.zip', icon: 'handheld', label: msg('TrimUI Brick on NXRedux') },
      { match: 'pokedaisy-libretro-x86_64.zip', icon: 'chip', label: msg('Cores for RetroArch, on a PC') },
      { match: 'pokedaisy-libretro-aarch64.zip', icon: 'chip', label: msg('Cores for RetroArch, on an ARM handheld') },
    ],
  },
  {
    id: '3ds', name: 'NINTENDO 3DS', icon: 'n3ds', guide: '/docs/3ds/', localGuide: true, preview: true,
    text: msg('A 3DS with custom firmware and the Homebrew Launcher. An early preview.'),
    files: [
      { match: 'pokedaisy.3dsx', icon: 'n3ds', label: msg('The app (.3dsx)') },
      { match: 'pokedaisy.cia', icon: 'n3ds', label: msg('The app for the HOME Menu (.cia)') },
    ],
  },
  {
    id: 'windows', name: 'WINDOWS', icon: 'windows', guide: '/docs/windows-install/',
    text: msg('Windows 10 or 11, on a 64-bit PC.'),
    files: [
      { match: (n) => /^PokeDaisy-.+-windows-x86_64\.zip$/.test(n), icon: 'desktop', label: msg('Windows PCs') },
    ],
  },
  {
    // Our own desktop drawing: no Apple logo or Mac artwork.
    id: 'macos', name: 'MAC', icon: 'desktop', guide: '/docs/macos-install/',
    text: msg('macOS 12 or newer, on Apple silicon and Intel Macs.'),
    files: [
      { match: (n) => /^PokeDaisy-.+-macos\.zip$/.test(n), icon: 'desktop', label: msg('Macs (one app for Apple silicon and Intel)') },
    ],
  },
  {
    id: 'ios', name: 'iOS', icon: 'iphone', guide: '/docs/ios-install/',
    text: msg('iPhone and iPad on iOS 16 or newer, installed with AltStore or SideStore.'),
    files: [
      { match: 'PokeDaisy.ipa', icon: 'iphone', label: msg('The app (IPA)') },
    ],
  },
  {
    // docs/plans/switch-port.md's legal rules: plain words for what it runs on, a drawing of our own (no console art),
    // and nothing on how to set up a console for homebrew.
    id: 'switch', name: 'NINTENDO SWITCH', icon: 'handheld', guide: '/docs/switch/', preview: true,
    text: msg('A Nintendo Switch that already runs homebrew, opened from the Homebrew Menu. An early preview.'),
    files: [
      { match: 'pokedaisy.nro', icon: 'handheld', label: msg('The app (.nro)') },
    ],
  },
  {
    // The Switch card's rules: plain words, our own drawing, nothing on how to set up a console for homebrew.
    id: 'vita', name: 'PS VITA', icon: 'handheld', guide: '/docs/vita/', preview: true,
    text: msg('A PS Vita that already runs homebrew. An early preview.'),
    files: [
      { match: 'pokedaisy.vpk', icon: 'handheld', label: msg('The app (.vpk)') },
    ],
  },
];

const matches = (file, name) => (typeof file.match === 'string' ? file.match === name : file.match(name));

/** [PLATFORMS] with each file's download from [releases] (newest first): { url, name, size, version } or null. */
export function downloadsFrom(releases) {
  return PLATFORMS.map((p) => ({
    ...p,
    files: p.files.map((f) => {
      for (const r of releases) {
        const a = (r.assets ?? []).find((x) => matches(f, x.name));
        if (a) return { ...f, url: a.url, file: a.name, size: a.size, version: r.version };
      }
      return { ...f, url: null, file: typeof f.match === 'string' ? f.match : null };
    }),
  }));
}

/** A file's size the way people read it: "21 MB", "640 KB". */
export function formatSize(bytes) {
  if (!bytes) return '';
  return bytes >= 1024 * 1024 ? `${Math.round(bytes / 1024 / 1024)} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`;
}
