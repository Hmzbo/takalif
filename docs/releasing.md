# Releasing

Takalif releases are signed Android APKs built by GitHub Actions and attached to
a GitHub release. Pushing a tag matching `vMAJOR.MINOR.PATCH` triggers
[`.github/workflows/release.yml`](../.github/workflows/release.yml), which:

1. checks that the four signing secrets are configured;
2. derives `versionName` and `versionCode` from the tag
   (`versionName = MAJOR.MINOR.PATCH`,
   `versionCode = MAJOR * 10000 + MINOR * 100 + PATCH`);
3. runs `./gradlew test assembleRelease --no-daemon`;
4. verifies the APK signature with `apksigner` and confirms the package is
   `app.takalif` with the tag's version;
5. creates the GitHub release named `Takalif vX.Y.Z` with the asset
   `takalif-vX.Y.Z.apk` and generated release notes.

Releases are tagged from a commit on `main`.

## One-time setup: signing keystore

Android only accepts an update signed with the same key as the installed app.
Generate the upload keystore once, keep it backed up somewhere safe, and never
commit it to the repository:

```bash
keytool -genkeypair -v \
  -keystore takalif-release.jks \
  -alias takalif \
  -keyalg RSA -keysize 4096 -validity 10000
```

`keytool` asks for a store password, a key password and a certificate name.
Base64-encode the keystore:

```bash
base64 -w 0 takalif-release.jks > takalif-release.b64  # Linux
base64 -i takalif-release.jks > takalif-release.b64    # macOS
```

Then add four repository secrets (Settings → Secrets and variables → Actions,
or `gh secret set`):

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | contents of `takalif-release.b64` (line breaks are fine) |
| `ANDROID_KEYSTORE_PASSWORD` | keystore password |
| `ANDROID_KEY_ALIAS` | key alias (`takalif` in the example) |
| `ANDROID_KEY_PASSWORD` | key password |

Using `gh`:

```bash
gh secret set ANDROID_KEYSTORE_BASE64 < takalif-release.b64
gh secret set ANDROID_KEYSTORE_PASSWORD
gh secret set ANDROID_KEY_ALIAS
gh secret set ANDROID_KEY_PASSWORD
```

The last three prompt for the value so it does not end up in shell history.
Delete the local `.b64` file afterwards.

If the keystore is lost, later releases are signed with a different key and
Android refuses to install them over the existing app; users would have to
export a backup, uninstall and reinstall. Keep more than one copy.

## Local release builds

Local builds read signing material from environment variables or an untracked
`packages/android/keystore.properties` file (environment variables win):

| Environment variable | `keystore.properties` key |
|---|---|
| `TAKALIF_KEYSTORE_PATH` | `storeFile` |
| `TAKALIF_KEYSTORE_PASSWORD` | `storePassword` |
| `TAKALIF_KEY_ALIAS` | `keyAlias` |
| `TAKALIF_KEY_PASSWORD` | `keyPassword` |

`storeFile` / `TAKALIF_KEYSTORE_PATH` may be absolute or relative to
`packages/android` (use forward slashes on Windows). A local
`packages/android/keystore.properties` looks like:

```properties
storeFile=/path/to/takalif-release.jks
storePassword=<keystore-password>
keyAlias=takalif
keyPassword=<key-password>
```

`*.jks`, `*.keystore` and `keystore.properties` are gitignored.

With credentials set, the release APK is signed and written to
`packages/android/app/build/outputs/apk/release/app-release.apk`:

```bash
cd packages/android
TAKALIF_VERSION_NAME=1.2.3 TAKALIF_VERSION_CODE=10203 ./gradlew assembleRelease
```

Without credentials the same task still runs but produces the unsigned
`app-release-unsigned.apk`; useful for checking R8 output, not for publishing.

`TAKALIF_VERSION_NAME` / `TAKALIF_VERSION_CODE` (or Gradle properties
`-PtakalifVersionName=...` / `-PtakalifVersionCode=...`) override the default
`versionName "1.0"` / `versionCode 1`.

## Cutting a release

1. Make sure `main` is green and contains everything for the release.
2. Choose a version greater than every published one; Android only accepts an
   APK as an update when `versionCode` increases. The frozen server-era `v0.1.0`
   release already exists, so the Android line starts at `v1.0.0` or higher.
3. Tag the commit on `main` and push the tag:

   ```bash
   git checkout main
   git pull --ff-only
   git tag -a v1.2.3 -m "Takalif 1.2.3"
   git push origin v1.2.3
   ```

4. Watch the **Release** workflow. It creates the GitHub release with
   `takalif-v1.2.3.apk` attached; the README's download link points at the latest
   release.

Do not move or reuse a published tag. If a release build fails before
publishing, fix the problem and push a new tag with a higher version rather than
replacing an APK users may already have installed.
