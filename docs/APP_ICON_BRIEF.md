# QuizX app icon — designer brief

This is the brief for the designer who will replace the current placeholder
icon before production launch.

## What exists today

- `app/src/main/res/drawable/ic_launcher_foreground.xml` — geometric "Q"
  ring + tail in white, vector format
- `app/src/main/res/drawable/ic_launcher_background.xml` — flat brand-pink
  fill (`#EE68F5`)
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` and
  `ic_launcher_round.xml` — adaptive icon descriptors that combine the two
  layers above

The placeholder is functional and safe (no copyright issues, looks fine on
a launcher) but lacks a distinct brand identity. Quality bar: a designed
mark that would pass an Android Excellence-style review.

## What we need

Two assets:

### 1. App launcher icon

- **Format**: adaptive icon. Two layers:
  - Foreground: vector (`.xml`) preferred; PNG with transparency at 432×432
    is acceptable for highly detailed marks.
  - Background: vector (`.xml`) preferred; can be flat colour, gradient,
    or simple shape. Should fill the entire 108×108 viewport.
- **Viewport**: 108×108 dp logical, with the inner 72×72 dp as the
  "safe zone". The outer 18 dp on each side may be cropped by launcher
  shape (circle / squircle / rounded square / teardrop).
- **Style notes**:
  - Brand colour is currently #EE68F5 (pink). Designer is welcome to
    propose a refined palette; if changing, also update
    `ic_launcher_background.xml` and the brand colour token in
    `ui/theme/Color.kt` for consistency.
  - The mark should evoke "education, practice tests, fast feedback" —
    optionally incorporate a "Q", a tick, a quiz card, or a stylised
    answer bubble. Avoid generic graduation caps and books.
  - Two font weights total app-wide (400 + 500). Icon should not lean
    heavily on text inside the mark.
- **Export**: replace `ic_launcher_foreground.xml` and
  `ic_launcher_background.xml`. Keep the same filenames so the manifest
  doesn't need changes.

### 2. Status-bar notification icon

- **Format**: vector `.xml` only, monochrome.
- **Path data**: white-on-transparent. Android extracts the alpha channel
  and applies its own tint (per system theme). Coloured fills are ignored.
- **Size**: 24×24 dp viewport.
- **Visual constraints**: the mark must read at status-bar height
  (~16 dp on most devices) without losing its identity. Avoid thin
  strokes (< 2 dp at 24×24). No interior detail that disappears at small
  sizes.
- **Export**: replace `app/src/main/res/drawable/ic_notification.xml`.
  Keep the same filename so the manifest meta-data doesn't need changes.

## Reference output formats

These are the file paths the build system already expects. Replacing the
contents is enough — no manifest or gradle changes required.

```
app/src/main/res/drawable/ic_launcher_foreground.xml
app/src/main/res/drawable/ic_launcher_background.xml
app/src/main/res/drawable/ic_notification.xml
```

If the designer prefers PNG for the launcher icon, deliver four sizes per
the standard mipmap density buckets (replace `mipmap-anydpi-v26/ic_launcher.xml`
and `ic_launcher_round.xml` with raster mipmap variants):

| Bucket  | Foreground PNG (432×432) |
|---------|---------------------------|
| mdpi    | 108×108 (legacy fallback) |
| hdpi    | 162×162                   |
| xhdpi   | 216×216                   |
| xxhdpi  | 324×324                   |
| xxxhdpi | 432×432                   |

Vector is strongly preferred — single source of truth, scales automatically,
smaller APK.

## Acceptance criteria

- Renders correctly on circle, squircle, rounded-square, and teardrop
  launcher shapes (test in Android Studio's adaptive-icon preview).
- Recognisable at 24×24 dp (status bar) and 96×96 dp (launcher).
- No safe-zone violations (no critical detail in the outer 18 dp).
- Notification icon survives Android's automatic alpha-only conversion.
- Looks good on light and dark launcher wallpapers.

## What the designer should NOT do

- Change manifest entries, gradle config, or theme tokens beyond the
  brand-colour suggestion above.
- Alter `Color.kt` brand tokens without communicating the change so the
  Compose theme can be updated to match.
- Use bitmap textures, drop shadows, or other raster effects in the
  vector files (defeats the point of a vector asset).

## Brand voice cues for inspiration

- Quiz, fast feedback, real-time scoring
- Indian student / SSC / Banking / Railway / UPSC test prep audience
- Polished, exam-app aesthetic — closer to Unacademy / Testbook than
  Duolingo's playfulness
- Designer is welcome to propose a refined name treatment if the brand
  mark should include one

## Once delivery is accepted

1. Drop the new files in place per "Reference output formats" above.
2. Update the placeholder header comment in
   `ic_launcher_foreground.xml` to remove the "PLACEHOLDER" warning.
3. Update this brief's "What exists today" section to reflect that the
   designed assets have shipped.
4. Run `./gradlew :app:bundleRelease` and confirm a clean build.
