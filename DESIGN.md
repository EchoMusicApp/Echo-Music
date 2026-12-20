# Echo Music Design Guidelines

Echo Music follows a **custom, modern aesthetic** that blends some Material Design principles with unique, iOS-inspired patterns. 

This document is the definitive guide for designing and implementing UI in the Echo Music codebase. All new UI work and refactors must follow these custom principles rather than strictly adhering to Google's Material Design 3 spec.

---

## 1. Color System & Theming

We use a dynamic color system, but apply it in a custom way to achieve a unique look.

### Dynamic Color & Seed
*   **Dynamic First:** Colors must come from `MaterialTheme.colorScheme`. For devices running Android 12+, dynamic system colors are extracted. On older devices, the default theme seed `0xFFED5564` is used to generate the palette using `materialKolor`.
*   **Translucency:** A core part of the Echo Music look is translucent surfaces. For example, cards often use `surfaceVariant.copy(alpha = 0.3f)` rather than solid M3 container colors.

### Semantic Color Roles
Use the correct semantic color roles as defined by our theme:
*   **Primary (`primary` / `onPrimary`):** Used for the most prominent components across the app, active states, and filled buttons.
*   **Surface (`surface` / `onSurface`):** Backgrounds for the app and solid menus.
*   **Translucent Surfaces:** Custom translucent backgrounds (like `surfaceVariant.copy(alpha = 0.3f)`) are heavily used for cards, segmented buttons, and grouped lists to create a softer, layered aesthetic.

---

## 2. Liquid Glass System (Glassmorphism)

A signature part of Echo Music's design is the **Liquid Glass** effect, which provides high-quality blur, refraction, and translucency to navigation bars, headers, and media players.

### Core Implementation
The Liquid Glass effect is driven by a custom `Modifier.liquidGlass()` extension found in `GlassEffect.kt`. It utilizes a heavily customized RenderEffect pipeline (available on Android 12 / API 31+) over a recorded `Backdrop`.

```kotlin
// Basic Usage
Modifier.liquidGlass(
    config = LocalGlassEffectConfig.current,
    shape = RoundedCornerShape(24.dp),
    applyEdgeEffects = true // Set to false for full-screen surfaces
)
```

### Technical Details & Parameters

1. **Backdrop Resolution Scaling:** To maintain high performance, the glass surface records and processes its backdrop at a lower resolution (down to `33%`), relying on the blur to hide the upscaling. The `glassResolutionScale` function dynamically adjusts this based on the requested blur radius.
2. **API Requirements:** Glass requires Android 12 (`Build.VERSION_CODES.S`). Devices on older versions gracefully fall back to solid/standard transparency by checking `isGlassSupported()`.
3. **Lens Refraction (Edge Effects):** Small pills (like floating bottom bars) read as physical glass by applying edge effects. These include lens refraction (`lensHeight`, `lensAmount`), a specular highlight rim (`Highlight.Default`), and a drop shadow (`Shadow.Default`). **Note:** These are enabled via `applyEdgeEffects = true` and rely on `CornerBasedShape`s. (Using a non-corner-based shape throws `UnsupportedOperationException`).
4. **Full-Screen Blur Tuning:** For large surfaces like the full-screen player background, edge effects should be disabled (`applyEdgeEffects = false`) to avoid a stray band of light. Instead, they use a `PLAYER_BLUR_MULTIPLIER` (4x the standard pill blur) to match the deep-blurred material seen in Apple Music.

### Color and Vibrancy
*   **Vibrancy:** Configurable saturation multiplier (default `1.5x` saturation) applies directly via `colorControls` RenderEffect.
*   **Surface Tint:** Apple's glass is typically a light material on light content and dark on dark. If `surfaceTintColor` is unspecified, it defaults to `0xFFFAFAFA` for light mode and `0xFF121212` for dark mode, layered with a typical `surfaceOpacity` of `0.4f`.
*   **Flat Integration:** Action buttons (like FABs or overflow menus) placed on top of Liquid Glass surfaces must use flat elevations (`elevation = 0.dp`). M3 drop shadows interact poorly with translucent layers and will render as ugly dark blobs beneath the component.

---

## 3. Components in Detail

