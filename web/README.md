# Echo Music Web

Community web contribution for [issue #1245](https://github.com/EchoMusicApp/Echo-Music/issues/1245). The browser UI and local player are implemented; maintainer approval and a browser-compatible, authorized remote playback provider are still required for parity with the native app.

## Local development

Node 22.12+ or 24, npm:
```sh
npm ci
npm test
npm run build
npm run dev
```
No API key is needed for local audio. Default view shows the user's actual local library, not fabricated music. Open `/?preview=1` to test the design with explicitly labeled fictional tracks. Audio is never supplied for those fixtures. This is intentionally separate from normal use.

## Optional backend metadata integration

`src/provider.ts` defines the proposed browser-facing `CatalogProvider` contract. To integrate a maintainer-approved HTTPS metadata provider, set the public build-time environment variable `VITE_CATALOG_BASE_URL` to its base URL and rebuild. See `.env.example`. Never put secrets in a VITE-prefixed variable. The provider must support CORS for the deployment origin and return JSON from `GET /home` and `GET /search?q=...` with this shape:

```json
{"tracks":[{"id":"track-id","title":"Track title","artist":"Artist","album":"Album","artworkUrl":"https://example.org/authorized-artwork.png","mood":"Relax"}]}
```

This is the **proposed interface**, not a claim that Echo exposes those endpoints today. A maintainer-approved playback adapter with authorized content access is still needed to play remote items; the current app only plays user-selected local files. It does not stream, extract, download, or proxy outside audio. No YouTube Data API v3 integration remains.

## Features

- Responsive Echo design inspired by the official Android app: mood chips, large artwork carousel, search, library, floating mini-player, full player and dark theme.
- Shared UI components in `src/components.tsx`; provider boundary, library helpers and tests remain separate.
- Local audio playback, seek, queue, history, favourites, playlists, and appearance; local file handles are session-only, so reselect the same files after reload to restore playback.
- Empty/unavailable states accurately describe the absence of a provider; lyrics are never fabricated.

## Deployment

Use `web/` as the Vercel root, Vite preset, build `npm run build`, output `dist`. Optional metadata environment variable only. Android project is untouched.

## Attribution and licensing

GPL-3.0; see LICENSE. The Echo application mark at `public/brand/echo.png` is reused unchanged from the upstream repository's `assets/Echo-new.png`, solely within this contribution. Native app screenshots and DESIGN.md are the design references. Review-only artwork is original CSS and fictional. No audio, third-party lyrics, credentials or client data are bundled. The silent review fixture uses independently written example text. The web contribution is not endorsed or released by Echo maintainers yet.

## Liquid glass rendering

Open `/liquid-glass.html` for a self-contained WebGL material study: the shader draws an animated graphic backdrop, rounded slab, sharp edge-dependent refraction, subtle RGB dispersion, pointer-reactive specular reflections and a contact shadow. It is an optical approximation, not ray tracing.

In the app, `src/opticalGlass.ts` traces rays through an original rounded three-dimensional slab using signed-distance geometry, front/back surface normals, Snell refraction at three wavelength-dependent indices, and one internal reflection when total internal reflection occurs. Samples that would leave the available background are bounded; reflected environmental sampling is an approximation. The resulting RGB displacement fields are generated only on resizing, not on every frame. `PrismGlass.tsx` samples the actual live HTML backdrop through the SVG browser compositor because WebGL cannot read arbitrary DOM pixels directly. No blur is used on the supported optical path. The mini-player, navigation, moving tab selection and player tabs use these maps plus pointer-reactive Fresnel/specular highlights and a layered contact shadow. This is an optical ray-field model, not a licensed or copied rendering library, and it is not full scene ray tracing. The standalone demo uses a simpler optical model for comparison. Unsupported or low-power devices can use the single-map CPU fallback or disable the effect; reduced motion is respected.

## Icons

All interface icons use locally vendored, inline SVG paths from [Phosphor Icons](https://github.com/phosphor-icons/core) v2.1.1 (regular and fill weights). The reusable typed `Icon` component renders the paths in `src/iconPaths.ts` without an icon library, font, CDN, or network request. The original MIT notice is preserved in `PHOSPHOR-LICENSE.txt`. Play/pause, skip buttons and selected navigation/favourites use the appropriate filled variants.

### Optical controls (0.10)
Compact buttons, player transport, mood/filter chips, library actions, panel controls and seek/volume thumbs reuse the same RGB ray-map generator with one shared GPU context and a bounded 64-entry size cache. Artwork surfaces remain unfiltered; tab and appearance indicators slide between selections. Pointer highlights, native touch/keyboard range inputs, a stretching thumb, and spring-like transitions respect reduced motion. Glass can still be disabled in Settings. Browser tap highlighting is suppressed without removing keyboard focus indications. Large optical surfaces recreate GPU resources after WebGL context restoration; compact maps are cached, with fallback paths when WebGL is unavailable.

## Review and testing

The hosted design review at https://echo-web-pwa-preview.vercel.app/?preview=1 uses the same v0.11 interface with fictional artwork; the review branch keeps source and documentation only, not a generated source ZIP. This is a browser companion proposal, not an installable PWA or a native Android release. Android source/build configuration is untouched. Physical Android and cross-browser optical parity remain unverified.

### Fullscreen player and lyrics (0.11)
The player fills the viewport on desktop and mobile; the optional fullscreen control uses the browser's Fullscreen API where allowed. The lyrics panel reads locally supplied LRC timestamps or plain text files (select a local song, open Lyrics, then import). Timestamped lines highlight as local audio advances and can seek; plain text remains untimed. Files stay in memory and are never uploaded. The opt-in fictional design-review catalogue includes a silent, independently written lyric UI demonstration; it is not audio playback or real song lyrics.

### Review follow-up
Search-only catalogue metadata needed by saved collections survives subsequent searches and reloads, scoped to the configured catalogue. Local audio URLs remain session-only. Selecting a local track establishes its collection as the playback queue; automatic recovery skips failed files within that queue without retry loops and shows a notice. Keyboard focus stays inside open dialogs and returns to the opener, instrumental LRC cues clear highlighting, and detached optical canvases release WebGL resources.

Regression checks: `npm test` covers metadata merging, collection queues, bounded playback recovery and empty timed lyric cues. For browser QA, use a fictional HTTPS metadata fixture, import original/silent WAV files A/B/C and a deliberately invalid WAV, create a playlist with A/C, advance manually and by seeking near the end of A, then verify corrupt-file recovery and a useful notice. Tab/Shift+Tab in Settings must stay inside the dialog and Escape must restore focus. A local LRC containing a blank timestamp should clear the lyric highlight until the next cue.
