# Google Play release notes

## Building
`cd code && sh ./gradlew :app:bundleRelease` (needs a full JDK 17 or later). The result is
`code/app/build/outputs/bundle/release/app-release.aab`. It's signed with the key described in
`~/Android/sudoku-solver-upload.properties` (or the file in `SUDOKU_UPLOAD_KEY_PROPERTIES`).
Increase `versionCode` in `code/app/build.gradle` for each upload.

## Store listing
* **App name:** Sudoku Solver
* **Short description:** Solve Sudoku puzzles: type them in, load a file, or scan them with the camera
* **Category:** Tools (App)
* **Privacy policy:** https://github.com/EricOulashin/android_sudoku_solver/blob/main/PRIVACY_POLICY.md
* **Graphics:** `icon-512.png`, `feature-graphic-1024x500.png`, `screenshot-*.png`

**Full description:**

Stuck on a Sudoku puzzle? Enter it, tap Solve, and see the solution.

* Type the numbers directly into the grid
* Scan a printed puzzle with the camera; the numbers are read on your device
* Load puzzles from text files
* If a puzzle has more than one solution, step through them (up to 1000)

There are no ads and no accounts. The camera is optional and is used only for scanning.

Scanning isn't perfect, so compare the numbers with your puzzle before solving it.

## App content answers in Play Console
Check these yourself, as the developer is responsible for the answers.
* **Ads:** No
* **App access:** All functionality is available without special access
* **Target audience:** 13 and over (choosing younger ages adds the Families policy requirements)
* **Content rating:** Utility; no to violence, sexual content, gambling, user interaction, etc.
* **News / health / financial / government app:** No
* **Data safety** (because of Google ML Kit; see
  https://developers.google.com/ml-kit/android-data-disclosure):
  * Collects data: Yes. Encrypted in transit: Yes. Accounts: none.
  * App info and performance > Diagnostics (and Other app performance data): collected, not shared,
    required; purpose: Analytics
  * Device or other IDs: collected (per-installation identifier), not shared, required; purpose: Analytics
  * Photos: not collected, as they are processed only on the device
