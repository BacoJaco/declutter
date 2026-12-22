# Declutter

An Android app for scrolling your gallery in random order and keeping or
removing each photo and video.

- [DESIGN.md](DESIGN.md): how the app should work
- `prototype/index.html`: clickable prototype; open it in a browser

## Installing

1. Download `declutter.apk` from the [latest release](https://github.com/BacoJaco/declutter/releases/latest)
   on a phone with Android 13 or newer, and open it.
2. Allow access to all photos and videos.
3. Turn on media management, so removals don't need a popup each time.

Removed items go to Android's trash. The app has no internet access, so nothing
leaves the phone.

## Building

Needs JDK 21 and the Android SDK (platform 36). The app runs on Android 13 and up.

    ./gradlew testDebugUnitTest assembleRelease

The APK ends up in `app/build/outputs/apk/release/`. It is signed with the debug
key of the computer that built it, so updates have to come from the same computer.
