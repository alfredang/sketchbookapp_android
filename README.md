# Sketchbook Studio (Android)

<p><a href="https://play.google.com/store/apps/details?id=com.tertiaryinfotech.sketchbookstudioapp"><img alt="Get it on Google Play" src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" height="80"></a></p>

![Platform](https://img.shields.io/badge/platform-Android%208%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![License](https://img.shields.io/badge/license-Proprietary-lightgrey)
[![Get it on Google Play](https://img.shields.io/badge/Get%20it%20on-Google%20Play-414141?logo=googleplay&logoColor=white)](https://play.google.com/store/apps/details?id=com.tertiaryinfotech.sketchbookstudioapp)

**[Get it on Google Play →](https://play.google.com/store/apps/details?id=com.tertiaryinfotech.sketchbookstudioapp)**

A natural drawing studio for Android tablets and phones — the native Android
counterpart of the **Sketchbook Studio** iPad app. Sketch with pressure-sensitive
brushes and a stylus, work in layers, use symmetry and page templates, fill with
color, and apply adjustments and filter effects. Sketchbooks are multi-page and
autosave locally as JSON documents.

| Gallery | New Sketch | Editor |
|---|---|---|
| ![Gallery](screenshots/gallery.png) | ![New sketch](screenshots/new-sketch.png) | ![Editor](screenshots/editor.png) |

## Features

- **155-brush library** in 20 categories (Sparkles, Sketching, Inking, Drawing, Painting,
  Calligraphy, Airbrushing, Charcoals, Luminance, Water, Retro and more), each with a live
  stroke preview — including particle brushes (stars, hearts, glitter, confetti) and glow,
  neon, rainbow, bristle and dashed effects.
- **Brush dynamics** — every brush has its own size range and response to stylus
  **pressure** and **drawing speed**, plus jitter and tapered ends, so Studio Pen, Gel Pen,
  Brush Pen, Technical Pen, Monoline and Fountain Pen each draw a distinct line.
- **Pencil grades** — graphite 2H · H · HB · 2B · 4B · 6B, from a fine grey line to a broad
  black one, each with a real line preview.
- **Layers** — add, duplicate, reorder, rename, lock, hide, per-layer opacity, 17 blend
  modes, clipping masks, merge down, live thumbnails.
- **Multi-page sketchbooks** — pages sidebar with thumbnails, add/delete/clear pages,
  page navigation control.
- **Vector shapes** — rectangle, circle, triangle, diamond, star, pentagon, hexagon,
  arrow, heart, line; move / resize / rotate / flip before committing; optional color fill.
- **Flood fill** — scanline fill of enclosed areas (artwork-only boundary detection, so
  template lines never fence a fill).
- **Symmetry drawing** — vertical, horizontal, and quad mirror with dashed guides.
- **Adjustments & filters** — hue/saturation/brightness, colour balance, gaussian blur,
  noise, sharpen, mosaic; one-shot Mono / Sepia / Vibrant / Invert / Soft Blur effects.
- **8 page templates** — Blank, Ring File, Ruled, Grid, Dot Grid, Isometric, Storyboard,
  Music Staff, on white / cream / gray / black paper.
- **Canvas presets** — Square, Standard 3:4, Wide 9:16, A4, US Letter, portrait or landscape.
- **Gestures** — pinch to zoom (1–5×), two-finger pan, **two-finger tap = undo,
  three-finger tap = redo**; stylus always draws, finger drawing toggleable.
- **Undo/redo** — 30-step whole-document history covering strokes, fills, layer and
  page edits.
- Autosave (3 s debounce) + save on exit, with gallery thumbnails, favorites,
  duplicate and delete.

## Tech Stack

- **Kotlin 2.0** + **Jetpack Compose** (Material 3), single-activity architecture
- Custom drawing engine on `android.graphics` — vector stroke model rendered by
  `BrushRenderer` with per-brush dynamics (`BrushDynamics` + `DynamicsEngine`: size range,
  pressure/speed → size, jitter, taper), stroke effects and particle stamps, per-layer
  bitmap compositing, incremental stroke rendering
- **kotlinx.serialization** JSON documents (`.sketch` files in app-private storage)
- Min SDK 26 (Android 8.0) · Target SDK 35 · AGP 8.7 · Gradle 8.9

## Project Structure

```
app/src/main/java/com/sketchbook/app/
├── MainActivity.kt          # Root: Sketches / Feedback / About tabs
├── model/                   # Models (SketchDocument, Page, Layer, Stroke, presets),
│                            # BrushType library, BrushDynamics
├── data/                    # DocumentStore (JSON persistence), AppSettings
├── drawing/                 # BrushRenderer, DynamicsEngine, StrokeEffects, StampEngine,
│                            # LayerCompositor, TemplateRenderer, FloodFill,
│                            # ShapeFactory, Adjustments, BlendModes
└── ui/
    ├── gallery/             # Gallery grid + New Sketch sheet
    ├── editor/              # EditorScreen, EditorViewModel, panels & pickers
    ├── settings/            # Settings sheet
    ├── about/               # About + WhatsApp feedback
    └── theme/               # Material 3 theme (brand indigo/teal/amber)
```

## Build & Run

```bash
# Debug build
./gradlew :app:assembleDebug

# Signed release bundle (requires keystore.properties + upload-keystore.jks, not in git)
./gradlew :app:bundleRelease
```

Open in Android Studio (Ladybug+) or install the debug APK:

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```

Signing files (`keystore.properties`, `upload-keystore.jks`) and `local.properties`
are intentionally gitignored — supply your own for release builds.

## Related

- Android version: **Sketchbook Studio** on [Google Play](https://play.google.com/store/apps/details?id=com.tertiaryinfotech.sketchbookstudioapp) (`com.tertiaryinfotech.sketchbookstudioapp`).
- iOS/iPadOS version: **Sketchbook Studio** on the App Store
  (`com.tertiaryinfotech.sketchbookapp`).

## Developer

**Tertiary Infotech Academy Pte. Ltd.** — [tertiaryinfotech.com](https://www.tertiaryinfotech.com)

Feedback via WhatsApp: [+65 8866 6375](https://wa.me/6588666375)
