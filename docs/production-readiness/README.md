# Kasrazen · Production readiness

19 December 2026 · v0.5.1 (15) · Android · Proposed plan

**Keep the beta. Hold the public store launch.** The feature worth selling is that a beginner can get stronger at different speeds on different movements. Show that in the first workout and the next one. Keep the app free, offline-capable and small. Treat a Google Play launch for adults as the planning assumption, subject to product approval.

**First milestone** — A beginner with only a floor and a wall can start in under a minute, understand the first movement, log a set, get interrupted, resume and see what will change next time. This is an acceptance target, not a measured result.

## Updated direction · athlete and progression

[Try the 3D athlete](athlete/athlete.html) · [60 fps squat study](athlete/squat.mp4) · [Scoring and model specification](athlete/README.md)

**Make rank, XP and area scores central.** Use the athlete as the user's progress profile. Keep XP for consistency separate from strength progression. Appearance follows manual check-ins. Full Squat now uses one matte athlete at a time and a separate yellow and blue muscle atlas. The older concept below illustrates screen layout only.

![Squat movement study](athlete/depth.png)

## What a beginner sees now

| First open | Today | Active set |
|---|---|---|
| ![Intro with hold button](evidence/start.png) | ![Multiple competing priorities](evidence/today.png) | ![Target and figure occupying separate blocks](evidence/work.png) |

