# Building

The native libraries are checked in under `app/src/main/jniLibs`, and Gradle builds the app with them. You only need
these scripts to change them.

This process is supported on Linux and macOS. Windows (or WSL) will **not** work.

## Download dependencies

`include/download-deps.sh` applies everything in `patches/` to the pinned mpv and FFmpeg. After changing either
revision, check that they still apply and rebuild both ABIs.

`download.sh` will take care of installing the Android SDK, NDK and downloading the sources.

If you're running on Debian/Ubuntu or RHEL/Fedora it will also install the necessary dependencies for you.

```sh
./download.sh
```

If you already have the Android SDK installed you can symlink `sdk/android-sdk-linux` (`sdk/android-sdk-mac` on macOS)
to your SDK root before running the script and the necessary SDK packages will still be installed.

A matching NDK version (inside the SDK) will be picked up automatically or downloaded and installed otherwise.

## Build

The app ships 64-bit ARM (`arm64`) and 32-bit ARM (`armv7l`, which `buildall.sh` builds unless told otherwise). Build mpv
for the first, then mpv for the second and the app:

```sh
./buildall.sh --arch arm64 mpv
./buildall.sh
```

The last step builds `libplayer.so` from `app/src/main/jni` for every ABI that has an mpv, puts the libraries in
`app/src/main/jniLibs`, writes their hashes to `gradle/native-libraries.sha256` and builds the APKs. An ABI you didn't
build keeps the libraries it has.

Run `buildall.sh` with `--clean` to clean the build directories before building.
For a guaranteed clean build also run `rm -rf prefix` beforehand.

# Developing

## Getting logs

```sh
adb logcat # get all logs, useful when drivers/vendor libs output to logcat
adb logcat -s mpv # get only mpv logs
```

## Rebuilding a single component

If you've made changes to a single component (e.g. ffmpeg or mpv), build it for each ABI, and then the app as above:

```sh
./buildall.sh -n --arch arm64 ffmpeg # optional: add --clean to build from a clean state
./buildall.sh -n ffmpeg
./buildall.sh -n
adb install -r ../app/build/outputs/apk/default/debug/app-default-arm64-v8a-debug.apk
```

The last `buildall.sh -n` is enough after a change to `app/src/main/jni`.

## Using Android Studio

You can use Android Studio to develop the Java part of the codebase.

You should point Android Studio to the existing SDK installation at `buildscripts/sdk/android-sdk-linux`
(`android-sdk-mac` on macOS).
Then click "Open an existing Android Studio project" and select this repository root.

Note that Android Studio packages the bundled native
libraries from `app/src/main/jniLibs` as-is. Do not rebuild or replace those
libraries as part of normal app work.
