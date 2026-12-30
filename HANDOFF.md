# Kasrazen handoff

State as of 2026-12-30. This replaces the handoff of 2026-12-19, which is kept in full [at the end](#the-first-handoff-2026-12-19).

## Where things stand

- **Released:** v0.5.1 (versionCode 15) on `main`, a GitHub prerelease. Nothing after it has been released or pushed.
- **This branch, `athlete-and-system-ui`:** two rounds of work on top of v0.5.1, in one commit because they touch the same files.
  1. The previous developer's "System" redesign, new athlete meshes and production-readiness audit. It was left uncommitted and is not finished.
  2. Fixes to the workout logic, and the live 3D athlete for every exercise and body.
- **Version not bumped:** `app/build.gradle.kts` still says 0.5.1 (15). Bump it before releasing.
- **Test build:** `build-apk/kasrazen-test-fixes.apk` (git-ignored, about 27 MB) is this branch's release build. `build-apk/kasrazen-test.apk` is the old v0.5.1.
- **New look, approved 2026-12-30:** [DESIGN.md](DESIGN.md) describes it and `docs/ui-prototype/final.html` shows every screen. Home, Choose and the ring button are built; Workout, Run, Food and You are not. A picked run or swim still uses the old workout screens. Until they move, those screens keep the System look.
- **One day is one workout:** stopping early keeps the ring, and starting again the same day carries on at the next set (`data/TodayWork.kt`). Sore, OK and Fresh change the number of sets (`engine/schedule/Readiness.kt`). Fewer sets than usual, all on target, is neither a hit nor a miss.
- **SDK path:** if `sdk.dir` in `local.properties` doesn't exist, set `ANDROID_HOME=$PWD/build/android-toolchain`.

Checked on 2026-12-30: 133 JVM tests pass (engine 53, fuel 52, figure 15, app 13), release lint has 0 errors and 23 warnings, and debug and release builds ran on an Android emulator with no crashes. **Not checked:** a real phone, frame rate, exercise form (no coach has reviewed it), and in this round photo scanning, Gemini, Supabase and TalkBack.

## What the app is

A free Android app (Kotlin, Jetpack Compose) for bodyweight training and Indian-first food logging, for beginners at home. 543 exercises in 68 progressions, each progressing on its own. No accounts.

Read in this order: [PRODUCT.md](PRODUCT.md) (who it's for, principles; its version and size figures are old), [DESIGN.md](DESIGN.md) (the new look and which screens have it), [README.md](README.md) (install, build, credits), [PRIVACY.md](PRIVACY.md), [NOTICE.md](NOTICE.md) (licences).

| Path | What |
|---|---|
| `app/` | The Android app. `feature/` screens, `ui/kit/` components, `ui/theme/` tokens, `data/` storage |
| `engine/` | Training: placement, progression, scheduling, balance, eligibility, rank and XP (pure Kotlin) |
| `fuel/` | Food maths, Gemini client, "What's wrong?" parser (pure Kotlin) |
| `figure/` | The exercise demos: poses, body shape, skinning, equipment (pure Kotlin) |
| `tools/catalog/` | Source and build script of the exercise catalog |
| `tools/motion/` | Athlete mesh export, clip renders and the surface check ([README](tools/motion/README.md)) |
| `ml-pipeline/` | Food database, dish recognizer, photo router ([README](ml-pipeline/README.md)) |
| `supabase/schema.sql` | Opt-in beta sharing, insert-only |
| `docs/production-readiness/` | Audit and launch plan of 2026-12-19, with evidence and Blender sources |

## History, start to finish

| When | Version | What |
|---|---|---|
| 5 Dec | v0.1 | Adaptive bodyweight app, Fuel module and ML pipeline |
| 5–6 Dec | v0.2 | Photo router (MobileNetV3). Gemma on the phone read plates, but took 10–27 s a photo |
| 6 Dec | v0.3 | Gemma removed. Instant dish recognizer, typed fixes that it learns from, optional Gemini with the user's own key. Text cut down across the app |
| 7 Dec | v0.4 | Beta: key step in onboarding, opt-in anonymous sharing through Supabase, APK down to 22 MB |
| 12 Dec | v0.5, v0.5.1 | Material 3 redesign (yellow accent), placement by tapping pictured steps, equipment types, public repo under MIT |
| 19 Dec | not released | First handoff. Then the production-readiness audit, the "System" redesign and the new athlete meshes |
| to 30 Dec | this branch | Critique of the whole app, then workout logic, code and 3D athlete fixes |

## What this branch changes

### Look (previous developer, unfinished)

Dark "System" theme with quest windows, a rank crest and new names: tabs are **Quests, Fuel, Status, Player**. Fonts are Cinzel, Rajdhani and Geist, and new installs start in dark mode. Main files: `ui/kit/SystemWindow.kt`, `Quest.kt`, `Crest.kt`, `feature/main/SystemNavigation.kt`. It replaces the yellow Material look described in the first handoff.

### Workout logic

- **Pain:** the first report lowers the next targets and stops any step up. The second swaps to something no harder (`Progression.kt`).
- **"Can't do it here":** picks the closest move that's no harder; only if there is none, the smallest step up, at most one level. It has an Undo, and Player has an "Allow again" list (`Kasrazen.swapFor`, `AppModel.cantDoHere`).
- **History:** each set stays with the exercise it was done on, even after a swap (`LoggedSet`).
- **Interrupted workouts:** a `SessionDraft` is saved after every change. The app resumes at the same set; after 4 hours away it files what was logged instead.
- **Saving:** finishing a workout can't be counted twice (`Saved.unfiled`, `Store.settle`). An unreadable state file is kept as `state.json.bad`.
- **Start over:** old sessions keep their dates, and app settings and Fuel targets stay.
- **Warm-ups:** moves that load a sore joint are left out. Bodyline Drills is a timed hold. The screen stays on during a workout.

### The live 3D athlete

Every exercise is shown by an athlete shaped by the user's sex, age, height, weight, body fat and muscle, drawn with OpenGL ES 2.

| File in `figure/` | Job |
|---|---|
| `Variants.kt` | Demos by exercise ID. **Looked up first** |
| `Demos.kt` | Fallback: demo by progression and name |
| `Upper.kt`, `Lower.kt`, `Sport.kt`, `Build.kt` | The movement families and pose helpers |
| `Physique.kt`, `AthleteMesh.kt` | Body details to body shape, baked into the mesh |
| `Skin.kt`, `Hands.kt` | Fit that body to a pose: grips, planted feet, clearance from bars, boxes and itself |
| `AthleteBody.kt` | Bends the skin and lays the clothes on it |
| `PropMesh.kt` | Equipment |
| `StudioReady.kt` | **Generated.** Exercises allowed to use the athlete. Don't edit by hand |

On the app side, `feature/figure/` has `AthleteRenderer.kt` (OpenGL), `StudioView.kt`, `StudioStills.kt` (thumbnails) and `FigureView.kt` (chooses athlete, clip or outline). Phones that can't draw the athlete fall back to ten clips and an outline figure. `Body.weights` limits the weights offered at each height to what the athlete can show true to size.

**Result:** 543 of 543 exercises pass the surface check, as 501 different animations, on 17 bodies (9 male, 8 female, ages 11–92, 33–200 kg). The last complete run covered 497 animations. The shrimp squats, dragon presses and elevated pistol changed after it and were checked on all 17 bodies separately.

**Shared on purpose:** 22 groups use one animation because the movement is the same (3 km and 10 km runs) or the app's notes give no difference. The owner agreed to this on 2026-12-30, including Archer-In Row (as Archer Row) and Natural One-Leg Press (as Pistol Squat), whose real form nobody could find.

## Build and test

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
./gradlew test lintRelease assembleRelease
```

Look for "BUILD SUCCESSFUL": with a wrong `JAVA_HOME` Gradle stops at once, and a filtered log then looks clean. The Android SDK is in `build/android-toolchain`, so don't delete `build/`.

### Change or add a demo

1. Edit or add the exercise ID in `Variants.kt`.
2. Look at it and check it on a few bodies (needs Blender 5.3):

```bash
MOTIONS=pullup RATE=12 BODIES="$(tr '\n' ' ' < tools/motion/bodies.txt)" ./gradlew :figure:test --rerun --tests '*ExportPoseCheck*'
blender -b --factory-startup -P tools/motion/contacts.py
```

3. Run `tools/motion/ready.sh` (20–30 minutes). It checks everything on every body and rewrites `StudioReady.kt`. Don't edit `figure/` or the script while it runs.

The check measures surfaces, not coaching. It can't tell that a demo shows the wrong exercise: Dragon Press passed every run while showing a Dragon Flag. Always look at the result. Don't loosen the limits in `contacts.py` to get a pass.

### Change exercise names or tips

Edit `tools/catalog/src/*.json`, never `catalog.json` itself, then:

```bash
python3 -I tools/catalog/build.py tools/catalog app/src/main/assets/catalog.json
python3 -I tools/catalog/validate.py app/src/main/assets/catalog.json
```

### Release

Follow the release flow in the first handoff below. It is still right, except for the size (about 27 MB) and that this branch must be merged first.

## Open items

**Before any store release** (details in the [launch plan](docs/production-readiness/README.md); several of its blockers are fixed on this branch, listed above)
- Try this branch on a real phone: frame rate, heat, a full workout, updating from v0.5.1.
- Have a coach review the demos, tips and progression rules, high-risk skills first.
- Create a real signing key. Releases are still signed with the debug key, so testers must uninstall once when it changes.
- Settle the rights to the dish model: its training data allows non-commercial use only.
- Android backup is on (`allowBackup`) and its rules only exclude an old model folder. Decide what happens to health data and the Gemini key.
- Age limits: setup accepts 10 and Fuel targets 12, with a calorie deficit on offer.
- There is no CI.

**Training**
- Shoulder Band Work is in the general warm-up but lists no equipment, so people without a band get it.
- Human Flag and Monkey Bars only ask for a pull-up bar.

**UI and UX** (found in the critique of the redesign and left for the owner's design; recheck them first)
- The System theme reads as a Solo Leveling copy ("You've been invited to become a Player", "Rank assigned"), and everything glows, so nothing stands out. The owner had earlier ruled out that look.
- Setup is long: up to 13 steps, then 7 placement screens. Some placement pictures are hard to tell apart.
- Pressing Back during placement jumped to the Gemini key page and cleared the picks.
- Finishing a workout early needs a hold, while "Throw it away" is one tap.
- Rank and "78% to rank D" show before any training, and a level-up came after 2 of 18 sets.

**Carried over from the first handoff:** retraining from shared plates, the Supabase test rows, and weak results on mixed home plates.

## Working rules

- The repo is **public**. Scan staged changes for keys before every push. Never commit `local.properties`, keystores or APKs.
- The owner tests on their phone from `build-apk/`. Ask before committing, pushing or releasing.
- Report honestly: say what wasn't tested, and never call a check passed because its limits were changed.
- Rank comes from strength and XP from sessions. No penalties.
- The app stays free while the current dish model ships.

---

## The first handoff (2026-12-19)

Kept word for word as history. Out of date in it: the working tree, the Redesign and Size notes, and the design ceiling item, which describe the yellow Material look.

State as of 2026-12-19. Latest release: **v0.5.1** (versionCode 15), commit `916d8c5` on `main`, published as a GitHub prerelease. Working tree clean.

### What it is

A free Android app (Kotlin, Jetpack Compose, Material 3) for bodyweight training plus Indian-first food logging. The repo is **public** (MIT code; the dish model and food data keep their own terms, see `NOTICE.md`). Product truth lives in `PRODUCT.md`, the design system in `DESIGN.md`, privacy in `PRIVACY.md`.

| Path | What |
|---|---|
| `app/` | The Android app. Screens in `feature/`, shared components in `ui/kit/`, tokens in `ui/theme/` |
| `engine/` | Training engine: placement, progression, balancing, rank/XP, eligibility (pure Kotlin, JVM tests) |
| `fuel/` | Food maths, Gemini client, "what's wrong" parser (pure Kotlin, JVM tests) |
| `figure/` | The 3D exercise figure |
| `ml-pipeline/` | Food database, dish recognizer, photo router: data, training, export (own README) |
| `supabase/schema.sql` | Opt-in beta sharing schema (insert-only) |

### Build, test, ship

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

### Emulator

AVD `school_phone` (Android 16, 4 GB, arm64; `kernel.parameters = arm64.nosve`). Boot with `emulator -avd school_phone -no-snapshot-save -no-boot-anim -gpu auto -memory 4096 -cores 4`. Use `adb shell am instrument` for on-device tests, never `connectedAndroidTest`. Its app data is test data and was reset several times.

### Recent work (v0.4 to v0.5.1)

- **Onboarding:** Gemini key step (Get a free key, Paste, Save tests it; skippable), opt-in sharing step ("Don't share" preselected), placement by tapping the hardest of five pictured steps per movement (no max tests).
- **Beta sharing:** opt-in, anonymous, Supabase. Photos shrunk and EXIF-stripped, readings, fixes, crashes, usage counts; private outbox uploaded by WorkManager; turning it off empties the outbox. Retrain with `dataset/fetch_dish_data.py shared` (needs `SUPABASE_SERVICE_KEY` in the shell only).
- **Equipment types:** doorway vs fixed pull-up bar, straps vs gymnastic rings (`engine/.../model/EquipFit.kt` adds the sturdier requirement at catalog load; 48 of 76 bar moves are fixed-bar only). Old profiles were migrated to the full kind (`Saved.gearTypes`).
- **"Can't do it here"** in workouts: `Kasrazen.swapFor` picks a same-level variation, never a big jump (`SwapTest`).
- **Redesign:** Impeccable "gate signs" direction, lightened after user feedback. Material 3 structure (white bottom nav with a yellow pill), Geist type, one yellow accent per screen, borderless white cards, System/Light/Dark picker. Finish review applied; `DESIGN.md` + `.impeccable/design.json` record it. Direction contract: `.impeccable/surfaces/app-src-main-kotlin-app-kasrazen-feature.md`.
- **Size:** APK about 22 MB (dish model shipped as weight-only INT8; barcode and OCR from Play services).

### Open items

- **Release signing:** create a real keystore (command in README) before any Play Store upload; testers will need to uninstall once when it changes.
- **Retraining:** when shared plates accumulate, pull and retrain (see `ml-pipeline/README.md`, "Retraining from shared plates").
- **Supabase test rows:** rows with install ID `00000000-…` and photo `setup-test.jpg` in the `plates` bucket can be deleted.
- **Design ceiling (optional):** the reviewer suggested an arrow-in-a-black-square for "Then straight into" and pictogram tiles for categories; not built.
- **Dish recognizer:** still weak on mixed home plates (Phase 2 plan: segmentation + per-crop matching). Gemini with the user's key is the accurate path today.
- **Impeccable:** a newer version (v4.13.8) was available; update with `npx impeccable update` if wanted.
