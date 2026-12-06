# PharmaStock

Android pharmacy inventory app. Camera OCR (ML Kit, on-device, offline) reads the active ingredient, company and expiry date from a drug box.

## Build
1. Install Android Studio (bundles SDK + JDK 17) and open this folder.
2. Let Gradle sync, then Run, or from CMD: `gradlew assembleDebug` (APK: `app/build/outputs/apk/debug/`).
3. Parser tests: `gradlew test`.
4. If the SDK is not found, create `local.properties` with `sdk.dir=C\:\\Users\\YOU\\AppData\\Local\\Android\\Sdk`.

## Use
- **Scan**: point at the box; tap a chip to correct the drug/company; **Use** opens a pre-filled form.
- **Batch rule**: same drug + company + expiry = one batch (adding stock increases quantity). Different company or expiry = separate batch.
- **+/-** change quantity (0 removes the batch). Tap a row to edit. Long-press rows to multi-select, then **Merge** (sums into the earliest expiry) or delete. The split icon moves units to a new batch with another company/expiry.
- **Export** (top right): Excel (.xlsx) or PDF via the share sheet.

Status: written without access to an Android SDK, so it has not been compiled yet; expect to fix small compile errors on first build.
