# TV Player

A small, offline-first video player for one Android TV. It plays files from a USB drive or the TV's own storage.

It is a cut-down personal fork of [mpvNova](https://github.com/Laskco/mpvNova) by Laskco, which builds on
[mpv-android](https://github.com/mpv-android/mpv-android) and [mpv](https://github.com/mpv-player/mpv).
It isn't an official mpvNova build.

## What it does

- Browse folders and play video, `.edl` cuts and local playlists
- Recent films, resume, watched marks, play next
- Subtitles beside the video, inside it, or from OpenSubtitles.com, SubDL and Wyzie with your own key
- Audio and subtitle tracks (remembered per series), delays, subtitle size and position, chapters, speed, aspect ratio
- HDMI passthrough, and a choice of video decoders with automatic fallbacks

## What it can and can't reach

The player engine is kept offline: it opens files on the TV's storage and nothing else, even when a playlist
points somewhere else. The app only goes online when you search for subtitles, or after you type a TMDB key.
`HttpsClient.kt` is the one place that does, over HTTPS, and `OnlineService` in it lists every host.

No other app can open, call or listen to it. It never changes, moves or deletes your files.

## Building

You need JDK 21 and the Android SDK (platform 37.2, build tools 37.0.0).

```sh
./gradlew :app:assembleDefaultDebug                          # an APK per ABI in app/build/outputs/apk
./gradlew :app:testDefaultDebugUnitTest :app:detekt          # tests and lint
./gradlew :app:assembleDefaultRelease                        # minified, no file names in the log
```

To sign a release, copy `keystore.properties.example` to `keystore.properties` and fill it in.

### Native libraries

mpv, FFmpeg and the rest are checked in under `app/src/main/jniLibs`, for `arm64-v8a` and `armeabi-v7a`. Every build
compares them with `gradle/native-libraries.sha256` and stops if one differs. To rebuild them see
[buildscripts/README.md](buildscripts/README.md), or run the `build-native` workflow. Then record the new hashes:

```sh
shasum -a 256 app/src/main/jniLibs/*/*.so > gradle/native-libraries.sha256
```

### Dependencies

`gradle/verification-metadata.xml` holds the SHA-256 of every library and plugin, and Gradle refuses anything else.
After changing a version, write it again and look at what changed:

```sh
./gradlew --write-verification-metadata sha256 :app:assembleDefaultDebug :app:assembleDefaultRelease \
    :app:testDefaultDebugUnitTest :app:detekt
```

## Licences

The app's own code is under the MIT licence ([LICENSE](LICENSE)), and the file picker under MPL-2.0. The APK also contains
FFmpeg and other GPL libraries, so as a whole it is under the GPL, version 3 or later ([COPYING.GPLv3](COPYING.GPLv3)).
The full list is in [THIRD_PARTY_LICENSES.txt](app/src/main/assets/licenses/THIRD_PARTY_LICENSES.txt).
