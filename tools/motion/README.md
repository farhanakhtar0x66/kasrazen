# Kasrazen strength renders

[The source rig](../../docs/production-readiness/athlete/athlete-v2.blend) contains the adult athletes, gym kit, squat motion and studio. [strength.py](strength.py) retargets the male rig for Vertical Row, Scapular Pull, Dead Hang and One-Leg Deadlift. It runs on an in-memory copy of the scene. Support geometry, light and arm targets use the rig’s coordinate system.

Use Blender 5.3, FFmpeg with libx264, ffprobe and cwebp. From the repository root, run:

```sh
METAL=1 sh tools/motion/render.sh
```

Omit METAL on machines without Apple GPU acceleration. For a fast preview of one movement, use:

```sh
PROOF=1 blender -b --factory-startup docs/production-readiness/athlete/athlete-v2.blend \
  --python-exit-code 1 -P tools/motion/strength.py -- vertical_row
```

The scripts write to `build/motion`. Review the contact positions and frame transitions before copying the MP4s to `app/src/main/res/raw` and the WebP thumbnails to `app/src/main/res/drawable-nodpi`. The last duplicate pose is keyed for a seam check and excluded from the encode. The hanger’s shoulders move only a few centimetres, while the dead hang is a sustained hold.

The four-motion renderer does not regenerate the other seven packaged clips. Their encoded files and preview assets ship directly in the Android module. These demonstrations are authored illustrations and have not received a coach’s review.

# The live athlete

Exercises are drawn on the phone. [Demos.kt](../../figure/src/main/kotlin/app/kasrazen/figure/Demos.kt) poses the rig. [Physique.kt](../../figure/src/main/kotlin/app/kasrazen/figure/Physique.kt) turns age, sex, height, weight, body fat and muscle into a shape, and [AthleteMesh.kt](../../figure/src/main/kotlin/app/kasrazen/figure/AthleteMesh.kt) bakes it into the mesh once. Each frame, [Skin.kt](../../figure/src/main/kotlin/app/kasrazen/figure/Skin.kt) and [Hands.kt](../../figure/src/main/kotlin/app/kasrazen/figure/Hands.kt) fit that body to the pose, [AthleteBody.kt](../../figure/src/main/kotlin/app/kasrazen/figure/AthleteBody.kt) bends the skin and lays the clothes on it, and [AthleteRenderer.kt](../../app/src/main/kotlin/app/kasrazen/feature/figure/AthleteRenderer.kt) draws the result with the equipment.

- **Shapes.** The mesh carries the sculpted Build, Muscle and Body fat shapes, plus two made in [mobile.py](mobile.py): Soft smooths carved muscle away, and Full adds weight all over beyond the sculpted fat. Physique solves for the mix whose volume matches the person's weight. `Body.weights` limits the setup screen to weights it can show, and a test holds every accepted body to within 4 % of its true volume.
- **Age.** It works through estimated body fat and muscle, smoother skin, and a stoop from 55 on. Under 16 there is no carved muscle.
- **Height.** The whole figure scales, with a relatively larger head when short. Doors and walls keep their real size.
- **Meshes.** `blender -b --factory-startup docs/production-readiness/athlete/athlete-v2.blend --python-exit-code 1 -P tools/motion/mobile.py` writes both athletes to `build/motion`. Copy the `.kzm` files to `app/src/main/res/raw`.
- **Which moves use it.** Run `tools/motion/ready.sh` (about half an hour, with `JAVA_HOME` set) after changing a demo, the skin or the meshes. It takes the exact surfaces the phone draws, for every distinct demo in every body in [bodies.txt](bodies.txt), and fails any with a limb inside another, torn arm skin, torn clothes, a planted hand or foot in the air, a bar or rope through the body, or a part under the floor or inside a box or wall. Only exercises that pass in all of them are written to [StudioReady.kt](../../figure/src/main/kotlin/app/kasrazen/figure/StudioReady.kt). The others keep the outline figure.
- **One move, one body.** `MOTIONS=pullup BODIES="me:m:30:180:80:-:-" ./gradlew :figure:test --rerun --tests '*ExportPoseCheck*'`, then `blender -b --factory-startup -P tools/motion/contacts.py` prints what is wrong and at which frame. A body is name:sex:age:cm:kg:fat%:muscle, with `-` for unknown.

The check knows about surfaces, not coaching. Look at a move before relying on it.
