# Etiketten-Studio – mechanics sheet

Values read from the original Android app (version 5.24.1): its DEX code and
its native libraries `libXBitmap.so` and `libQYAI_SDK.so` (arm64-v8a), decompiled
with Ghidra. Addresses are file addresses as the built-in engine shows them
(Ghidra adds 0x100000). "estimated" means I looked for the value in the code and
didn't find it.

## Element kinds (DEX: basiclib.entity / d30.dto.model)

| Kind | Evidence | Rebuild |
|---|---|---|
| Text | `TextProperty` (font id, size index, align, bold, italic, underline, line-through, spacing) | Text element with the same switches |
| Time | `LabelElement.TYPE_ELEMENT_TIME`, `LabelTimeInfo` (timestamp + dateFormat) | Time element: live or fixed date, format list, extra days |
| Barcode | `BarcodeProperty`, `BarcodeFormat` (7 constants) | 6 own encoders: Code 128, Code 39, EAN-13, EAN-8, UPC-A, ITF |
| QR code | `QrcodeProperty`, `ErrorCorrection` | QR with L/M/Q/H |
| Shapes | `GeometryProperty`, `Figure` (4 constants), `LineStyle` | rectangle, rounded rectangle, ellipse, triangle, line; solid/dashed/dotted |
| Icons | `resource.dto.Icon`, `IconSort`, `sticker.Sticker` (server catalogue) | 20 own vector icons |
| Frames | `d30.dto.frame.Frame` (server catalogue) | 8 own frame styles |
| Fonts | `FontTypeface`, `TypefaceLoader` (server download) | installed system fonts + load any .ttf/.otf |
| Photo | `ImageProperty` (ColorMode, FitXY), `CropAndAdjustActivity.r0(int)` | 4 conversion modes, below |

## Element defaults (DEX)

| Value | Default | Source |
|---|---|---|
| Text font id | 5 | `TextProperty.c()` – `getLong("TypefaceID", 5)` (font comes from the server; rebuild uses Arial) |
| Text size index | 3 | `TextProperty.c()` – `getInt("TextSize", 3)`; pt per step estimated (index 3 → 10 pt) |
| Text alignment | 0 (left) | `TextProperty.c()` |
| Bold / italic / underline / strike | off | `TextProperty.c()` |
| Line spacing factor | 1.0 | `TextProperty.c()` – `0x3f800000` |
| Line spacing add | -1.0 (= not set) | `TextProperty.c()` – `0xbf800000` |
| Letter spacing | 0.3 | `TextProperty.c()` – `0x3e99999a`; unit unknown, rebuild uses mm (estimated) |
| Barcode format | 0 | `BarcodeProperty.a()`; 0 → Code 128 estimated |
| Barcode text position | 2 | `BarcodeProperty.a()`; 2 → below (estimated mapping) |
| Barcode long guard lines | true | `BarcodeProperty.a()` – "ShowLongLine" |
| Photo colour mode | 0 = dithering | `ImageProperty.a()` + `CropAndAdjustActivity.r0`: 1 → `bgr2Gray`, 2 → `thinLine`, otherwise `ditherWithTrans` |
| Photo FitXY | false → keep proportions | `ImageProperty.a()` |

## Photo modes

All modes first put a white background under transparent pixels
(`XBitmapUtil.addWhiteBackground`, called from `ditherWithTrans` and `threshold`).
Grey is OpenCV `cvtColor` BGR/RGB→GRAY: `0.299 R + 0.587 G + 0.114 B` in 14-bit
fixed point (`bgr2Gray` 0xaae8, `binarize` 0x5ae54).

