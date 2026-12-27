# Releasing

Releases must always be signed with the same key, or updates won't install. Never commit the key.

Add these under *Settings > Secrets and variables > Actions*:

| Secret | Value |
|---|---|
| `WAYSIDE_KEYSTORE_B64` | the keystore file as base64 |
| `WAYSIDE_KEYSTORE_PASSWORD` | the keystore password |
| `WAYSIDE_KEY_ALIAS` | the key alias |
| `WAYSIDE_KEY_PASSWORD` | the key password |

For each release:

1. Raise `versionCode` by 1 and set `versionName` in `app/build.gradle.kts`.
2. Tag the commit `wayside-` plus the version, for example `wayside-1.0.0`, and push the tag.
3. GitHub Actions builds, tests and publishes the APK. Versions with `-beta` are published as pre-releases.
