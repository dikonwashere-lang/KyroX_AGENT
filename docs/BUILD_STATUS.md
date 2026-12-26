# Build status

The GitHub Actions workflow at `.github/workflows/android-apk.yml` is the canonical build path.

It runs on pushes to `main`, pull requests, and manual workflow dispatch. Successful runs publish:
- Debug APK
- Complete source ZIP for the commit
- SHA-256 checksums

A successful source commit is not evidence of a successful APK build. Check the Actions run and its uploaded artifacts before installing or distributing a build.

## Automatic GitHub Releases

A successful push build on `main` creates a versioned release tag (`v0.1.<run number>`) and uploads:
- `KyroX_AGENT-debug.apk`
- `KyroX_AGENT-source.zip`
- `SHA256SUMS.txt`

The release is marked latest. Pull-request builds and failed builds do not publish releases. Users can install directly from the repository Releases page without opening Actions artifacts.
