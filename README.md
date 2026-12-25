# NoteWorks

An Android app that keeps PDFs, files and notes sorted into folders. Everything stays on the phone, with no account and no permissions to grant. It needs Android 9 or newer.

## Using it

- **Projects** on the home screen each keep one subject together. A project has a description and holds its own folders, files and notes.
- **Add** brings in files from the phone, writes a note, or makes a project or folder. You can also share files to NoteWorks from any other app. NoteWorks keeps its own copy and leaves the original alone.
- **Inbox** is where new files arrive. **Sort** suggests a project or folder for each one, using its keywords, its name, and the files already in it. Nothing moves until you confirm.
- **Hold a file** to select several, then share, move or delete them together. Hold a project or folder for its options.
- **Search** covers file names and the text in notes. It does not read the text inside PDFs.
- **Trash** keeps deleted items until you empty it.

**Uninstalling the app deletes its library.** Use the menu's "Export everything as zip" on the home screen to make a backup.

## Building it

You need JDK 17 or newer, Gradle 8.13 or newer 8.x, and the Android SDK (platform 36). Put the SDK folder in `local.properties` as `sdk.dir`.

- `gradle :app:assembleRelease` builds `NoteWorks-v<version>-build<number>-release.apk` in `app/build/outputs/apk/release/`. Set the version and build number at the top of `app/build.gradle.kts`.
- `gradle :core:test` tests the file handling without a phone.

The APK is signed with this PC's debug key (`.android/debug.keystore` in your user folder). Keep that file: updates only install over the app if they are signed with the same key.

## How it is laid out

- `core` holds file handling, trash, search and sorting. It is plain Kotlin with no Android code.
- `app` holds the screens, made with Jetpack Compose and Material 3. PDFs are drawn by Android's built-in renderer.