Do NOT strictly force Material 3 components if they break the app's custom aesthetic. Match the existing components found in the app.

### Buttons & Controls
*   **Segmented Controls:** We frequently use custom segmented buttons (e.g., Row with rounded buttons) rather than M3 standard tabs or segmented buttons.
*   **Rounded Shapes:** Elements heavily lean towards large corner radii (`RoundedCornerShape(24.dp)` or `CircleShape`), providing a friendlier, softer UI.
*   **Settings Groups:** We use a grouped-list style (similar to iOS Settings) by encapsulating lists within a `surfaceContainerHighest` card with `24.dp` corners, rather than separate pill cards.

### Cards & Surfaces
*   **Custom Cards:** Unlike standard M3 cards (which use solid `surfaceContainer` colors), Echo Music cards typically use:
    *   *Container:* `surfaceVariant.copy(alpha = 0.3f)`
    *   *Shape:* `RoundedCornerShape(24.dp)` or `28.dp`
    *   *Elevation:* 0.dp (flat, translucent look).
*   Grouped items within cards are a common pattern.

### Navigation & Headers
*   **Top App Bars:** We often use custom implementations or standard `TopAppBar` rather than `LargeTopAppBar`. Headers are sometimes manually placed over scrolling content with custom fade-in animations rather than using standard M3 `Scaffold` scroll behaviors.
*   **Bottom Navigation Bar:** Custom floating tab bars (`ui/component/floatingtabbar/`) are preferred over the standard M3 `NavigationBar`.

### Song Share Card
*   **One look, two formats:** "Share as card" makes a 9:16 card from the cover art and its colors: gradient background, a soft moving glow, the cover in the middle, title and artist, and equalizer bars. A live preview shows exactly what will be shared; pick a still image (PNG) or an animated loop (GIF). In the GIF the cover stays still and only the glow and bars move, which keeps it sharp and small.

### Settings Landing Page
*   **Account first:** the Account row leads the Settings page and shows who is signed in (name, then email underneath). Signed out, or when the name is not known, it falls back to the plain "Account" title and description.
*   **No duplicates on the main list:** entries with a home elsewhere (Echo Wrapped, Listen Together) only show up when the user searches Settings.

### Settings Live Previews
*   **Show, don't describe:** Settings that change how the player or the Liquid Glass surfaces look get a small live preview card at the top of their page (`PlayerLivePreviewCard`, `GlassLivePreviewCard`) that redraws as values change, including slider drafts while dragging.
*   **Tap to setting:** Each preview part is tappable; it gets a primary ring and the matching row is highlighted and scrolled into view below the preview. Parts carry an accessible name and a "Go to …" click label.
*   **Pinning:** The preview stays pinned on top of the list on normal phones and scrolls with the list on short windows (landscape, split screen).

---

## 4. Typography & Iconography

*   **Typography:** Always use `MaterialTheme.typography` but respect the app's established font weights and sizes. Echo Music leans towards bold, expressive headers and softer, highly legible body text.
*   **Iconography:** We use a mix of Material Symbols/Icons Extended (`androidx.compose.material.material-icons-extended`) and custom SVG drawables. Check `scripts/compose_svg_drawable.py` and existing drawables before importing new vector assets to avoid duplication.
*   **Action icons:** Song action icons in the bottom-sheet action grids use 28dp (`Modifier.size(28.dp)`) so Share, Start radio and Add line up.

---

## 5. Extending the Design System

Before adding a brand new UI component, always check `ui/component/` to see if an existing one already implements our conventions.

**Key Rule:** When working on UI, **look at the existing screens** (like the original Listen Together or Settings screens) and copy their specific visual style, spacing, and modifier chains. Do NOT refactor existing screens to match standard Material 3 unless explicitly requested. Our custom aesthetic takes precedence over M3 guidelines.


## Music Flow

Vertical swipe discovery, laid out like a Resso-style "For You" page (interaction pattern only — no copied assets).

