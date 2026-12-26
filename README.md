# KyroX Agent

Native Kotlin Android app for a personal multi-agent AI workforce.

## Included

- Native Android application (minSdk 26), with OpenRouter chat integration.
- Android Keystore AES-GCM encrypted API key slots.
- Supervisor + four specialist agents, shared model ID and live tool activity.
- Built-in web search for research and current documentation.
- Shared app-private project workspace with file tools and path traversal protection.
- **KyroX-owned Ubuntu 24.04 ARM64 Linux environment**, installed into app-private storage.
- Bundled ARM64 PRoot engine; no Termux app or separate terminal app is required.
- Rootless Linux guest with Bash, apt, Python, Git, Node.js, compilers and build tools available after installing the developer toolchain.
- Android SAF folder picker for explicitly granted phone-folder access (file tools); Android storage permissions still apply.

## First launch

1. Install the KyroX APK.
2. Add your OpenRouter API key in Models.
3. Open **Terminal → Install KyroX Linux**. This downloads the official Ubuntu ARM64 base archive and verifies it against Ubuntu's published SHA256SUMS manifest before extraction.
4. Tap **Install developer toolchain** to install Python, Git, Node.js, npm, build-essential, CMake, curl and other common tools inside Ubuntu.
5. Agents and the Terminal tab can now run commands inside the same KyroX Linux guest. Their working directory is `/workspace`.

The first rootfs download is large and requires a working internet connection and sufficient free app storage. The Ubuntu filesystem remains in KyroX's private app data and is removed if Android clears the app's data or the app is uninstalled.

## Linux isolation and permissions

PRoot provides simulated root inside the Ubuntu guest. It does **not** grant Android root, access to other apps' private data, or permission to bypass Android's storage sandbox. Android shared folders are available only through permissions the user explicitly grants. The SAF file browser is not a kernel mount into Ubuntu yet; agent file tools and shell commands share the app-private `/workspace` project directory.

The current runtime targets ARM64 Android devices. PRoot is fetched at build time from a pinned upstream revision and every native library is checked against a committed SHA-256 digest manifest in the workflow. Binary provenance and licenses are documented in the build workflow's pinned source reference (PRoot GPLv2+, talloc LGPL-3.0, libandroid-shmem MIT).

## Build

The GitHub Actions workflow:

1. Installs JDK 17 and Android SDK platform 35.
2. Downloads the pinned ARM64 PRoot executable, guest loaders and shared libraries.
3. Verifies all native binary SHA-256 digests.
4. Runs `testDebugUnitTest` and `assembleDebug`.
5. Publishes the APK, source ZIP and SHA-256 checksums as a workflow artifact and GitHub Release.

For a local build, Gradle 8.9 and Android SDK 35 are required. The PRoot ARM64 native libraries must be present under `app/src/main/jniLibs/arm64-v8a/`.

## Model configuration

Default candidate: `nvidia/nemotron-3-super-120b-a12b:free`. Availability, pricing, rate limits and context limits are controlled by OpenRouter. All five agents use the same selected model ID; specialist key slots can fall back to the Supervisor key.

## Current limitations

- The first release targets ARM64 only.
- Ubuntu package installation requires network access and free storage.
- Shell commands run as simulated root inside the PRoot guest, not as Android root.
- Phone SAF folders are currently available to agent file tools, but are not directly mounted inside the Linux guest.
- Persistent interactive PTY sessions, terminal tabs, full streaming chat history, pause/resume and background task persistence remain future work.
- Browser search returns search snippets and URLs; it does not guarantee that every result page has been opened and verified.

## Security

Never commit API keys. OpenRouter keys are stored encrypted using Android Keystore AES-GCM. Linux rootfs archives are checked against Ubuntu's published SHA-256 manifest before extraction. Rootfs extraction rejects paths that escape the install directory.
