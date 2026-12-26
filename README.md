# KyroX Agent

Native Kotlin Android app for a personal multi-agent AI workforce.

## Current implementation

- Native Android application (Kotlin, minSdk 26).
- OpenRouter Chat Completions integration.
- Android Keystore AES-GCM encryption for saved API key slots.
- Supervisor planning, four parallel specialist work packages, and final Supervisor synthesis.
- Live agent activity feed with tool requests, shell command output/exit codes, and file create/edit events.
- App-private shared task workspace with path traversal protection and bounded file reads/writes.
- Optional full Termux shell bridge using Termux RUN_COMMAND, with command output and exit-code callbacks. Runs as the normal Termux app user, never Android root. Restricted Android shell remains the default until explicitly enabled.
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

## Termux shell setup\n\n1. Install the official Termux app (version 0.109 or newer recommended).\n2. In Termux, create the workspace: `mkdir -p ~/kyrox-workspace`.\n3. Add `allow-external-apps = true` to `~/.termux/termux.properties`, then restart Termux.\n4. In Android Settings → Apps → KyroX Agent → Permissions, grant “Run commands in Termux environment”.\n5. In KyroX Agent → Terminal, enable “full Termux shell for all agents”.\n\nCommands execute through Termux bash in `~/kyrox-workspace`; Python, pip, Git, Node.js and other packages are available if installed in Termux. This is the regular Termux Linux user, not Android root. The app-private Files tab and its file tools are still a separate workspace in this build; shell-created Termux files are not automatically mirrored there.\n\n## Current scope and limitations

This is the first compilable app foundation, not yet the complete acceptance scope in the product specification. The following remain to be implemented and verified in later iterations:

- Downloadable, checksum-verified Linux rootfs and isolated proot runtime.
- Full Termux/proot managed Linux shell with broader process control and enforceable resource limits (the current build only has a restricted Android command runner).
- In-app browser with scoped automation and configured search integration.
- Durable Room/database-backed runs, task history, event log, pause/resume, cancellation, and background WorkManager execution.
- Per-agent model/key mapping UI, usage budgets, streaming, fallback routing, and full settings center.
- QA execution against real shell/browser tools and broader automated/device tests.

The specialists can now call a limited set of real file and command tools inside the app-private `files/kyrox-workspace` directory. The activity feed reports actual tool requests, command output and exit codes, and file create/edit summaries. This is not yet a Termux/proot Linux distribution: Android does not include general development runtimes such as Python, Node.js, Git or Gradle by default, and the restricted command set cannot build arbitrary projects. Browser automation, full Linux rootfs, richer diff review, deletion approvals, persistent run history, and background execution remain unimplemented.

## Security

Keys are encrypted at rest using AES-GCM and an Android Keystore-managed key. Network calls use HTTPS. This initial build does not yet implement app lock, diagnostic export, or granular per-agent capability permissions.


## Download the app

Open the repository's [Releases](https://github.com/dikonwashere-lang/KyroX_AGENT/releases) page and download **KyroX_AGENT-debug.apk** from the latest successful release. Pull-request builds do not publish releases; only successful builds from pushes to `main` do. The release also includes the exact source ZIP and SHA-256 checksum file for reproducibility.


## Phone storage and Termux integration

KyroX can operate on a folder explicitly granted through Android's Storage Access Framework. To make the Files tab, agent file tools, and Termux shell work on the same project:

1. Install the official Termux app and open it once.
2. In Termux, run `termux-setup-storage` and approve Android's storage permission.
3. Run `mkdir -p ~/storage/shared/KyroX`.
4. In KyroX, open **Files → Connect phone folder** and select **Internal storage/KyroX**.
5. Open **Terminal**, enable the Termux shell, and follow the one-time RUN_COMMAND permission instructions. In Termux's `~/.termux/termux.properties`, set `allow-external-apps = true`, then restart Termux.

When connected, KyroX file tools use the selected folder through Android's document provider, while shell commands execute as the normal Termux user in `~/storage/shared/KyroX`. Select that exact folder to keep both views synchronized. KyroX does not gain Android root, access to other apps' private data, or permission to bypass Android storage controls. Termux packages and commands are available subject to Termux's own app permissions and Android restrictions.

## Agent web search

All five agents can call the built-in `web_search` tool. It uses DuckDuckGo's HTML search endpoint and returns result titles, URLs, and snippets without requiring a separate search API key. Search availability and result quality depend on the provider and network; results are not equivalent to opening and verifying every source page.