*   **Full-bleed artwork:** Black base, the artwork blurred (`blur(80.dp)` on API 31+) as a tinted backdrop, and the sharp artwork as a centred square with 24dp side padding and 24dp rounded corners. A page-wide scrim darkens the top (0.45) and bottom (0.8 → 0.95) for text contrast. Muted Canvas replaces the square on the active playing page only.
*   **Lyrics first:** Under the transparent top bar, the current synced line in `headlineMedium` ExtraBold white, the next line in `titleLarge` at 45% white. The pair advances at the next lyric timestamp with a 280ms upward slide/fade (24dp incoming travel, 12dp outgoing travel, 180ms outgoing fade) and smooth height changes; backward seeks reverse the slide. Reduced motion disables transitions. Position is sampled every 50ms, including paused seeks, with the saved per-song timing offset applied. Intros and timestamped instrumental gaps keep the upcoming line dimmed until its timestamp. Hidden when no synced lyrics exist.
*   **Metadata:** Bottom-left title (`headlineSmall`, bold), artist (`titleMedium`, 75% white) followed by an outlined "View artist" pill (1dp 40% white border, 24dp radius).
*   **Action row:** Icon-only 48dp touch targets with spoken labels — like, lyrics, share on the left; download, add to playlist, more on the right. No counts (we have no real numbers to show). Disabled actions drop to 35% alpha.
*   **Playback:** A 56dp play glyph at 65% white appears centered inside the album artwork only while playback is paused, with a transparent 72dp touch target and no filled button background. The glyph hides while playing; tapping the target toggles the shared player. The 2dp progress line with an 8dp white thumb stays at the bottom, with 16dp bottom spacing. Tapping anywhere on the page also toggles playback; double-tap likes; long-press opens `YouTubeSongMenu`.
*   **Chrome:** Top bar is just back, "Music Flow" and an overflow (Previous/Next for people who cannot swipe, Open player, Restore previous queue, feedback, Settings). Previous/Next are also TalkBack custom actions on the pager. A translucent status pill (`White 14%`, 24dp radius) reports loading, casting/Listen Together blocks and "playing elsewhere".
*   **Home entry:** `MusicFlowEntryCard` follows the card rule above — `surfaceVariant.copy(alpha = 0.3f)`, 24dp corners, flat — with an inverted (onSurface) circular icon.

## Ambient Mode Canvas

Ambient Mode may layer muted Canvas video artwork inside the existing album-art square. Keep the original square size, rounded clipping, and interaction surface unchanged; Canvas is a non-interactive visual layer above the normal album art and follows playback state. The existing glow background remains separate underneath the screen.

## Echo Wrapped Story

Full-screen tap/swipe vertical story (`WrappedScreen`) with indigo-cyan brand anchor and adaptive per-slide `AuroraBackground` gradients tinted by `Palette` artwork extraction. Top 18-segment progress bar supports left/right tap navigation, hold-to-pause, horizontal swipe, swipe-down to dismiss, reduced motion (`ANIMATOR_DURATION_SCALE == 0f`), interactive cards (`AlbumCrate3D`, `BookCover3D`, `ArtistTradingCardView`, Genre tap-to-sample, Listening Age guess-before-reveal, and in-story `ListeningReceiptSheet`), plus 9:16 individual slide and summary poster export.


### Automatic download limit

The Player Settings group places **Automatic download limit** directly beneath **Auto download on like** as a plain grouped-list row. Tapping it opens the existing `EnumDialog` pattern with 10, 25, 50, 100, and Unlimited choices. Keep the row typography and spacing consistent with neighbouring settings items; do not introduce a slider or a new card.

---

## Nothing OS Theme (Nothing Design Language)

When enabled via **Settings → Appearance → Theme** (`Nothing` OLED Dark or `Nothing Light`), Echo Music switches to a stark monochrome hardware-inspired theme layer driven by `MaterialTheme.isNothingTheme` and `MaterialTheme.nothing` (`NothingTokens.kt`):

* **Color Hierarchy:**
  * Dark mode primary: `#000000` canvas, `#111111` surface-1 bento cards, `#1C1C1E` surface-2 elevated pills/controls, `#2A2A2D` `1.dp` hairline borders, `#FFFFFF` primary ink, `#8E8E93` secondary metadata, `#48484A` muted/disabled.
  * Light mode option: `#F4F4F4` matte off-white canvas, `#FFFFFF` surface-1, `#E8E8EA` surface-2, `#D4D4D8` `1.dp` hairline borders, `#000000` primary ink.
  * Signature accent (`NothingRed` `#D71921`): used strictly for active navigation dot indicators, play/pause ring highlights, seekbar progress tips, switches, live dot badges, active queue indicators, and liked-heart accents. Album art remains the sole rich color element; Liquid Glass, full-screen rainbow blur, and dynamic album color extraction are disabled.
