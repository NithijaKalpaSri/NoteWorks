# NoteWorks

A small, fast Android app that keeps your PDFs, files and notes organised in projects. Everything stays on your phone, with no account and no storage permission needed.

![Android 9+](https://img.shields.io/badge/Android-9%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4)

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" width="240" alt="Home screen with the Inbox card and a list of projects"><br><b>Projects</b></td>
    <td align="center"><img src="docs/screenshots/project.png" width="240" alt="Inside a project, with folders listed first and then files"><br><b>Inside a project</b></td>
    <td align="center"><img src="docs/screenshots/sort.png" width="240" alt="Sort Inbox screen suggesting where each file goes"><br><b>Sort Inbox</b></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/pdf.png" width="240" alt="A PDF open in the built-in viewer"><br><b>PDF viewer</b></td>
    <td align="center"><img src="docs/screenshots/note.png" width="240" alt="A note open in the editor"><br><b>Notes</b></td>
    <td align="center"><img src="docs/screenshots/dark.png" width="240" alt="Home screen in dark mode"><br><b>Dark mode</b></td>
  </tr>
</table>

## Features

- **Projects.** Keep each subject together, with a description and its own folders, files and notes.
- **Simple lists.** Folders first, then files, as in Windows Explorer.
- **Sorting suggestions.** New files arrive in the Inbox. NoteWorks suggests a project or folder for each one, and nothing moves until you confirm.
- **Built-in viewer.** Read PDFs and pictures without leaving the app. Pinch or double-tap to zoom.
- **Notes.** Plain Markdown (`.md`) files that save as you type.
- **Search.** Finds file names and the text inside notes.
- **Share.** Send files to NoteWorks from any app, or share them out again.
- **Select several.** Hold a file to select more, then share, move or delete them together.
- **Trash and undo.** Deleted items can be restored until you empty the trash.
- **Backup.** Export the whole library as a zip that keeps your folders.
- **Modern look.** Material 3 with dark mode. On Android 12 and newer, colours follow your wallpaper.

## Install

1. Download the latest `NoteWorks-v…-release.apk` from this repository's **Releases** page, or [build it yourself](#build-from-source).
2. Open it on a phone with Android 9 or newer.
3. If Android asks, allow installs from the app you opened it with.

New versions install over the old one and keep your files.

> [!WARNING]
> Uninstalling NoteWorks deletes everything stored in it. To make a backup first, use **⋮ > Export everything as zip** on the home screen.

## How sorting works

Open **Sort** on the Inbox card. NoteWorks compares each file's name with:

1. the keywords you gave a project or folder, such as `invoice, receipt`
2. the name of the project or folder
3. the names of files already in it

The best match is suggested with the reason. Tap **⋮** beside a file to change where it goes or leave it in the Inbox. To set keywords, open a project's **⋮** menu and choose **Keywords for sorting**.

## Good to know

- Search does not read the text inside PDFs.
- Word, Excel and other file types can be stored, but they open in another app.
- There is no sync between devices.

## Build from source

You need:

- JDK 17 or newer
- Gradle 8.13 or a newer 8.x version
- Android SDK with platform 36

Create `local.properties` in the project folder with the path to your SDK:

```properties
sdk.dir=C\:/Users/you/AppData/Local/Android/Sdk
```

Then run:

```sh
gradle :app:assembleRelease   # builds the APK
gradle :core:test             # runs the tests, no phone needed
```

The APK is saved in `app/build/outputs/apk/release/`.

### Releasing a new version

Change these at the top of [`app/build.gradle.kts`](app/build.gradle.kts). The APK's file name follows them.

```kotlin
val appVersion = "1.1.0"
val appBuild = 2        // raise by one for every release
```

Release builds are signed with the debug key of the computer that builds them. Updates only install over an existing copy signed with the same key, so back up `.android/debug.keystore` from your user folder and never commit it.

## Project structure

```text
NoteWorks/
├── app/     Android app: screens, theme, PDF viewer, sharing
├── core/    File storage, trash, search and sorting, with tests
└── docs/    Screenshots for this README
```

`core` is plain Kotlin with no Android code, so its tests run on any computer.

## Built with

- [Kotlin](https://kotlinlang.org)
- [Jetpack Compose](https://developer.android.com/compose) and [Material 3](https://m3.material.io)
- Android's own [`PdfRenderer`](https://developer.android.com/reference/android/graphics/pdf/PdfRenderer)
