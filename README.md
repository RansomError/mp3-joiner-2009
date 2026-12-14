# MP3 Joiner 2009

A small Android app with a late-2000s desktop-inspired interface. Select multiple MP3 files (or share them into the app), reorder the queue, choose an output filename and folder, join, then share the result with another app.

## Audio handling

The app does not decode or re-encode audio. It copies MPEG audio frame bytes directly, so the audio stream is not recompressed. To avoid metadata blocks appearing in the middle of the joined stream, leading ID3v2 tags and trailing ID3v1 tags are removed from each input file. This is a stream concatenation, not a crossfade or gapless mastering tool. Files with different sample rates, channel modes, or encoder delay settings may not play as one seamless track on every player.

## Build

Open this project in Android Studio (JDK 17, Android SDK 35), or run:

```bash
gradle :app:assembleDebug
```

GitHub Actions builds `app/build/outputs/apk/debug/app-debug.apk` on every push to `main` and uploads it as an Actions artifact.

Minimum Android version: Android 6.0 (API 23).
