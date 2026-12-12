# Cart Scan

Scan a supermarket shelf label, check the recognized name and euro price, and
add it to a running cart. The app reads Greek and English on-device and does
not need internet access. You can also add items manually, edit or delete them,
and change quantities. The cart is saved on the device between visits.

Place a single label inside the camera frame, including the product name and
total item price. Use the flashlight if needed. Always check the result before
adding it: shelf labels vary and OCR can misread small, blurry, or damaged text.

## Build locally

Use Java 17 and install Android SDK Platform 35 and Build Tools 35.0.0. Point
`ANDROID_HOME` at your SDK (or set `sdk.dir` in `local.properties`), then run:

```sh
./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. The bundled
[Tesseract models](https://github.com/tesseract-ocr/tessdata_fast/tree/87416418657359cb625c412a48b6e1d6d41c29bd)
are distributed under Apache License 2.0.

## Signed GitHub releases

In the repository's **Settings → Secrets and variables → Actions**, set these
four repository secrets:

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded release keystore file |
| `ANDROID_KEYSTORE_PASSWORD` | Password for the keystore |
| `ANDROID_KEY_ALIAS` | Alias of the signing key |
| `ANDROID_KEY_PASSWORD` | Password for the signing key |

Keep the keystore private and reuse the same signing key for upgrades. Run
**Build release APK** from the **Actions** tab, with an optional version
(without `v`), release notes, and prerelease flag. The workflow runs the unit
tests and publishes the signed APK and its SHA-256 checksum to GitHub Releases.
