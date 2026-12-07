# Skylight

A touch-first, Photoshop-style photo and video editor for Android phones.

## Stage 1 — Photo canvas (current)

- Open a photo from the gallery, or start a blank canvas (Story 9:16, Square, Post 4:5, Wide 16:9)
- One finger draws; two fingers pinch-zoom, pan and rotate
- Layers: add, copy, move up/down, hide/show, opacity, delete
- Brush and eraser with size and softness; stylus pressure changes brush width
- Color swatches plus hue / saturation / lightness sliders
- Undo and redo (last 20 steps)
- Save to the gallery as PNG (keeps transparency) or JPG, in Pictures/Skylight

## Coming next

- Stage 2: video editor (timeline, trim/split, text, music, MP4 export)
- Later: selection and cutout, text tool, filters and adjustments, stickers

## Getting the APK

Every push to `main` builds the app with GitHub Actions. Open the repo's
**Releases** page on your phone, download the newest `Skylight-N.apk`, and
open it to install.

To let new builds install over old ones, add four repository secrets
(Settings → Secrets and variables → Actions): `SKYLIGHT_KEYSTORE_B64`
(the keystore file, base64), `SKYLIGHT_KEYSTORE_PASSWORD`,
`SKYLIGHT_KEY_ALIAS` and `SKYLIGHT_KEY_PASSWORD`. Without them, each build
uses a temporary key and you have to uninstall before installing a new one.

Requires Android 10 or newer.

## Tech

Kotlin + Jetpack Compose (Material 3). Drawing uses Android's Canvas on
per-layer bitmaps; undo keeps whole-layer snapshots, so images are capped at
2048 px on the long side.
