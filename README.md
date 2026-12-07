# Skylight

A touch-first, Photoshop-style photo editor for Android phones (video coming next).

## What's in it

**Photoshop layout:** tool rail on the left, tool options bar along the top, docked Layers panel, foreground/background color chips.

**Tools** (grouped like Photoshop; tap the group again in the options bar to switch)
- Crop with aspect ratios, rotate 90°, flip horizontal/vertical
- Spot Healing Brush, Healing Brush, Clone Stamp (set source, aligned)
- Dodge, Burn, Sponge (saturate/desaturate); Blur, Sharpen, Smudge
- Pencil and Magic Eraser
- Move with free transform (drag, corner handle to resize, top handle to rotate), flip layer
- Rectangular Marquee, Lasso, Magic Wand (with tolerance)
- Brush and Eraser (size, hardness, opacity, stylus pressure)
- Paint Bucket (tolerance), Gradient (linear/radial, FG→BG or FG→clear)
- Type (fonts, size, color, outline, shadow, alignment; editable later)
- Shapes (rectangle, rounded, ellipse, line; fill or outline)
- Eyedropper

**Selections:** select all, deselect, invert, copy/cut to new layer, fill, delete, select layer pixels. Brushes, fills, gradients and adjustments stay inside the selection.

**Layers:** 17 blend modes (Multiply, Screen, Overlay, Soft Light…), opacity, lock, hide, rename, duplicate, reorder, merge down, flatten, place photos as new layers.

**Adjustments:** brightness, contrast, exposure, levels, saturation, hue, warmth, tint, color balance — with live preview.

**Color looks:** 15 one-tap looks (Cinematic, Vintage, B&W, Noir, Sepia, Sunset, Neon…).

**Overlays:** light leaks, lens flare, bokeh, film grain, dust & scratches, vignette, sunset glow, rainbow, paper, halftone, VHS lines — each on its own layer with a blend mode.

**Background removal:** on-device cutout (Google ML Kit subject segmentation).

**Templates:** YouTube thumbnail, Game Day post, Instagram story, quote post, event flyer, sale post.

**History panel:** tap any step to jump back or forward.

**Color panel:** big saturation/brightness square with hue strip, hex input, and saved swatches.

**Gestures:** one finger uses the tool; two fingers zoom, pan and rotate the view.

Save to the gallery as PNG or JPG in Pictures/Skylight.

## Getting the APK

Every push to `main` builds the app with GitHub Actions. Open the repo's
**Releases** page on your phone, download the newest `Skylight-N.apk`, and
open it to install. Requires Android 10 or newer.

To let new builds install over old ones, add four repository secrets
(Settings → Secrets and variables → Actions): `SKYLIGHT_KEYSTORE_B64`
(the keystore file, base64), `SKYLIGHT_KEYSTORE_PASSWORD`,
`SKYLIGHT_KEY_ALIAS` and `SKYLIGHT_KEY_PASSWORD`. Without them, each build
uses a temporary key and you have to uninstall before installing a new one.

## Tech

Kotlin + Jetpack Compose (Material 3). Each layer is a canvas-size bitmap;
undo keeps whole-layer snapshots (last 20 steps), so images are capped at
2048 px on the long side.

## Round 2 additions

- **Adjustment layers** (Adjustments grid): Brightness/Contrast, Levels, Curves, Exposure, Vibrance, Hue/Saturation, Color Balance, Black & White, Photo Filter, Channel Mixer, Invert, Posterize, Threshold, Gradient Map, Selective Color — editable any time.
- **Layer masks** (paint black to hide, white to show), **layer styles (fx)**: drop shadow, stroke, outer glow, inner shadow, bevel, color overlay; **Fill** vs Opacity.
- **Groups**, **lock types** (transparent pixels, image pixels, position, all), **kind filter**.
- **Channels** (view R/G/B, load as selection) and **Paths** (save selections, stroke/fill), plus the **Pen tool**.
- **Filters menu**: Gaussian/Motion/Zoom Blur, Unsharp Mask, Add/Reduce Noise, Mosaic, Emboss, Find Edges, Diffuse Glow, Oil Paint, Lens Vignette.
- **Library**: graphics, text styles and colors saved on the phone for reuse.
