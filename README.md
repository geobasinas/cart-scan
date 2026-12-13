# Cart Scan

Scan supermarket shelf labels back-to-back while the app reads them in the
background and adds them to a running cart. By default, the app reads Greek
and English on-device without internet access. You can also add items manually, edit or delete them,
and change quantities. The cart is saved on the device between visits.

Place a single label inside the camera frame, including the product name and
total item price. Use the flashlight if needed. You can return to the cart
while scans finish. Check the results in the cart: OCR can misread small,
blurry, or damaged text. If no price could be read, tap the item's
**Tap to fix price** badge to fill it in. An unpriced scan does not increase
the cart total. Pending scans are held in memory and are not restored if
the app is closed.

## Optional Groq cleanup

Open **Settings**, enable **Groq AI Cleanup**, and paste your own Groq API key.
The default model is `qwen/qwen3.8-27b`. Enable **Send cropped label photo** to
have Groq read the photo directly, with local OCR text as a hint even when it's
wrong or empty. Photo sharing is off by default; otherwise Groq receives only
OCR text. The app uses the structured name and price before adding the item.
A missing price is flagged for review.
If Groq is unavailable or the response is invalid, the on-device result is
used. Groq access and quotas depend on your account.

## Build locally

Use Java 17 and install Android SDK Platform 35 and Build Tools 35.0.0. Point
`ANDROID_HOME` at your SDK (or set `sdk.dir` in `local.properties`), then run:

```sh
./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. The bundled
[Tesseract models](https://github.com/tesseract-ocr/tessdata_fast/tree/87416418657359cb625c412a48b6e1d6d41c29bd)
are distributed under Apache License 2.0. For difficult labels, Cart Scan can
also run PaddleOCR offline, using the official
[PP-OCRv5 mobile detector](https://huggingface.co/PaddlePaddle/PP-OCRv5_mobile_det_onnx/tree/e6f4fa85f00e168c862bc462aebca69eef9b3d3d)
and [Greek mobile recognizer](https://huggingface.co/PaddlePaddle/el_PP-OCRv5_mobile_rec_onnx/tree/8152b89d2ee0e1d4c92decab75fe75e5e3d836b6),
also licensed under Apache 2.0. The two neural models total 12.6 MB before
compression and are included in the APK; no separate download is needed.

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
