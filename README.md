# KyroX Agent

Native Kotlin Android app for a personal multi-agent AI workforce.

## Current implementation

- Native Android application (Kotlin, minSdk 26).
- OpenRouter Chat Completions integration.
- Android Keystore AES-GCM encryption for saved API key slots.
- Supervisor planning, specialist work packages, and final Supervisor synthesis.
- Configurable OpenRouter model ID (default candidate: `nvidia/nemotron-3-super-120b-a12b`).
- GitHub Actions workflow builds a debug APK and a ZIP containing the complete committed source.

## Build

The repository workflow runs on pushes to `main`, pull requests, and manual dispatch:

1. Installs JDK 17 and Android SDK platform 35.
2. Runs `testDebugUnitTest`.
3. Runs `assembleDebug`.
4. Publishes `KyroX_AGENT-debug.apk`, `KyroX_AGENT-source.zip`, and SHA-256 checksums as a workflow artifact.

For a local build with Gradle 8.9 and Android SDK 35:

```bash
gradle testDebugUnitTest
gradle assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Setup

1. Install the APK.
2. Create an OpenRouter API key.
3. Enter it in key slot 1. Optionally add a separate key in slot 2 for specialist agents.
4. Save the keys. They are encrypted using an AES key held by Android Keystore.
5. Enter a task and start the workforce.

The app never includes API credentials in source code. Do not commit keys or share build logs containing secrets.

## Model selection

Default candidate: `nvidia/nemotron-3-super-120b-a12b`. Availability, pricing, rate limits, and context limits are controlled by OpenRouter and the selected provider. Choose another model ID in the app if your account cannot access this model.

## Current scope and limitations

This is the first compilable app foundation, not yet the complete acceptance scope in the product specification. The following remain to be implemented and verified in later iterations:

- Downloadable, checksum-verified Linux rootfs and isolated proot runtime.
- Managed shell with process control, filesystem boundaries, and resource limits.
- In-app browser with scoped automation and configured search integration.
- Durable Room/database-backed runs, task history, event log, pause/resume, cancellation, and background WorkManager execution.
- Per-agent model/key mapping UI, usage budgets, streaming, fallback routing, and full settings center.
- QA execution against real shell/browser tools and broader automated/device tests.

The current specialist workers return model-generated reports; they do not yet receive local shell/browser tools and therefore must not be treated as having executed builds or tests.

## Security

Keys are encrypted at rest using AES-GCM and an Android Keystore-managed key. Network calls use HTTPS. This initial build does not yet implement app lock, diagnostic export, or granular per-agent capability permissions.
