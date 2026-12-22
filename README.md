# Folio

A simple document viewer for Android. Folio finds the PDF, Word, Excel and PowerPoint files on your phone and opens them in one tap.

- Opens PDF, `.docx`, `.xlsx` / `.xls` / `.ods` / `.csv`, `.pptx` and plain text files
- Search, filter and sort your documents, with recent files at the top
- Drag the handle on the right to jump to any page
- Find text inside Word, Excel, PowerPoint and text files
- Share, open with another app, or delete files (one or many, with undo)
- Light and dark theme
- No internet permission: your files never leave your phone

Older `.doc` and `.ppt` files can't be displayed; Folio offers to open them in another app.

## Install

Needs Android 8.0 or newer.

1. Download `Folio-vX.Y.Z.apk` from the [latest release](../../releases/latest).
2. Open it on your phone. If Android asks, allow installs from your browser or file manager.
3. Start Folio and allow access to files, so it can find your documents.

## Build

You need JDK 21, Node.js and the Android SDK (platform 37.2). Set `JAVA_HOME` to the JDK, and either set `ANDROID_HOME` or create `local.properties` with `sdk.dir=...`.

First build the Word, Excel and PowerPoint viewers, which are written in JavaScript in `web/`:

```
cd web
npm ci
node build.mjs
cd ..
```

Then build the app:

```
./gradlew assembleDebug
```

The APK ends up in `app/build/outputs/apk/debug/`. On Windows, use `gradlew.bat`. `assembleRelease` makes an unsigned APK that you sign with your own key.

## License

[MIT](LICENSE). Bundled libraries are listed in [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt).
