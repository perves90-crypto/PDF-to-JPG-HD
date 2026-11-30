# PDF to JPG HD

**Black & Gold Edition** — Android PDF-to-JPEG converter.

## Features
- Select a PDF using Android's document picker.
- Select an output folder.
- Convert every page or a custom page list/range, e.g. `1-29,30,100`.
- HD 2x, Full HD 3x and Ultra HD 4x rendering.
- JPEG quality 100; each page is saved as a separate JPG.
- Sequential rendering to limit peak memory usage.
- Offline conversion after installation.

## Build APK
GitHub Actions automatically builds a debug APK on every push to `main`.
1. Open the **Actions** tab.
2. Select the latest **Android APK Build** run.
3. Download the `PDF-to-JPG-HD-debug` artifact.
4. Extract the ZIP to get `app-debug.apk`, then install it on your Android phone.

You can also build locally with Android Studio and Android SDK Platform 35.

## Page selection
Leave the page field blank to convert all pages. Examples:
- `29` — page 29 only
- `29,30,100` — selected pages
- `1-100` — a range
- `1-29,30,100` — range plus individual pages

## Notes
Large PDFs and Ultra HD output require more storage and processing time. Test on sample documents before production use.
