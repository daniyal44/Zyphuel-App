# Master Prompt — Convert Zyphuel Images to WebP

Copy everything below into an AI coding agent (Claude Code, Cursor, Gemini, etc.).

---

Act as a Senior Mobile Asset Optimization Engineer. Convert all eligible raster
images under `D:\Games\New folder-web\Claude\images` into production-ready WebP
for the Zyphuel Android + iOS app, website and documentation, without breaking a
single asset reference or build.

## 0. Environment
- Windows path: `D:\Games\New folder-web\Claude\images`
- Python 3.14 is installed. Pillow is installed at
  `C:\Users\mdani\AppData\Roaming\Python\Python314\site-packages\PIL`.
- Converter: `scripts\convert_images_to_webp.py` (Pillow, quality configurable,
  method 6, EXIF orientation, alpha preserved, verification, audit table).
- If Pillow is missing: `python -m pip install --quiet Pillow`.
- If Pillow cannot be installed, fall back to `cwebp -q 82 -alpha_q 100`.

## 1. Audit first
1. Recursively scan for `.jpg`, `.jpeg`, `.png`, `.bmp`, `.tif`, `.tiff`, `.ico`
   (case-insensitive).
2. Do **not** convert files that Android/iOS build tooling requires as PNG:
   adaptive/launcher icons, `mipmap-*`, `ic_launcher*`, `AppIcon.appiconset`,
   notification icons, splash-screen resources, or any asset named in
   `Contents.json`, `AndroidManifest.xml` or CI icon assertions.
3. List every skipped file and the reason.
4. Detect output collisions (e.g. `banner.jpg` + `banner.png` -> `banner.webp`).
   Convert the first to `banner.webp` and the duplicate to `banner_png.webp` (or
   `banner_jpg.webp`); never silently skip it.
5. To finish an interrupted conversion, use `--missing-only`: it converts only
   sources whose target `.webp` is missing or invalid.

## 2. Convert safely
Use one of these modes:

**Safe mode (recommended; originals untouched):**
```powershell
python scripts\convert_images_to_webp.py --root images --output-dir images/webp_output --quality 82
```

**Same-folder mode (only after reviewing the audit):**
```powershell
python scripts\convert_images_to_webp.py --root images --quality 82
```

Requirements:
- `ImageOps.exif_transpose()` for phone-camera orientation.
- PNG/palette transparency -> RGBA; opaque images -> RGB; CMYK JPEG -> RGB.
- `quality=82`, `method=6`, `alpha_quality=100` where supported.
- Same basename + `.webp`; recursive subfolders mirrored.
- Never delete or overwrite originals during conversion.
- Do not update any code reference until every output is verified.

## 3. Verify every output
- Each source has a matching `.webp` in the expected output path.
- File size > 0 bytes and the WebP signature (`RIFF....WEBP`) is valid.
- Pillow re-opens and verifies each output.
- Print the summary:
  - Total images found
  - Successfully converted
  - Skipped / failed (with reasons)
  - Original total size (MB)
  - New WebP total size (MB)
  - Percentage saved

## 4. Reference audit (do not apply until confirmation)
Search the entire repository, excluding `build/`, `.git/`, `node_modules/`:

```powershell
rg -n --glob '!**/build/**' --glob '!**/.git/**' "images/|\.jpg|\.jpeg|\.png" .
```

Check:
- Android Kotlin/Compose: `app/src/main/**`, drawable/mipmap references,
  `AndroidManifest.xml`, any `images/...` path or filename string.
- iOS Swift/SwiftUI: `ios/Zyphuel/**`, `Assets.xcassets`, `Contents.json`,
  `project.yml`, any `UIImage(named:)` or bundle path.
- Website: `index.html`, `SEOManager.js`, `WEBSITE_SEO_MANAGER.jsx`,
  `WEBSITE_SEO_AEO_GEO_META_TAGS.html`, JSON-LD `og:image` URLs.
- Docs/config: `.md`, `.json`, `.yml`, `.yaml`, `.bat`, `.py`.
- Distinguish real local refs from remote URLs (`https://www.zyphuel.com/*.jpg`)
  and dynamic user uploads (`cnic_front.jpg`); do not rewrite remote URLs or
  uploaded-file names.

Framework support:
- Android minSdk 24 supports WebP (static and lossy); iOS 14+ supports WebP via
  `UIImage`/`URLSession`; use a `<picture><source type="image/webp">` fallback on
  the website.
- Keep PNG/JPEG versions for icons or platforms that require them.

## 5. Final verification
- Zero broken references to any deleted/renamed local image.
- `python scripts/sync_versions.py --bump` (sequential version rule).
- Android: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`
- iOS (macOS): `cd ios && ./bootstrap.sh test`
- Website: open `index.html` and the affected pages; confirm WebP loads and the
  structured-data images are unchanged.
- Report: converted count, size before/after, % saved, skipped assets, updated
  reference files.

## Hard safety rules
- Never delete user data, originals, or assets without explicit confirmation.
- Keep `images/_originals_backup/` (or `images/webp_output/`) until the user
  confirms.
- Do not change prices, auth, database migrations, or unrelated code.
- If any conversion fails, stop moving/deleting originals and report the exact
  failure.
