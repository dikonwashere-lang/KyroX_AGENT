# KyroX PRoot runtime provenance

KyroX bundles the ARM64 PRoot engine so the app can run its own Linux userspace without requiring the Termux application.

## Pinned upstream source

The native ARM64 files are fetched by `.github/workflows/android-apk.yml` from the immutable upstream source revision:

`Ultra-Guru/Aroxagent@780de6d8ec2c0f4c5f15e9cf4e87e5ae90567e9c/platform/terminal/src/main/jniLibs/arm64-v8a/`

Each binary is verified against its SHA-256 digest in the workflow before Gradle packages it. The upstream provenance record identifies the binaries as Termux project's PRoot 5.1.107.92 package, talloc 2.4.3 and libandroid-shmem 0.7.

## Components and licenses

- PRoot: GPL-2.0-or-later. Source: https://github.com/proot-me/proot and https://github.com/termux/proot
- talloc: LGPL-3.0. Source: https://www.samba.org/ftp/talloc/
- libandroid-shmem: MIT. Source: https://github.com/termux/libandroid-shmem

The PRoot engine is a native userspace process. It does not require or grant Android root. The Ubuntu ARM64 root filesystem is downloaded from the official Ubuntu CD image host at first launch and verified against the SHA256SUMS manifest served by that same official release directory.

## Android packaging

PRoot and its guest loader are placed in Android's extracted native-library directory because Android app-private data directories are not generally executable. `useLegacyPackaging = true` keeps these native executables in the APK's native library extraction path. Shared native dependencies are staged with app-private symlinks and supplied through `LD_LIBRARY_PATH`.
