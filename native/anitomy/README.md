# Offline anime filename parser

The app uses anitomy-ng. `Cargo.toml` and `Cargo.lock` pin it and its
dependencies, `rust-toolchain.toml` pins Rust, and `build-anitomy.ps1` pins the
Android NDK and API level and keeps the ELF alignment at 16 KiB.

The JNI bridge returns alternating element-kind/value strings. Duplicate fields
are preserved so the Kotlin resolver can reject ambiguous episode ranges.

## Build locally

Install Rust through rustup and the pinned Android NDK. From the repository root,
using PowerShell 7 on Windows, Linux, or macOS:

```powershell
./buildscripts/build-anitomy.ps1 -AndroidNdk /path/to/ndk/30.0.16248370
```

This builds both shipped architectures and copies only `libmpvnova_anitomy.so` into
their existing `app/src/main/jniLibs` directories. Gradle packages these prebuilts;
ordinary APK builds do not require Rust. The `build-anitomy` GitHub workflow can
also produce downloadable parser-only artifacts without rebuilding the player.

Unit tests such as `TitlesTest` run without the parser unless the test JVM finds a host
build of it. To test with it, run `cargo build --release --locked` in this directory and copy
the library from `target/release` to `app/src/test/jniLibs`, the only folder of this project
where Gradle lets the tests look. The host library is for local tests only; never commit it or
put it in the Android APK.

## Updating anitomy-ng

1. Read the upstream release notes and change the exact `anitomy-ng` version in
   `Cargo.toml`. Do not switch to an unpinned branch or wildcard version.
2. In this directory, run `cargo update -p anitomy-ng --precise NEW_VERSION` and
   review the resulting `Cargo.lock` changes. Update `rust-toolchain.toml` only
   when needed and update the version/source link in
   `app/src/main/assets/licenses/THIRD_PARTY_LICENSES.txt`.
3. Rebuild the host library and run `TitlesTest` with it, as above. Also try real brackets
   and years, release credits, Unicode titles, multiple episodes, and missing or misleading
   metadata.
4. Rebuild both Android parser libraries locally, or push the reviewed source
   to an approved branch and run the `build-anitomy` workflow on that branch.
   Download the parser artifact and replace only its two parser libraries.
5. Record the new hashes (see the main README), then build and verify both APKs. Review the
   source/lockfile/binary diff together before committing and releasing.

Upstream: https://github.com/tylergibbs2/anitomy-ng (MPL-2.0).
The upstream parser is unmodified; this directory contains mpvNova's JNI bridge.
