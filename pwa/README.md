# PinSave – Installable Progressive Web App (PWA)

This `pwa/` folder contains a standalone, zero-dependency Progressive Web App version of **PinSave** created alongside the existing native Android project (`app/`), without modifying or deleting any Android code or database files.

## Files Included

- `index.html` — Responsive app shell (Home, History, Settings, offline & install banners)
- `styles.css` — Exact PinSave White & Deep Navy (`#10243F`) Light/Dark theme + local fonts
- `app.js` — URL validation, Web Share Target handler, public oEmbed/media lookup, IndexedDB history, duplicate prevention, Service Worker updates, and Chrome install prompt
- `manifest.webmanifest` — Standalone PWA manifest with `192x192`, `512x512`, maskable icons, and Android `share_target`
- `sw.js` — Service Worker caching static assets for offline launch
- `offline.html` — Branded offline fallback page
- `icons/icon-192.png` — Exact 192×192 PNG copied from the real PinSave Android launcher icon
- `icons/icon-512.png` — Exact 512×512 PNG copied from the real PinSave foreground logo
- `icons/icon-maskable-512.png` — Maskable 512×512 PNG with safe-zone padding on `#10243F`
- `fonts/plus_jakarta_sans.ttf` & `fonts/jetbrains_mono.ttf` — Local offline-ready fonts

## Offline vs Online Behavior

- **Works Offline**: App shell, icons, fonts, navigation, History viewing/filtering/deletion, Theme toggle, Settings, and Share Target capture.
- **Requires Internet**: Fetching new Pinterest previews/oEmbed metadata and downloading remote media files.

## Free Hosting Options (HTTPS Required for PWA Install)

1. **GitHub Pages (Free)**: Upload the contents of `pwa/` to a GitHub repository root (or `docs/`), then enable **Settings → Pages → Deploy from branch (`main`)**.
2. **Cloudflare Pages (Free)**: Connect your GitHub repo and set **Build output directory** to `pwa` (no build command needed).
3. **Netlify (Free)**: Drag and drop the `pwa/` folder at Netlify Drop or connect your GitHub repo with publish directory `pwa`.

## Installing on Android Chrome

1. Open your hosted HTTPS URL in **Google Chrome** on Android.
2. Tap the **Install** button in PinSave's banner (or open Chrome's **⋮** menu → **Install app** / **Add to Home screen**).
3. Launch **PinSave** from your Home screen — it opens in full **Standalone Mode** without browser chrome.
