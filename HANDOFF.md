# Kasrazen handoff

State as of 2027-01-01. It covers both sessions: the app redesign and [the 3D athlete](#the-3d-session-30-december). The handoff of 2026-12-19 is kept in full [at the end](#the-first-handoff-2026-12-19).

## Where things stand

- **Released:** [v0.6.0](https://github.com/farhanakhtar0x66/kasrazen/releases/tag/v0.6.0) (versionCode 16), a GitHub prerelease, on 1 January 2027 at the owner's request, from commit `475584a`. The one before it is v0.5.1. No code has changed since, and there are no open issues or pull requests.
- **On `main`:** everything, pushed. `athlete-and-system-ui` was merged on 31 December 2026 at the owner's request (the local branch is fully merged and can be deleted), with the workout logic, the 3D athlete, every redesigned screen, run tracking, the speed fixes and the weight log. It also contains the previous developer's unfinished "System" redesign in its history; the current look has since replaced it.
- **Next version:** raise both numbers in `app/build.gradle.kts` (now 0.6.0 and 16) before the next release.
- **APK to test:** `build-apk/kasrazen-latest.apk` (1 January, about 27 MB) is the released v0.6.0, byte for byte the file on GitHub, and `kasrazen-test.apk` is the same file under its download name. `kasrazen-smooth.apk` is the same without the weight log. It is signed with the same debug key as the earlier test builds, so it installs over them. `kasrazen-final.apk`, `kasrazen-new-home.apk` and `kasrazen-test-fixes.apk` are older builds of 30 December.
- **Waiting for the owner:** try that APK on a phone, above all the friend's phone that was slow, and say what `Kinetic Studio/` is for.

**Don't use `git add -A`.** `Kinetic Studio/` is 2.2 GB of Blender work from a separate Codex session. It is untracked but not ignored, the app doesn't use it, and 11 of its files are over 100 MB, which GitHub refuses.

## What the owner asked for

- **Goal:** finish the remaining screens and make the UI clean and professional enough for the Play Store, as a rival to [Leap's Home Workout](https://play.google.com/store/apps/details?id=homeworkout.homeworkouts.noequipment), without changing much of the core built before the first handoff. The test: would someone pick this app over that one? The owner likes it but calls it inaccurate, so accuracy is where to win.
- **Style:** clean and ordered, consistent sizes, few words, one-thumb use. The Start ring is the one bold thing. Its mark at 80% is the goal; the rest is an extra push.
- **3D athlete:** accepted. Don't keep tuning it.
- **ElevenLabs:** the owner mentioned it is connected, with no instruction. Nothing was generated. On 30 December the account was on the free plan with 10,000 credits. Exercise names and tips are about 37,000 characters. Check the plan's rights to use the audio in an app before making any. The advice given was to keep the phone's own voice for this release.

## How the app works now

- **Look:** [DESIGN.md](DESIGN.md) describes it, and `docs/ui-prototype/final.html` is the approved reference. The "System" look, its three fonts and the tab bar are gone. Home leads to Food and You; Settings is under You.
- **Home and Choose:** the day ring, a pile of day cards and the rank panel, then a choice of the planned workout, a run, a swim or a rest.
- **Setup is shorter:** no name, reminder page or Gemini key (all in Settings now), and no placement for people who are brand new. Back goes one step and keeps answers (`OnboardingDraft.kt`: `flow`, `after`, `back`).
- **Workout:** the controls stay pinned on short screens and with large text; the middle scrolls (`Panel` in `Player.kt`). The voice switch sits on the athlete, and says so if the phone has no speech engine (`Voice.kt`).
- **Runs are measured:** `feature/run/`. `Track` (distance, jitter, splits) and `Intervals` (run and walk clock) are pure and tested; `RunService` is a location foreground service that runs only during an outdoor run. Play asks for a declaration for it.
- **Picking a run or swim** works without that path being on: progress waits in `ProgramState.parked`.
- **One day is one workout:** stopping early keeps the ring, and starting again the same day carries on at the next set (`data/TodayWork.kt`). Sore, OK and Fresh change the number of sets (`engine/schedule/Readiness.kt`). Fewer sets than usual, all on target, is neither a hit nor a miss.
- **You:** a rank bar for each body area and a calendar of training days (`Month.kt`).
- **Weight log:** You has Weigh in, a trend line and three months of weigh-ins (`data/Weight.kt`, `feature/you/WeightLog.kt`). It was added on 31 December to close a gap with Leap, without waiting for the owner's answer; it can be removed by taking out those two files and what calls them. The newest weigh-in is the weight used by the athlete and the food targets, and a weight changed in Setup or Targets counts as one.
- **System:** portrait only, a new icon, and cloud backup only when it is encrypted. The Gemini key and sharing ID are never backed up.

## The slow phone (31 December)

A friend of the owner saw low frame rates and minor graphical glitches. The phone's model, the build and the screens aren't known, so the fixes go after the likely causes. **Nobody has confirmed them on that phone yet.**

| Likely cause | Now |
|---|---|
| Every picture bent about 10,000 skin points on the processor, and did it again on every loop | Each loop is worked out once at 11 or so moments a second, kept on the graphics chip, and blended there (`figure/Steps.kt`, `feature/figure/Loop.kt`) |
| Live blur on the card pile and on moving cards | No blur. The cards look crisp instead |
| 120 Hz screens drew the athlete 120 times a second | Every other picture is skipped |
| Rings in the dark background, a seam under the header, empty surface before the first picture | A little noise in the shader, matched colours, and the view stays hidden until it has a picture |
| App code ran uncompiled at first | `app/src/main/baseline-prof.txt` asks the phone to compile it ahead |

In the emulator the athlete's thread went from 131 to about 30 ms of processor time a second. With the emulator's processor held back, measured twice on Home:

| Processor left for the app | Before | Now |
|---|---|---|
| All of it | 60 pictures a second | 60 |
| About 12% of each core | 59 | 60 |
| About 5% of each core | 36–37 | 50–54 |

That slows the processor only. A weak graphics chip can't be imitated this way.

 All 543 demos were drawn both ways and compared: the largest difference was 1,117 of 230,400 pixels, on Jogging. `StepsTest` guards the accuracy. If a demo changes, nothing needs doing: the loop is worked out on the phone.

If it is still slow there, ask for the model and a recording first. The next things to try are a smaller picture (`920f` in `StudioView.kt`) and less smoothing of edges (4 samples in the same file).

## What was checked

| Build | Checked in the emulator, with no crashes |
|---|---|
| `kasrazen-latest.apk`, 1 January | New rank panel on Home: light, dark, double-size text, a 360 × 640 screen |
| The build before it, 31 December | Weigh in, trend and chart in dark mode, food targets following a weigh-in, Home |
| `kasrazen-smooth.apk`, before the weight log | Home, You, two exercise pages, the rank sheet |
| Updating v0.5.1 to it | Name, rank, moves, the day's workout and logged food all kept; the saved file was unchanged after the update |
| Builds made minutes before it, same day | One whole workout to the summary (updated part-way through), Settings, Food, food targets, swiping the cards, opening the app 8 times in a row |
| Earlier builds, 30 December | First setup, an outdoor run with simulated GPS and the screen off, reading a sample plate photo, dark mode, large text, short screens |

185 JVM tests pass and release lint has 0 errors and 24 warnings, both on the final code. The Gemini key is not in the APK.

**Not checked:** the speed fixes on any real phone, real GPS, the voice out loud (the emulator has no speech engine; only the switch and its error message were checked), Gemini, Supabase, TalkBack, and Android 11 or older. No coach has reviewed the exercises.

## Against Leap's Home Workout

Looked up on 31 December. Leap's app shows 4.9 stars from about 3.98 million reviews and over 100 million downloads. Its accuracy was **not** measured side by side: only its listing, one user review doubting its calorie figures, and the free part of a 2019 review were read.

- **Where Kasrazen should be more accurate:** targets follow what the user logged and how hard it felt, moves change one step at a time, pain lowers the work, the athlete has the user's own body, and food has Indian portions. It shows no calories burned, so it can't get them wrong.
- **Where Leap is ahead:** years of real users, reviews and languages. Kasrazen has had a few testers and no coach's review.

| In Leap's listing | Here |
|---|---|
| Warm-up and stretching routines | Warm-up only (off or on in Settings); no stretching after a workout |
| Records progress by itself | Yes, set by set, with a calendar |
| Weight chart | Yes, with a trend that evens out daily ups and downs |
| Reminders | Yes |
| Video and animation for each move | 3D athlete for all 543, and a YouTube button |
| Share with friends | No |
| Workouts by body part (abs, chest, legs, arms, butt) | No; the plan picks, and a run, swim or rest can be chosen |
| Not in its listing | Moves that adapt to each set, pain handling, food logging, run tracking |

## Was the core kept?

Compared with v0.5.1 (`916d8c5`), the state at the first handoff: no file or test was removed from `engine/`, `fuel/` or `data/`. They gained 285, 15 and 122 lines, and changed or lost 34, 2 and 6. New there: `Readiness.kt` and `TodayWork.kt`. The screens and `figure/` are what was rebuilt.

## What the app is

A free Android app (Kotlin, Jetpack Compose) for bodyweight training and Indian-first food logging, for beginners at home. 543 exercises in 68 progressions, each progressing on its own. No accounts.

Read in this order: [PRODUCT.md](PRODUCT.md) (who it's for, principles; its version and size figures are old), [DESIGN.md](DESIGN.md) (the look), [README.md](README.md) (install, build, credits), [PRIVACY.md](PRIVACY.md), [NOTICE.md](NOTICE.md) (licences).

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
| to 1 Jan | v0.6.0 | Critique of the whole app, then workout logic, code and 3D athlete fixes. The owner's sketch became an approved prototype, then every screen was rebuilt to it. A second session redid the 3D movements |

## What v0.6.0 changed since v0.5.1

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
| `Fixes.kt`, `Fixes01.kt` to `Fixes10.kt` | Corrected demos from the 30 Dec review. **Looked up first**; `Fixes.kt` also says which exercises share a demo |
| `Stride.kt` | Running, marching, skipping and bounding |
| `Variants.kt` | Demos by exercise ID, looked up next |
| `Demos.kt` | Fallback: demo by progression and name |
| `Upper.kt`, `Lower.kt`, `Sport.kt`, `Build.kt` | The movement families and pose helpers |
| `Physique.kt`, `AthleteMesh.kt` | Body details to body shape, baked into the mesh |
| `Skin.kt`, `Hands.kt` | Fit that body to a pose: grips, planted feet, clearance from bars, boxes and itself |
| `AthleteBody.kt` | Bends the skin and lays the clothes on it |
| `PropMesh.kt` | Equipment |
| `StudioReady.kt` | **Generated.** Exercises allowed to use the athlete. Don't edit by hand |

On the app side, `feature/figure/` has `AthleteRenderer.kt` (OpenGL), `Loop.kt` (the stored loop), `StudioView.kt`, `StudioStills.kt` (thumbnails) and `FigureView.kt` (chooses athlete, clip or outline). Phones that can't draw the athlete fall back to ten clips and an outline figure. `Body.weights` limits the weights offered at each height to what the athlete can show true to size.

**30 December 2026:** all animations were reviewed on 8 bodies and about 340 of 502 changed. The last complete surface check found 460 of 502 clean on all 17 bodies; the rest were small overlaps, mostly on the two 200 kg bodies. Most of those were then fixed and checked only on the bodies that failed, so a complete run is still due. The owner accepted the look and wants all 543 in 3D, so `StudioReady.kt` lists all of them: running `ready.sh` will drop any that still overlap. A review page with a before/after view is built in `build/athlete-viewer/` (git-ignored).

**Earlier result:** 543 of 543 exercises passed the surface check, as 501 different animations, on 17 bodies (9 male, 8 female, ages 11–92, 33–200 kg). The last complete run covered 497 animations. The shrimp squats, dragon presses and elevated pistol changed after it and were checked on all 17 bodies separately.

**Shared on purpose:** 22 groups use one animation because the movement is the same (3 km and 10 km runs) or the app's notes give no difference. The owner agreed to this on 2026-12-30, including Archer-In Row (as Archer Row) and Natural One-Leg Press (as Pistol Squat), whose real form nobody could find.

## The 3D session (30 December)

This is the content of [HANDOFF-3D.md](HANDOFF-3D.md), which the 3D session wrote on its own build. The code and the APK have changed since. "The other session" below means the app redesign.

### Where the 3D work stands

- All 543 exercises (502 different animations) use the 3D athlete. The owner has seen the movements, accepted them and asked for no more tuning.
- **APK:** `build-apk/kasrazen-final.apk`, version 0.6.0 (versionCode 16), release build, signed with the same key as `kasrazen-new-home.apk`. No code has changed since it was built.
- 176 tests, lint and the release build pass. In the emulator, Home, You, the Assisted Squat page and the top of the demo list worked, with no crashes. It has not been confirmed on a real phone.
- The 3D work was committed and merged with the app redesign on 31 December.

### What happened

1. The old movements looked robotic, running most of all. The clipping check had passed them, but it only finds body parts passing through each other. It says nothing about natural movement.
2. Other approaches were tried and rejected by the owner: a Blender rebuild, a stock animation pack, vector animations, and still pictures with video links.
3. A review website was built with every animation, body sliders, and Keep and Drop buttons.
4. Ten review agents went through 501 animations on 8 bodies: 158 fine, 327 changed, 16 with a fault in shared code. Every change was looked at before and after. One was rejected and later redone.
5. The shared faults were fixed in the engine (next section).
6. 13 exercises that were still wrong were fixed: forward roll, open turn, both cartwheels, arm circles, shoulder band work, switch-grip pull-up, one-arm knuckle negative, tuck one-leg Nordic, ring Pallof press, the two ring one-arm push-ups, and one-leg jump rope.
7. The full clipping check then found 460 of 502 animations clean on all 17 bodies. Most of the other 42 were fixed. The owner then said to stop and ship.

Exercises with a sudden jump (over 4 m/s of speed change between frames, average man, sampled 30 times a second) went from 101 to 39. That was measured before the last round of small fixes. Many of the 39 are real impacts, such as punches and landings.

### What changed in the code

All in `figure/src/main/kotlin/app/kasrazen/figure/`.

| File | Change |
|---|---|
| `Fixes.kt`, `Fixes01.kt` to `Fixes10.kt` | New. Corrected demos, looked up before `Variants.kt`. `Fixes.kt` also maps exercises that share a demo, such as `run_10k` to `run_3k` |
| `Stride.kt` | New. Running, marching, skipping and bounding |
| `Variants.kt` | `of()` asks `Fixes` first. The old lookup is now `base()` |
| `Hands.kt` | A grip keeps its thumb direction instead of flipping. Hands settle on bars and floors gradually |
| `Skin.kt` | Elbows move smoothly and ease into straight. The shoulder no longer flips overhead |
| `Motion.kt` | Feet turn with the shin. Three or more very short keys in a row count as movement, not as a reset that fades the figure out |
| `Rig.kt` | `Pose` gained `fingers` (where flat hands point) and `flat` (how much a hand rests on the floor) |
| `PropMesh.kt` | One ring for one-arm work, a ring on a strap, and a rope that can turn several times in a loop |

`StrideTest.kt` is new. It checks that strides don't jerk, sink into the floor or fade out.

`FigureView.kt` and `tools/catalog/` were changed by the other session.

### Known leftovers

Small overlaps seen in the last targeted checks:

| Exercise | Body |
|---|---|
| Pistol squat, weighted pistol squat | 200 kg man, 3 frames |
| Carioca | Muscular woman, 2 frames, 1 mm over the limit. Not rechecked on the 200 kg bodies after its last change |
| Straight-leg bounds | Muscular woman, 1 frame |
| Breaststroke, individual medley | Boy, arms 3 mm too close to the head |

- **No full check since the last fixes.** They were checked only on the bodies that failed or were likely to.
- **`StudioReady.kt` lists all 543 on purpose.** Running `tools/motion/ready.sh` rewrites it and drops any exercise that still overlaps, which then falls back to the outline figure. Restore the full list afterwards unless the owner decides otherwise.
- The open turn still has a quick hand movement as it leaves the wall.
- The upper back still looks slightly rounded in deep squats. That comes from the body mesh.

### 3D tools

These are in `build/`, which git ignores, so a clean build or a fresh clone won't have them.

| Path | Use |
|---|---|
| `build/athlete-viewer/index.html` | The review website. "Before" shows the old version |
| `build/athlete-viewer/` | Its source: a browser copy of the figure code. Edit there, then run `build/athlete-review/sync.sh` to **overwrite** the app's figure files |
| `build/athlete-review/build.sh <folder>` | Compiles that copy. Then `node pack.cjs` in `build/athlete-viewer` rebuilds the website |
| `build/athlete-review/quick.sh <ids> <bodies>` | Clipping check for a few exercises, about a minute |
| `build/athlete-viewer/snap.cjs`, `where.cjs` | Measure sudden jumps, and find where on the body they are |
| `tools/motion/ready.sh` | The full check on 17 bodies, 20 to 30 minutes. Don't edit `figure/` while it runs |

If you edit the app's figure files directly, copy the change to the browser copy too, or the next `sync.sh` will undo it. `AthleteBody.kt` differs between the two on purpose, and `sync.sh` skips it.

`build/athlete-review/a01` to `a10` are the agents' work folders (about 400 MB). Their approved work is already in the app.

## Build and test

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
./gradlew test lintRelease assembleRelease
```

Look for "BUILD SUCCESSFUL": with a wrong `JAVA_HOME` Gradle stops at once, and a filtered log then looks clean. The Android SDK is in `build/android-toolchain`, so don't delete `build/`. If `sdk.dir` in `local.properties` doesn't exist, set `ANDROID_HOME=$PWD/build/android-toolchain`.

### Emulator

`home_test` holds sample data only, now a new v0.5.1 user updated to 0.6.0. It was off on 31 December. Run only one copy at a time; `adb shell reboot -p` closes it cleanly.

```bash
export ANDROID_HOME=$PWD/build/android-toolchain ANDROID_AVD_HOME=$PWD/build/avd
$ANDROID_HOME/emulator/emulator -avd home_test -no-snapshot -no-boot-anim -gpu host -memory 4096 -cores 4 -camera-back imagefile:$PWD/app/src/androidTest/assets/foodtest/thali_3.jpg
```

The helper scripts from the redesign (sample data, screenshots, simulated GPS) were temporary and are gone.

### Change or add a demo

1. Edit or add the exercise ID in the `Fixes` files, which win over `Variants.kt`. Copy the change to the [browser copy](#3d-tools) too, or its next sync undoes it.
2. Look at it and check it on a few bodies (needs Blender 5.3):

```bash
MOTIONS=pullup RATE=12 BODIES="$(tr '\n' ' ' < tools/motion/bodies.txt)" ./gradlew :figure:test --rerun --tests '*ExportPoseCheck*'
blender -b --factory-startup -P tools/motion/contacts.py
```

3. Run `tools/motion/ready.sh` (20–30 minutes). It checks everything on every body and rewrites `StudioReady.kt`, dropping any exercise with a small overlap. The owner wants all 543 in 3D, so restore the full list afterwards. Don't edit `figure/` or the script while it runs.

The check measures surfaces, not coaching. It can't tell that a demo shows the wrong exercise: Dragon Press passed every run while showing a Dragon Flag. Always look at the result. Don't loosen the limits in `contacts.py` to get a pass.

### Change exercise names or tips

Edit `tools/catalog/src/*.json`, never `catalog.json` itself, then:

```bash
python3 -I tools/catalog/build.py tools/catalog app/src/main/assets/catalog.json
python3 -I tools/catalog/validate.py app/src/main/assets/catalog.json
```

### Release

Only when the owner asks.

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Run the build and test command above.
3. Check that the Gemini key from `local.properties` is not in the APK, without printing it.
4. Copy `app/build/outputs/apk/release/app-release.apk` to `build-apk/kasrazen-latest.apk` and `build-apk/kasrazen-test.apk`.
5. Scan the staged changes for keys, commit and push.
6. `gh release create vX.Y.Z build-apk/kasrazen-test.apk --prerelease`, with notes.

## Next steps

1. The owner and the friend with the slow phone try `kasrazen-latest.apk`: a full workout, running, squats and pull-ups at full speed, and whether the voice talks.
2. Fix what they report, then raise the version and release again.
3. Work through the store list below.

## Open items

**Before any store release** (details in the [launch plan](docs/production-readiness/README.md); several of its blockers were fixed in v0.6.0, listed above)
- Fill in Google's declaration for the location foreground service.
- Try v0.6.0 on a real phone: frame rate, heat, a full workout. Updating from v0.5.1 worked in the emulator.
- Have a coach review the demos, tips and progression rules, high-risk skills first.
- Create a real signing key. Releases are still signed with the debug key, so testers must uninstall once when it changes.
- Settle the rights to the dish model: its training data allows non-commercial use only.
- Age limits: the app accepts 13 and up. Since 31 December, losing fat isn't offered under 18 or to anyone underweight, and a cut never goes under resting needs or 1,200 kcal (`Targets.kt`). Decide whether 13 is the right minimum for the store.
- There is no CI.

**Training**
- Tips are shared by a whole ladder unless a step has its own (`cues` in `tools/catalog/src`). Vertical Row's were wrong and are fixed; nobody has read all 543.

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
