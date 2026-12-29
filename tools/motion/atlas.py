"""Render the isolated Full Squat atlas with an alpha channel for the Android studio."""

from pathlib import Path
import bpy

scene = bpy.context.scene
scene.render.film_transparent = True
scene.render.image_settings.file_format = "PNG"
scene.render.image_settings.color_mode = "RGBA"
scene.render.resolution_percentage = 100
scene.render.use_persistent_data = True
scene.cycles.samples = 12
scene.cycles.use_adaptive_sampling = False
output = Path("build/motion/atlas").resolve()
output.mkdir(parents=True, exist_ok=True)

# These are anatomical objects in anatomy.blend, independent of the clothed avatar.
structures = {
    "rectus": ("Rectus femoris", 1),
    "lateralis": ("Vastus lateralis", 36),
    "medialis": ("Vastus medialis", 1),
    "intermedius": ("Vastus intermedius", 1),
    "gluteus": ("Gluteus maximus", 95),
    "long_head": ("Long head of biceps femoris", 95),
    "short_head": ("Short head of biceps femoris", 95),
    "semitendinosus": ("Semitendinosus", 95),
    "semimembranosus": ("Semimembranosus", 95),
}
targets = {
    obj: key for obj in scene.objects for key, (name, _) in structures.items()
    if obj.name.startswith(name + " ")
}
for key in structures:
    assert list(targets.values()).count(key) == 2, key
for view, frame in [("front", 1), ("side", 36), ("back", 95)] + [
    (key, frame) for key, (_, frame) in structures.items()
]:
    scene.frame_set(frame)
    for obj, key in targets.items():
        obj.hide_render = view in structures and key != view
    scene.render.filepath = str(output / f"squat_{view}.png")
    bpy.ops.render.render(write_still=True)
