# My Notes

A notes app for Android, written from scratch with Kotlin and Jetpack Compose.

- Text styling, checklists, handwriting, folders and subfolders, Recycle bin, PDF import
- Pinch to zoom, from 75% to 600%
- Encrypted backups (AES-256) with a password or a recovery key
- Takes in notes shared from Samsung Notes as Microsoft Word files
- Asks for no permissions and cannot use the internet

## Building

Needs JDK 17, Android SDK 36 and Gradle 9.9.4.

```
gradle assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`. Android 10 or newer is needed to run it.

## Signing

The release build is signed with the debug key of the computer it is built on. An update installs over
the app on the phone only when it is signed with the same key, so keep a copy of
`.android/debug.keystore` from the user folder somewhere safe. It does not belong in this repository.

## Licence

All rights reserved, see [LICENSE.txt](LICENSE.txt).