* **Typography (`NothingFonts` / `NothingTextStyles`):** `DotGothic16` uppercase (`0.06em`–`0.1em` tracking) for display titles and section headers, `Inter` for track titles and body text, and `JetBrains Mono` with `tnum` tabular figures for durations, codec badges, and zero-padded track indices (`01`, `02`, `03`).
* **Geometry & Components (`NothingComponents.kt`):** Full pills (`CircleShape`), circular transport buttons, `20–24.dp` flat bordered cards with `0.dp` shadow/elevation, `NothingDottedDivider` (`· · · · ·`), `NothingDottedSeekbar` (solid elapsed line, Nothing Red thumb, dotted remaining track for seekbar and volume controls), `NothingDotEqualizer`, `NothingArtworkFrame` (crop marks + `1.dp` border), `NothingSwitch` / `EchoSwitch`, floating pill nav bars, and `NothingCircularProgressArtwork` circular mini-player progress ring with red progress dot.

---

## Blocky Theme (pixel-art blocks)

When enabled via **Settings → Appearance → Theme** (`Blocky` or `Blocky Light`), Echo Music switches to a pixel-art theme driven by `MaterialTheme.isBlockyTheme` and `MaterialTheme.blocky` (`BlockyTokens.kt`):

* **Color:**
  * Blocky (night): `#17171A` canvas, `#2E2E33` stone panels with `#4B4B53` / `#1C1C20` bevels and a `#060607` outline, `#F4F4F4` text with a hard drop shadow.
  * Blocky Light (day): `#E4E4E4` canvas, `#C6C6C6` panels with white / `#5E5E5E` bevels and a `#1A1A1A` outline, `#262626` text.
  * Accents: grass green primary, dirt brown secondary, diamond cyan tertiary, gold equalizer peaks and an XP-green progress fill. Dynamic color, pure black, Liquid Glass and album-art recoloring are off.
* **Typography:** Pixelify Sans for every style (bundled, SIL OFL 1.1). Headings, titles and labels get a one-pixel hard shadow in the night variant.
* **Geometry:** square blocks. A panel has a one-pixel outline with open corners, a light top-left bevel and a dark bottom-right bevel. The selected item gets a thick light frame, like a hotbar selector. Theme shapes are `CutCornerShape` 2–4.dp.
* **Motion:** stepped, on a 50 ms game tick, with no springs or glides. The nav selector jumps in two ticks, switches move in three, the seek bar fills in whole pixels and equalizer columns jump every three ticks.
* **Signature animations:** liking a song pops the pixel heart in stepped frames and breaks off red block shards; unliking blinks it white and shakes it before it empties; picking a Blocky theme card breaks off grass and dirt shards; settings rows press in (the bevel flips and the content shifts by 1.dp); the theme cards loop a day or night pixel scene with a bobbing music note; the Now Playing cover hangs in a wooden painting frame with a purple shimmer sweeping across it, colored pixel notes float up from it while playing, play/pause bursts out note-colored shards, and a new song's cover breaks in block by block; the mini player cover shimmers too; when a song ends the XP bar "levels up" with a burst of XP orbs.
* **Home screen widget (Echo Blocky, resizable):** a live pixel sky fills the widget: day with drifting clouds and a sun, night with twinkling stars and a moon, following the clock, over a grass strip. The cover hangs in a wooden painting frame with a purple shimmer sweeping across it, and colored music notes float up from it while playing. Progress is a row of hearts filling in half-heart steps, and the buttons are wooden note-block keys that light up gold when pressed. Sizes: narrow strip (art, title, play), one-row strip, square, 4×2 and large, which the launcher switches between as the widget is resized.
* **Originality:** all pixel art is drawn in code. Do not use textures, sounds, logos or names from an existing game.