On the tested route there were **11 questions or settings screens, then 7 placement screens** before the plan reveal. The counter switched from [11 of 13](../../app/src/main/kotlin/app/kasrazen/feature/onboarding/Onboarding.kt#L246) to [1 of 7](evidence/newplacement.png). The user had to hold to begin, hold to leave the plan reveal and hold again to actually train.

The first session offered a rank of E, Level 1, 78% toward D and two muscles “behind” before any performance had been logged. Two notes said different exercises came first. The app has a useful explanation buried in there. It should say why this particular move was chosen, with the evidence available today.

## Proposed direction

[Archived layout study of first open, Today and set logging](concept.png)

[Full-size study](concept.png) · [Image generation prompt](concept-prompt.txt). Generated with the built-in image tool for art direction. This is neither a working screen nor a reviewed exercise demonstration. **Omit all invented angles and measurements.** Keep the existing tab order for the first prototype. Show the complete schedule, or an explicit remaining count. The sample rep change only belongs on a returning user's screen when supported by their log.

Make a single, recognizable athlete the visual link between the store listing, first open, placement, workout and progress. Use familiar home props and contact shadows so that a user can see where hands and feet go. Keep Geist, strong numbers and the yellow accent. Put the figure and the target on one continuous surface. Reserve the big countdown for rest. Use one short, coach-reviewed cue per phase. Never imply that the app measured the user's form.

| Surface | Change | Test of success |
|---|---|---|
| Welcome | One still or brief controlled motion, “Start where you are”, **Build my plan** and **Restore a backup**. Ordinary tap for routine actions. | A new user can explain the product. A returning tester can restore without completing setup. |
| Setup | Four short decisions covering goal and experience, available equipment, limitations, and time and frequency. Offer a conservative suggested plan or optional pictured calibration with “Not sure”. Keep advanced settings available. | One truthful progress count, saved answers, working Back. No required name, body data, [API key](evidence/gemini.png), reminders or beta survey before training. |
| Today | Lead with session length, movement, target and one reason. On day one, “We’ll use this set to find your starting point.” Later, show the actual previous and next targets. Offer “Adjust today” for time, gear and count. | The visible plan and explanation use the final scheduled items. Warm-up and paired sets are clear before starting. |
| Player | Show a larger demo, visible pause, replay, speed and angle controls. Give vertical drags to the page. Keep **Log set** and **Swap** visible. Offer “Today only” and “Always avoid” separately. | A user can log or change a movement with one hand. The [effort sheet](evidence/log.png) stays editable. Allow undo. |
| [Rest](evidence/rest.png) and [summary](evidence/summary.png) | Keep the countdown and next move. Lead the recap with work actually done and the next change. Mark partial sessions as partial. Show the XP earned, its breakdown and any promotion alongside that change. | Ending after one set never implies all four exercises were completed. One completed set cannot silently redefine a three-set prescription without an explicit rule. |
| [Path](evidence/path.png) | Show progression for one movement at a time, with the previous step, current target and unlock condition. Lead with the athlete, rank and XP. Make each area score open its contributing movements and next milestone. | A beginner can say what gets them from a wall push-up to an incline push-up. |
| [Fuel](evidence/fuel.png) | Prioritize “Log food”, recent meals and familiar portions such as one roti or one katori of dal. One target prompt. Spell out macros. Confirm estimates before logging. | Log a common meal offline, edit portions and undo. Test with no camera permission and no Play Services models. |
| [You](evidence/you.png) | Group training, reminders, appearance, history, privacy and data. Keep exclusions editable. | Backup, restore and sharing controls are discoverable. Truncated [session info](evidence/dark.png) and [food names](evidence/dark-fuel.png) wrap at larger text sizes. |

## Release blockers and acceptance tests

### 1 · Preserve the user's work

- **Reproduced on release.** Rotate at the first placement step and return to portrait. [The screen stays blank](evidence/return.png). The [step survives but the draft, tests and plan do not](../../app/src/main/kotlin/app/kasrazen/feature/onboarding/Onboarding.kt#L156). Save one versioned draft with step and selected IDs, reconstruct the engine and recover to the last valid step. Test rotation and process recreation at every step, including the reveal.
- **Reproduced on release.** Save the first set, go Home during rest, kill the background process with Android's activity manager, then reopen. A new process returned to [Today without a resume option](evidence/process.png). [SessionRun](../../app/src/main/kotlin/app/kasrazen/feature/session/SessionRun.kt) only lives in memory. Persist a draft after each change, including swaps, skipped items and timer state. Offer resume or discard. Handle reboot and expired rests. Make finish idempotent so a retry never duplicates history or XP.
- **Code finding.** [SessionRun.swap and results](../../app/src/main/kotlin/app/kasrazen/feature/session/SessionRun.kt#L97) keep sets by item index and emit the final exercise ID. Record the ID, units and target at set time. Test A → B after one set, repeated swaps, a timed replacement and no available replacement. The [current swap test](../../engine/src/test/kotlin/app/kasrazen/engine/SwapTest.kt) covers replacement difficulty only.
- **Code finding.** [Store](../../app/src/main/kotlin/app/kasrazen/data/AppContainer.kt#L130) treats unreadable state like a fresh install. State and history write separately, and [restore](../../app/src/main/kotlin/app/kasrazen/AppModel.kt#L195) applies Fuel separately. Validate format, sizes, IDs and ranges before replacing anything. Stage one recoverable transaction or journal. Test missing, corrupt, future-version and interrupted imports, disk full and an actual v0.5.1 round trip.

### 2 · Make every recommendation defensible

- My [floor-and-wall setup](evidence/you.png) produced [Shoulder Band Work](evidence/warmup.png), a towel door row and an incline surface. The [scheduler](../../engine/src/main/kotlin/app/kasrazen/engine/schedule/Scheduler.kt#L123) takes the first four general warm-ups without eligibility checks. The [catalog](../../app/src/main/assets/catalog.json) marks those three exercises as requiring no gear. Fix both layers. Model alternative equipment combinations, household supports and anchor requirements. Reconfirm legacy bar and ring assumptions. Test no gear, doorway, fixed bar, straps, rings, exclusions and each limitation across placement, warm-up, work, swaps and restored plans. Provide a useful empty state when nothing fits.
- Reconcile the cue, prop, metric and demo for every starter exercise. Bodyline Drills has a hold cue but defaults to 10 reps. Human Flag and Monkey Bars need more specific capabilities than a fixed pull-up bar. Require qualified review of the beginner set, high-risk skills, prerequisites and progression rules before automatic assignment. Hide unaudited skills from automatic plans.
- [The first pain report can still take the regular progression path](../../engine/src/main/kotlin/app/kasrazen/engine/progress/Progression.kt#L41). Stop the affected movement, suppress automatic increases and offer to finish or continue with unaffected work. Test pain on an otherwise successful set. Align wording with [Mayo Clinic guidance](https://www.mayoclinic.org/healthy-lifestyle/fitness/in-depth/strength-training/art-20046670).
- [Setup accepts age 10](../../app/src/main/kotlin/app/kasrazen/feature/onboarding/Onboarding.kt#L350), [Fuel accepts 12](../../app/src/main/kotlin/app/kasrazen/feature/fuel/TargetsSheet.kt#L71) and [the calculation](../../fuel/src/main/kotlin/app/kasrazen/fuel/Targets.kt) offers a fixed deficit. For v1, restrict automated nutrition goals to eligible adults and provide log-only mode for unknown or unsupported cases. Check imported profiles too. Have a dietitian review input bounds, goals and consistency between macros and energy before enabling them. [NIDDK's planner](https://www.niddk.nih.gov/health-information/weight-management/body-weight-planner) is an example of explicit scope limits.

### 3 · Decide what can ship in Fuel

Keep the Indian food database, one-tap staples, saved meals, corrections and manual search as the core. Treat each photo feature as independently removable. Verify database attribution and redistribution obligations before packaging.

- **On-device recognition.** [Khana](https://khana.omkarprabhu.in/) describes research and educational use. Free distribution alone does not establish permission for this use of the trained weights. Get a documented review or permission, retrain with cleared sources, or exclude the model from public builds. Review existing public artifacts too. The [pipeline notes](../../ml-pipeline/README.md#L72) distinguish single-food and synthetic tests from weak mixed-plate results. Benchmark real held-out home meals by household, food recall, incorrect additions, correction time and portion error using weighed samples. Only expand segmentation if it beats manual logging in user tests.
- **Cloud reading.** Leave consumer key entry out of public builds pending review of [Google's Gemini API terms](https://ai.google.dev/gemini-api/terms), including age, intended use, region, handling of free-tier inputs and reuse of outputs for training. A personal key does not settle those questions. If restored, disclose [correction text and current items](../../app/src/main/kotlin/app/kasrazen/feature/fuel/FuelModel.kt#L154) as well as photos, strip metadata, fail closed on decode errors and remove meal contents from release logs.
- **Privacy.** The [backup rules](../../app/src/main/res/xml/data_extraction_rules.xml) and [legacy rules](../../app/src/main/res/xml/backup_rules.xml) only exclude an old model directory. [Android Auto Backup](https://developer.android.com/identity/data/autobackup) can include private files, databases and preferences. Set explicit backup and transfer policies for health data, keys, photos, consent, ID and outbox. Test a second-device restore with sharing off. Make manual export contents and sensitivity clear.
- **Beta sharing.** Keep disabled in production until reviewed. Link a public policy in-app, define retention, replace public issue-based deletion with a private verified request, and keep deletion available after opt-out. Bound uploads, test access policies, clean up orphan photos, and cancel queued work on opt-out. [Flush](../../app/src/main/kotlin/app/kasrazen/data/share/Share.kt#L127) checks consent once at entry. Recheck before each upload and test revocation mid-batch. Use “optional sharing” since free text and photos may identify someone.

## Blender pilot

**Use Blender for authoring. Keep the Kotlin movement system as the starting point.** The existing [rig](../../figure/src/main/kotlin/app/kasrazen/figure/Rig.kt) already solves 3D poses in metres. [FigureView](../../app/src/main/kotlin/app/kasrazen/feature/figure/FigureView.kt) draws them as outlined segments, circles and polygons on Compose Canvas. This is why the character feels like a diagram. Simply attaching a nicer mesh would also preserve the current motion errors.

The fresh [60 fps scan](../../figure/src/test/kotlin/app/kasrazen/figure/JankScan.kt) flagged **158 of 543** demos. It found 140 with sudden jumps, 32 with floor penetration and 8 with loop seams, with overlap. These are review candidates. Fast moves can trigger false positives. Of the flagged IDs, 129 lack a linked video. Start with the Glute Bridge elbow reaching 11.9 cm below the floor, Wrist Prep and Bodyline Drills. Review contact sheets and real-time clips. Turn confirmed defects into regression tests and fail CI on new unreviewed issues.

1. **Prove the look with three poses.** Adapt the two faceless adult rigs with readable hands, feet, shoulder blades and hip line. Match the existing joint lengths and use a deforming mesh, a simple skeleton, limited materials, a soft floor shadow and clear support props. Review squat depth, incline hand contact and the bridge from side and three-quarter views. Check at thumbnail size, full screen and in dark mode.
2. **Prove motion on eight exercises.** Wall push-up, incline push-up, full squat, glute bridge, side plank, split squat, an approved row and a dead hang. These expose wall contact, loaded wrists, grounded feet, floor clipping, holds, asymmetry, grip and suspended weight. Export sampled joint transforms and props from Kotlin. Map axes, rest pose and bone roll in Blender, solve missing wrist and foot orientation, then hand-correct contact and timing. Key clips by stable exercise ID. Store cues, units, author, rights and review status beside each clip.
3. **Compare two delivery paths on the same device.** First test compressed Blender stills on Today and in lists, plus local looping video in the player with the existing rotatable view available. Then benchmark a shared skinned GLB and compact clips in a small Android renderer prototype for interactive viewing. Keep the existing viewer as fallback for reviewed moves. For a mismatched or generic animation, show reviewed cues or a verified video instead of claiming it demonstrates the exercise.
4. **Decide with measurements.** Proposed budgets on a physical 4 GB ARM64 phone are ≤30 MB initial per-device download, cold launch to usable Today under 2 seconds at p90 over 20 launches, first cached pose under 300 ms and sustained 60 fps for the demo during a 20-minute session. Capture memory, thermal behavior, missed frames and battery against v0.5.1. Compare equivalent delivery formats. Keep the starter pack offline. Choose video if rotation adds little instructional value or real-time rendering misses budget. Avoid bundling hundreds of videos.
5. **Scale by coverage.** Enumerate first-week plans over supported profiles. Review the most frequent movement families and all starter warm-ups first. Track exact, reviewed variant, cue-only and unavailable coverage. Require a coach to sign off the exact cue, contact, range, camera, transition and loop for every promoted demo. Screen readers need equivalent instructions. Reduced motion starts paused with an informative pose.

## Delivery order

| Milestone | Scope | Exit condition |
|---|---|---|
| 1 · Rescue beta sessions | Draft recovery, accurate set history, pain and gear handling, restore tests. Start rights and privacy review immediately. | Both reproduced interruption bugs have automated tests. No unsupported starter recommendation in the profile matrix. |
| 2 · Prove the experience | Prototype welcome → quick plan → Today → log → resume → recap. Extend the Blender squat pilot to three reviewed movements. | In a moderated pilot with five new users, at least four start unaided within a minute and can explain their next target. Every participant can locate swap and stop. Investigate each failure. |
| 3 · Test motion and polish | Eight clips, renderer choice, Path, Fuel, You, accessibility and offline fallbacks. | Physical-device budgets measured, starter content reviewed, no blocking TalkBack or large-text issues. Keep current graphics where the pilot fails. |
| 4 · Closed testing | Production-signed build, backup migration, privacy review, tester support, store assets and rehearsal. | No unresolved data loss, unsafe recommendations or rights issues. Review crash, ANR and recovery reports, then roll out in stages with a halt and hotfix plan. |

Treat the proposed thresholds as product decisions. Track first-session completion, second session within seven days, swaps without a usable alternative and time to log a meal. Use consented research or a test diary until the analytics policy is settled. Avoid collecting raw meal photos for these metrics.

## Release checklist

- [ ] Separate beta signing from production. The inspected APK is signed by **Android Debug**. Remove the [silent debug fallback](../../app/build.gradle.kts#L70) for production. Secure and back up the upload key, configure [Play App Signing](https://developer.android.com/studio/publish/app-signing), build an [Android App Bundle](https://developer.android.com/guide/app-bundle), and verify signing and upgrade behavior on an internal track. Give existing testers a verified export before any uninstall. Test restore at first open.
- [ ] Add CI for JVM and Python tests, lint, motion regressions, Compose journeys and a minified release smoke test. Scan the staged diff and packaged artifacts for secrets, check the certificate, keep mapping files and verify the release works with no developer credentials. Use direct ADB instrumentation for device tests.
- [ ] Test Android 8 through current Android, small screens, font scales 1.0 / 1.3 / 2.0, both themes, reduced motion, TalkBack, camera denial, expired timers, poor network, missing models and interrupted updates. Decide supported ABIs explicitly. API 36 meets the [current target requirement](https://developer.android.com/google/play/requirements/target-sdk). Test the generated splits on a [16 KB device](https://developer.android.com/guide/practices/page-sizes).
- [ ] Reconcile [privacy disclosures](../../PRIVACY.md), permissions and SDK behavior with [Play Health Content](https://support.google.com/googleplay/android-developer/answer/16679511) and [Data safety](https://support.google.com/googleplay/android-developer/answer/10787469). Document target audience, support email and retention. Confirm applicable Play Console testing requirements for the publishing account.
- [ ] Review [third-party terms](../../NOTICE.md), including progression content, food database distribution and model provenance. Replace the [old font notice](../../app/src/main/assets/licenses/OFL-Archivo-DMMono.txt) with the correct [Geist notice](https://github.com/vercel/geist-font/blob/main/OFL.txt) for the bundled version. Keep model, animation and audio rights records.
- [ ] Refresh [product](../../PRODUCT.md) and [design](../../DESIGN.md) records after prototype acceptance. Make store screenshots from the actual release. Lead with the starter plan, one coached movement, an independent progression change and a familiar Indian meal. Avoid unsupported health or accuracy claims.

## Audit record

Inspected the local v0.5.1 APK, version code 15, on a temporary Android 16 ARM64 emulator with 4 GB RAM, 1080 × 2340 display and 4 KB pages. The checkout at 11bc91f adds only the handoff document after release commit 916d8c5. Used a synthetic beginner profile, no selected gear, 20 minutes, cloud key skipped and sharing off. Exercised onboarding, all four tabs, warm-up, set logging, rest, interruption, early finish, dark mode and 1.3× text. Screenshots in this folder are scaled emulator captures except for the labeled concept.

JDK 21. Re-ran 44 engine, 52 Fuel and 4 figure JVM tests, all passing. Release lint completed with zero errors, 22 warnings and two hints. Review receiver action validation, older Android haptics and EXIF handling first. All 18 Python tests passed with one PyTorch warning. APK size was 22,665,130 bytes. ZIP alignment passed and all six packaged native libraries had 16 KB load segment alignment.

This review did not exercise live photo services, audit the deployed Supabase instance, validate real-device performance, conduct user or clinical research, or produce a new signed release. The initial audit did not change app code. The follow-up prototype adds muscle controls to the native exercise diagrams. Release settings remain unchanged.
