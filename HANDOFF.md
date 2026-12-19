# Kasrazen handoff

State as of 2026-12-19. Latest release: **v0.5.1** (versionCode 15), commit `916d8c5` on `main`, published as a GitHub prerelease. Working tree clean.

## What it is

A free Android app (Kotlin, Jetpack Compose, Material 3) for bodyweight training plus Indian-first food logging. The repo is **public** (MIT code; the dish model and food data keep their own terms, see `NOTICE.md`). Product truth lives in `PRODUCT.md`, the design system in `DESIGN.md`, privacy in `PRIVACY.md`.

| Path | What |
|---|---|
| `app/` | The Android app. Screens in `feature/`, shared components in `ui/kit/`, tokens in `ui/theme/` |
| `engine/` | Training engine: placement, progression, balancing, rank/XP, eligibility (pure Kotlin, JVM tests) |
| `fuel/` | Food maths, Gemini client, "what's wrong" parser (pure Kotlin, JVM tests) |
| `figure/` | The 3D exercise figure |
| `ml-pipeline/` | Food database, dish recognizer, photo router: data, training, export (own README) |
| `supabase/schema.sql` | Opt-in beta sharing schema (insert-only) |

## Build, test, ship

Android Studio is no longer on the Mac. Use Homebrew's JDK:

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
./gradlew :engine:test :fuel:test :app:assembleRelease
```

- With a wrong `JAVA_HOME` gradle fails instantly, and a quiet `| grep "^e:"` check prints nothing, which looks like a clean compile. Confirm with "BUILD SUCCESSFUL" or the APK's timestamp.
- Python tests: `cd ml-pipeline && .venv/bin/python -I -m pytest -q tests`.
- Release flow: bump `versionCode`/`versionName` in `app/build.gradle.kts`, build, grep the dex for the Gemini key from `local.properties` (must not be there), copy to `build-apk/kasrazen-test.apk`, commit, push, `gh release create vX.Y.Z build-apk/kasrazen-test.apk --prerelease`.
- The repo is public: scan staged diffs for keys before every push, and never commit third-party artwork without a licence.

`local.properties` (git-ignored) holds `GEMINI_API_KEY` (debug builds only), `SUPABASE_URL` and `SUPABASE_KEY` (the publishable key). Release signing reads `keystore.properties` if present; today releases are signed with the debug key.

## Emulator

AVD `school_phone` (Android 16, 4 GB, arm64; `kernel.parameters = arm64.nosve`). Boot with `emulator -avd school_phone -no-snapshot-save -no-boot-anim -gpu auto -memory 4096 -cores 4`. Use `adb shell am instrument` for on-device tests, never `connectedAndroidTest`. Its app data is test data and was reset several times.

## Recent work (v0.4 to v0.5.1)

- **Onboarding:** Gemini key step (Get a free key, Paste, Save tests it; skippable), opt-in sharing step ("Don't share" preselected), placement by tapping the hardest of five pictured steps per movement (no max tests).
- **Beta sharing:** opt-in, anonymous, Supabase. Photos shrunk and EXIF-stripped, readings, fixes, crashes, usage counts; private outbox uploaded by WorkManager; turning it off empties the outbox. Retrain with `dataset/fetch_dish_data.py shared` (needs `SUPABASE_SERVICE_KEY` in the shell only).
- **Equipment types:** doorway vs fixed pull-up bar, straps vs gymnastic rings (`engine/.../model/EquipFit.kt` adds the sturdier requirement at catalog load; 48 of 76 bar moves are fixed-bar only). Old profiles were migrated to the full kind (`Saved.gearTypes`).
- **"Can't do it here"** in workouts: `Kasrazen.swapFor` picks a same-level variation, never a big jump (`SwapTest`).
- **Redesign:** Impeccable "gate signs" direction, lightened after user feedback. Material 3 structure (white bottom nav with a yellow pill), Geist type, one yellow accent per screen, borderless white cards, System/Light/Dark picker. Finish review applied; `DESIGN.md` + `.impeccable/design.json` record it. Direction contract: `.impeccable/surfaces/app-src-main-kotlin-app-kasrazen-feature.md`.
- **Size:** APK about 22 MB (dish model shipped as weight-only INT8; barcode and OCR from Play services).

## Open items

- **Release signing:** create a real keystore (command in README) before any Play Store upload; testers will need to uninstall once when it changes.
- **Retraining:** when shared plates accumulate, pull and retrain (see `ml-pipeline/README.md`, "Retraining from shared plates").
- **Supabase test rows:** rows with install ID `00000000-…` and photo `setup-test.jpg` in the `plates` bucket can be deleted.
- **Design ceiling (optional):** the reviewer suggested an arrow-in-a-black-square for "Then straight into" and pictogram tiles for categories; not built.
- **Dish recognizer:** still weak on mixed home plates (Phase 2 plan: segmentation + per-crop matching). Gemini with the user's key is the accurate path today.
- **Impeccable:** a newer version (v4.13.8) was available; update with `npx impeccable update` if wanted.
