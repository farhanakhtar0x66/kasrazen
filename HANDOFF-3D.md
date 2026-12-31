# 3D athlete handoff

Covers the 3D session that ended on 30 December 2026. For the whole app, read [HANDOFF.md](HANDOFF.md).

## Where it stands

- All 543 exercises (502 different animations) use the 3D athlete. The owner has seen the movements, accepted them and asked for no more tuning.
- **APK:** `build-apk/kasrazen-final.apk`, version 0.6.0 (versionCode 16), release build, signed with the same key as `kasrazen-new-home.apk`. No code has changed since it was built.
- 176 tests, lint and the release build pass. In the emulator, Home, You, the Assisted Squat page and the top of the demo list worked, with no crashes. It has not been confirmed on a real phone.
- Committed and merged into `main` on 31 December 2026, together with the app session's work.

## What happened

1. The old movements looked robotic, running most of all. The clipping check had passed them, but it only finds body parts passing through each other. It says nothing about natural movement.
2. Other approaches were tried and rejected by the owner: a Blender rebuild, a stock animation pack, vector animations, and still pictures with video links.
3. A review website was built with every animation, body sliders, and Keep and Drop buttons.
4. Ten review agents went through 501 animations on 8 bodies: 158 fine, 327 changed, 16 with a fault in shared code. Every change was looked at before and after. One was rejected and later redone.
5. The shared faults were fixed in the engine (next section).
6. 13 exercises that were still wrong were fixed: forward roll, open turn, both cartwheels, arm circles, shoulder band work, switch-grip pull-up, one-arm knuckle negative, tuck one-leg Nordic, ring Pallof press, the two ring one-arm push-ups, and one-leg jump rope.
7. The full clipping check then found 460 of 502 animations clean on all 17 bodies. Most of the other 42 were fixed. The owner then said to stop and ship.

Exercises with a sudden jump (over 4 m/s of speed change between frames, average man, sampled 30 times a second) went from 101 to 39. That was measured before the last round of small fixes. Many of the 39 are real impacts, such as punches and landings.

## What changed in the code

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

## Known leftovers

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

## Tools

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

## Next

1. The owner tries the APK on a phone: running, squats and pull-ups at full speed, and whether the voice talks.
2. Done: committed and merged on 31 December.
3. The Play Store tasks from the app session are still open.
