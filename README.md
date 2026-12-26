# TV Player

A small, offline-first video player for one Android TV. It plays files from a USB drive or the TV's own storage.

It is a cut-down personal fork of [mpvNova](https://github.com/Laskco/mpvNova) by Laskco, which builds on
[mpv-android](https://github.com/mpv-android/mpv-android) and [mpv](https://github.com/mpv-player/mpv).
It isn't an official mpvNova build.

## What it does

- A Home screen with what you're watching, your shows and your films, read from the names of the files
- The next episode by itself, seasons, watched marks, and Hide Spoilers for the episodes you haven't reached
- Subtitles inside the file, beside it, or from OpenSubtitles.com, SubDL and Wyzie with your own key
- Subtitle and sound tracks and the subtitle delay, remembered for the whole show; text size and sound delay for all
- Chapters, speed, pictures while you move through a film, and Dolby and DTS sent on to a receiver
- Posters and descriptions from TMDB with your own key, or frames from the files without one
- `.edl` cuts and local playlists

Everything is drawn in points of a 1920 × 1080 screen and scaled by the width of the real one, so it takes up the same
part of every TV, whatever its resolution or text size.

## What it can and can't reach

The player engine is kept offline: it opens files on the TV's storage and nothing else, even when a playlist
points somewhere else. The app only goes online with a key of yours: to check it, to sign in or out, to find
subtitles, or for TMDB's posters and descriptions.
`HttpsClient.kt` is the one place that does, over HTTPS, and `OnlineService` in it lists every host.

Other apps can start it, and pause or skip through Android's media controls, but none can give it a file or an
address to open. It never changes, moves or deletes your files.

## Building

You need JDK 21 and the Android SDK (platform 37.2, build tools 37.0.0).

```sh
./gradlew :app:assembleDefaultDebug                          # an APK per ABI in app/build/outputs/apk
./gradlew :app:testDefaultDebugUnitTest                      # tests
./gradlew :app:detekt :app:lintDefaultDebug                  # style and Android's own checks
./gradlew :app:assembleDefaultRelease                        # minified, no file names in the log
```

To sign a release, copy `keystore.properties.example` to `keystore.properties` and fill it in.

### Native libraries

mpv, FFmpeg and the rest are checked in under `app/src/main/jniLibs`, for `arm64-v8a` and `armeabi-v7a`. Every build
compares them with `gradle/native-libraries.sha256` and stops if one differs. To rebuild them see
[buildscripts/README.md](buildscripts/README.md). If you copy them in yourself, as from the `build-native` or
`build-anitomy` workflow, record the new hashes:

```sh
shasum -a 256 app/src/main/jniLibs/*/*.so > gradle/native-libraries.sha256
```

### Dependencies

`gradle/verification-metadata.xml` holds the SHA-256 of every library and plugin, and Gradle refuses anything else.
After changing a version, write it again and look at what changed:

```sh
./gradlew --write-verification-metadata sha256 :app:assembleDefaultDebug :app:assembleDefaultRelease \
    :app:testDefaultDebugUnitTest :app:detekt :app:lintDefaultDebug
```

## Licences

The app's own code is under the MIT licence ([LICENSE](LICENSE)), and its typeface, Inter, under the SIL Open Font
License. The APK also contains FFmpeg and other GPL libraries, so as a whole it is under the GPL, version 3 or later
([COPYING.GPLv3](COPYING.GPLv3)).
The full list is in [THIRD_PARTY_LICENSES.txt](app/src/main/assets/licenses/THIRD_PARTY_LICENSES.txt).