### Mode 0 – Rasterung (default)
`XBitmapUtil.dithering(bmp, width)` → `nDitheringWithResize(src, dst, width, 0, level=1)`
(libXBitmap 0xad64):
1. resize to the width, height in proportion (`INTER_AREA`; rebuild: triangle filter),
2. `sharpen` (0xaec8): `filter2D` with `[0 -1 0; -1 5 -1; 0 -1 0]`, border reflect-101,
3. grey (`cvtColor` code 7),
4. `FloydSteinbergDithering(mat, 1, …)` (0xafd8): level 1 → callback 0x124b0 →
   `AIProcess::ImageEnhance(mat, size, {}, PrintModel 0, DitherLevel 2, false, false)`
   (libQYAI 0x712e0):
   * `AutoContrast` (0x555ac): 256-bin histogram, clip **0.05 %** (`0x16540` = 0.05) at each
     end, stretch `v·255/(high−low) − low·255/(high−low)`, skipped if the offset ≤ −300,
   * `ComputeSpectrumEnergy` (0x3c214, mean of log(1+|DFT|)) < **9.0** → `USMSharpFilter(0,3,100,0)`
     and dither level 0. **Not rebuilt** (only for very blurry photos),
   * white mask = pixels ≥ **250**; if more than **60 %** are white: `SetColorLevel(0, 0.5, 255)`
     and the 5/−1 sharpen,
   * level 2 has bit 1 set → `AddRandomNoise(15)` (0x44614): uniform ±15 on pixels ≤ **240**
     (original random from /dev/urandom; rebuild uses a fixed seed so the preview stays still),
   * mask blurred with `GaussianBlur` σ = **3.0** (kernel 19, reflect-101); copy with
     `SetColorLevel(0, 1.0, 240)`; `AlphaBlen` (0x48200, values ×1/255) mixes it in by the mask,
   * `Core::FSDither(mat, 1 bit, kernel 1)` (0x35d04): quantise `v >> 7` (so ≥ 128 is white),
     kernel table at 0x1855e: kernel 1 = **Jarvis-Judice-Ninke /48**
     (`7 5 / 3 5 7 5 3 / 1 3 5 3 1`). The table also holds Floyd-Steinberg /16 (kernel 0),
     Stucki /42 (2) and Burkes /32 (3). Errors are whole numbers, clamped 0..255; no error is
     passed on from column 0, the last 2 columns or the last 2 rows (bounds checks in 0x35d04).

### Mode 1 – Graustufen
`bgr2Gray` (0xaae8): grey written back as `v·0x010101 | 0xff000000`. Printing then rasterises it
(printer step below).

### Mode 2 – Strichzeichnung
`nThinLine` (0xd360) → `AIProcess::ThinLine_Threshold` (libQYAI 0x8420c):
* `adaptiveThreshold(grey, 255, GAUSSIAN_C, BINARY, block 61, C 20)` (σ = 9.5 for block 61),
* `filter2D` with `[0 -1 0; -1 5 -1; 0 -1 0]`, then `threshold(120, 255, BINARY)`,
* result = NOT(NOT a OR NOT b) = a AND b: white only where both are white.

### Schwarz-Weiß
`XBitmapUtil.threshold(bmp, …)` passes **127** (`const/16 v1, 0x7f`) to `nThresholdWithThresh`
(0xd5cc) → `AIProcess::binarize` (0x5ae54) → `cv::threshold(grey, t, 255, THRESH_BINARY)`:
grey > 127 is white. The rebuild shows a slider (default 127).

### Rebuild extras
Brightness, contrast and invert sliders (all off by default) are not in the decompiled path.

## Printing

* Printer data step `FloydSteinbergDithering(cv::Mat, int, bool, JNIEnv*, signed char*)`
  (libXBitmap 0xdd44): grey pixel **≤ 128** (`< 0x81`) prints black, error = v (black) or
  v − 255 (white), spread with **Stucki /42** (`8 4 / 2 4 8 4 2 / 1 2 4 2 1`), whole numbers,
  clamped 0..255; bits packed 8 per byte, MSB first, after an 8-byte header. The rebuild's
  "Druckansicht" and black/white export use exactly this rule on the whole label.
* Printer resolution 203 dpi = 8 dots/mm (estimated – not found in the code).
* The original prints over Bluetooth to its own printers; the rebuild exports PNG
  (203/300 dpi, optional pure black/white) and opens the Windows print dialog.
* Text elements go through `textEnhance` before printing in the original (`TextElement.process`);
  not rebuilt.

## Rebuild-only editor rules

* Drag to move, snap to the label centre within 0.7 mm, positions rounded to 0.1 mm.
* The resize handle keeps the opposite corner; Shift (and always for QR codes and icons) keeps proportions.
* Arrow keys move 0.5 mm (Shift: 2 mm).
