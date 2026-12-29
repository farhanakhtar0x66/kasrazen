# Kasrazen · Full Squat pilot

[Open the interactive athlete](athlete.html) · [Watch the 60 fps squat](squat.mp4) · [Edit the athletes](athlete-v2.blend) · [Edit the atlas](anatomy.blend)

[Compare the previous and revised pose](shorts-comparison.png) · [See six frames from the rep](squat-frames.png)

![Both athletes at three points in the squat](athlete-study.png)

## Android

The Android **Full Squat** demo starts with the male preset in a three-quarter side view. Tap the video or the playback button to pause. With reduced motion enabled it opens paused near the bottom. **Rotate** holds the bottom pose and lets you drag through 32 views or tap to turn 45 degrees. **Show form** returns to the video. If video decoding fails, the lightweight diagram takes over.

**Muscles** opens a separate anatomical reference. Tap the name of the current view to switch between three angles and nine individual structures. The atlas stays in its original pose because bending it with the avatar distorted the attachments at the hip and knee. Colors identify the [exercise catalog](../../../app/src/main/assets/catalog.json) targets. They do not measure effort or predict the user's anatomy.

![Front, side and rear views of the muscle atlas](anatomy.png)

| Color | Role | Selectable structures |
| --- | --- | --- |
| Sign yellow | Primary | Rectus femoris, vastus lateralis, vastus medialis, vastus intermedius, gluteus maximus |
| Legs blue | Support | Long and short heads of biceps femoris, semitendinosus, semimembranosus |
| Gray | Reference | Hip bones, sacrum, femurs, patellae, tibiae and fibulae |

Only the exact exercise ID `full_squat` has the muscle atlas. Every exercise has a live, rotatable version shaped by the user's body details, which passes the [surface check](../../../tools/motion/README.md) in 17 bodies. On phones that cannot draw it, ten exercises fall back to Blender clips and the rest to a rotatable outline diagram with the working muscles coloured. The graphite study on this page predates the blue-light renders in the app. The older photoreal concept was a layout study.

## Interactive fitting room

The offline [WebGL 2 viewer](athlete.html) has male and female presets, shorts, a sports bra on the female preset, and a graphite finish with a smooth faceless head. Drag or use the arrow keys to turn the model. Scrub, pause or play at full, half or quarter speed. Select **Muscles** to rotate the atlas, toggle muscle groups or isolate an individual structure, including the deep vastus intermedius.

Height, build, muscle, body fat and skin tone are appearance controls. **Set as starting look** saves a temporary reference. Move the sliders and use **Show start** to compare. Reloading clears it. These controls and sample progress states belong to the viewer. In the app, the live athlete takes its shape from the body details in setup.

## Progression is the main experience

**Today** should pair the user's athlete with a prominent E → D → C → B → A → S strength badge, the next skill and one short workout goal. Show level and XP alongside it. During a set, keep the athlete, target and cue clear. Celebrate after the set or workout. In **Path**, let the user tap an area score to see the movements behind it, how it changed and the next attainable step. Offer a private skill card with the athlete performing a move they unlocked.

**Press the level preview and then the promotion preview.** The first example earns 112 XP and crosses the level threshold. The strength rank stays D. The second example illustrates separate training progress crossing into C, an advance bonus and new kit trim. These are sample states. In the app, use [Rpg.kt](../../../engine/src/main/kotlin/app/kasrazen/engine/rpg/Rpg.kt) and the actual session log. Do not promise a rank change from one particular exercise. Strength rank depends on the average across strength slots excluding grip.

- Reward effort, personal bests and skill milestones. Preserve the existing step and milestone bonuses. Distinguish starting estimates from earned promotions. Keep earned titles and cosmetics when the current estimate changes. Label rolling scores and show their inputs.
- The current 50 XP completion award fires after a single nonzero set. Keep set XP for partial workouts. Award completion once per planned session with a stable session ID, count a pain-related stop or safe adjustment as valid, and avoid incentives for extra volume. Test duplicate finish, resume, pain, rest days and plan edits.
- Make the athlete mirror verified progress by unlocking practiced movements, kit accents and poses. Real body changes are user-entered check-ins. No prediction of muscle gain or fat loss from adherence. Never award points for appearance, weight loss, food restriction or training through pain.
- For a younger audience, prioritize private challenges and personal records. Keep appearance editing optional, with a neutral default available in production. No public body comparisons, punitive streak resets or lost XP for rest. An under-18 release would need a separate product and privacy review, including removing unsupported nutrition goals and cloud services.

## Blender handoff and checks

In Blender 5.3, open [athlete.blend](athlete-v2.blend). Under **Training kit and figure**, enable either the **Male • form** or **Female • form** collection for viewport and render. In the corresponding rig's custom properties, edit height, build, muscle or body fat. Both rigs have 19 deform bones. Each pair of shorts uses a 5,521-vertex mesh with a continuous waistband, two fitted liners and side panels. The Hip flexion shape controls the folds as the athlete descends. The viewer applies this correction before skinning. Wristbands follow the lower arms. The hands turn inward as the elbows bend. The earlier [stone version](athlete.blend) is preserved for comparison. The pose keys are independent, so changing one parent bone will not retarget the movement.

The standalone graphite H.264 loop is 720 × 720, 210 frames at 60 fps, 3.5 seconds. In both exported rigs the foot matrices were fixed throughout and frame 211 matched frame 1. The video excludes the repeated end pose. These are authored poses. No coaching review or physical phone frame-rate benchmark has been completed.

In [anatomy.blend](anatomy.blend), select individual structures in the target collection. The source file ID and FMA identifier are stored on each object. The atlas rotates as one unit. Frames 1, 36 and 95 give the three Android views. Each isolation view renders only the selected muscle pair and bone landmarks.

## Sources

The figures adapt the realistic male and female meshes from [Blender Studio's Human Base Meshes bundle v1.4.1](https://download.blender.org/demo/asset-bundles/human-base-meshes/), released under CC0.

[BodyParts3D](https://dbarchive.biosciencedbc.jp/en/bodyparts3d/lic.html), © The Database Center for Life Science licensed under [CC Attribution 4.0 International](https://creativecommons.org/licenses/by/4.0/). The [source meshes](https://dbarchive.biosciencedbc.jp/data/bodyparts3d/LATEST/isa_BP3D_4.0_obj_99.zip) were selected, mirrored from the right side for paired anatomy, smoothed for rendering, colored and framed for this reference.
