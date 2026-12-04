# KOF97 Android Touch

Native Android wrapper for a user-selected NES ROM, with fighting-game touch controls and editable combo macros.

## Build

GitHub Actions builds the debug APK on every push to `main`. Download the artifact named **KOF97-Touch-debug-apk** from the successful workflow run.

The Android source project is stored in `source-bundle.zip.b64`; the workflow decodes and builds it. The APK does not include any game ROM. Import a ROM you are legally entitled to use from the app.

## Controls

Directional movement, PUKUL A, SERANG B, SKILL 1, SKILL 2, LOMPAT, BLOCK, ULTIMATE, COIN, START, and a per-character combo profile editor.

Combo macros are starter patterns and must be tuned/verified in-game for each fighter.
