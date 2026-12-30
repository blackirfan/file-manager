# File Manager

Android file manager written in Kotlin and Jetpack Compose. Android 8.0 (API 26) and later.

## Features

- **Home:** storage chart by file type, category shortcuts, recent files.
- **Storage dashboard:** tap the chart on Home to see which type of data takes the most space, every type ranked, and the largest files.
- **Files:** list or grid with thumbnails, sorting, search, multi-select, copy, move, rename, share, ZIP and unzip. SD cards are supported.
- **Viewers:** images, video, audio, PDF, Word (`.docx`, `.doc`), Excel (`.xlsx`, `.xls`, `.csv`), PowerPoint (`.pptx`, `.ppt`), text and code, ZIP contents, APK details.
- **Deleting:** swipe left or select. Files go to the Trash with Undo and are removed after 30 days. Permanent deletion asks first.
- **Clean:** clears the cache of all apps through Android's own dialog, and finds leftover files.

## Build

You need JDK 17 and the Android SDK (platform 36). Put the SDK location in `local.properties`:

```properties
sdk.dir=D\:/Android/sdk
```

```
./gradlew installDebug          # build and install on a connected phone
./gradlew testDebugUnitTest     # unit tests
./gradlew assembleRelease       # small, optimised APK in app/build/outputs/apk/release
```

### Signing

Without configuration, release builds are signed with the debug key. That is fine for your own phone but not for Google Play. To use your own key, create `keystore.properties` (ignored by Git):

```properties
storeFile=my-key.jks
storePassword=...
keyAlias=...
keyPassword=...
```

## Code structure

```
app/src/main/java/com/filemanager/app
├── FileManagerApp.kt     creates all long-lived objects (AppContainer)
├── domain/               models and file type mapping, no Android code
├── data/                 file system, trash, cleaner, settings, media index
│   └── document/         parsers for Office, CSV and text files
└── ui/                   one package per screen
    ├── common/           file list, action menu, thumbnails
    └── viewer/           one viewer per kind of file
```

Rules that keep it maintainable:

- Everything that changes files goes through `FileOperationManager`. It handles progress, messages, Undo and refreshing the screens.
- Screens that list files extend `FileListViewModel` and show `FileCollection`, so selection and deletion behave the same everywhere.
- To support a new file type, add its extension in `FileTypes.kt`. For a new viewer, also add a `ViewerKind` and handle it in `ViewerScreen.kt`.
- All visible text is in `res/values/strings.xml`, ready for translation.

## Known limits

- Android does not let any app clear other apps' caches silently. Android 11 and later show a confirmation; older versions open Settings.
- `Android/data` and `Android/obb` are blocked by the system on Android 11 and later.
- Word and PowerPoint files are shown as readable content, not with their exact page layout. Password-protected files, `.rtf`, `.odt` and `.epub` have no built-in viewer; use "Open with another app".
- A long copy can stop if Android closes the app in the background.
- Google Play only accepts the "All files access" permission after a review of the app's purpose.
