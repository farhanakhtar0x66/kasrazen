"""Generate the row, scapular pull, hang and hinge from Kasrazen's Blender athlete.

Run with Blender 5.3 in background mode, using athlete-v2.blend. See README.md.
"""
import math
import os
import sys
from pathlib import Path

import bpy
from mathutils import Matrix, Vector, Quaternion

scene = bpy.context.scene
move = sys.argv[sys.argv.index("--") + 1]
assert move in {"one_leg_deadlift", "vertical_row", "scapular_pull", "dead_hang"}
row = move == "vertical_row"
hinge = move == "one_leg_deadlift"
hanging = not (row or hinge)
rig = bpy.data.objects["RIG-male"]
root = rig.parent
root.rotation_euler.z = math.radians(-72 if row else -144 if hanging else -69)
rig.animation_data_clear()
for child in rig.children:
    keys = child.data.shape_keys
    if keys and "Hip flexion" in keys.key_blocks:
        keys.animation_data.action = None
        keys.key_blocks["Hip flexion"].value = 0

def paint(mat, rgb):
    shader = next(n for n in mat.node_tree.nodes if n.type == "BSDF_PRINCIPLED")
    shader.inputs["Base Color"].default_value = (*rgb, 1)
    return shader

for mat in bpy.data.materials:
    if mat.name == "Limestone":
        paint(mat, (.20, .29, .398))
    if mat.name.startswith("MAT-Run 3") or mat.name == "Track • gold":
        paint(mat, (.025, .56, .85))
for name, power, color in [("Fill", 95, (.43,.7,1)), ("Key",310,(.83,.92,1)), ("Rim",430,(.17,.6,1))]:
    light = bpy.data.objects[name].data
    light.color, light.energy = color, power
for node in scene.world.node_tree.nodes:
    if node.type == "BACKGROUND":
        node.inputs[0].default_value = (.055,.116,.235,1)
        node.inputs[1].default_value = .55
floor = bpy.data.materials["Chalk"]
paint(floor, (.012,.023,.037)).inputs["Specular IOR Level"].default_value = .03
for node in floor.node_tree.nodes:
    if node.type == "VALTORGB" and node.color_ramp.elements[1].color[2] < .99:
        node.color_ramp.elements[0].color = (.0025,.009,.024,1)
        node.color_ramp.elements[1].color = (.004,.015,.04,1)

def rx(angle):
    return Quaternion((1,0,0), angle)

def rigid(source, target, rotation):
    return Matrix.Translation(target) @ rotation.to_matrix().to_4x4() @ Matrix.Translation(-source)

def rail(start, end):
    direction = end-start
    bpy.ops.mesh.primitive_cylinder_add(vertices=32, radius=.018, depth=direction.length)
    obj = bpy.context.object
    obj.name = "GEO-Rail"
    obj.parent = root
    obj.location = (start+end)*.5
    obj.rotation_euler = direction.to_track_quat("Z","Y").to_euler()
    material = bpy.data.materials.new("MAT-Rail")
    material.use_nodes = True
    paint(material,(.065,.217,.375))
    obj.data.materials.append(material)
    for face in obj.data.polygons:
        face.use_smooth = len(face.vertices) == 4

scene.frame_end = 210 if hinge else 180
scene.render.fps = 60
scene.render.resolution_x = 576
scene.render.resolution_y = 640 if hanging else 576
scene.camera.data.ortho_scale = 2.50 if hanging else 2.18 if hinge else 2.02
scene.camera.location.x = .45 if row else .05 if hinge else 0
scene.camera.location.z = .495 + (1.13 if hanging else .865)
joints = {bone.name:bone.head_local.copy() for bone in rig.data.bones}
heel = Vector((0,.092,.006))
if not hinge:
    grip = Vector((.226,.304,1.318)) if row else Vector((.32,.007,2.033))
    y,z = grip.y - (.023 if row else .033), grip.z + (.087 if row else .085)
    rail(Vector((-.55,y,z)), Vector((.55,y,z)))
    for sign in (-1,1):
        rail(Vector((sign*.525,y,0 if row else z)), Vector((sign*.525,y,z if row else z+.45)))

def pose(t):
    down = .5 - .5 * math.cos(2 * math.pi * t / scene.frame_end)
    if row:
        body = rigid(heel,heel,rx(math.radians(-32.6 + 14.1*down)))
    elif hanging:
        rise = (.049 if move == "scapular_pull" else .005)*down
        body = Matrix.Translation((0,0,.147+rise))
    else:
        hip,knee,ankle = (joints[n] for n in ("thigh_l","calf_l","foot_l"))
        transfer = Quaternion((0,1,0),.192*down)
        shin = transfer @ rx(.088*down)
        thigh = transfer @ rx(-.29*down)
        hip_target = ankle + shin@(knee-ankle) + thigh@(hip-knee)
        body = rigid(hip,hip_target,rx(math.radians(74)*down))
    result = {name:body for name in joints if name != "Root"}
    if hinge:
        result["thigh_l"] = rigid(hip,hip_target,thigh)
        result["calf_l"] = rigid(ankle,ankle,shin)
        result["foot_l"] = Matrix.Identity(4)
    for suffix,sign in [("_l",1),("_r",-1)]:
        a,b,c,d = [joints[n+suffix] for n in ("upperarm","lowerarm","hand","curl")]
        upper,lower = (b-a).length,(c-b).length
        shoulder = body@a
        if hinge:
            elbow = shoulder+Vector((.065*sign,-.012,-.26)).normalized()*upper
            wrist = elbow+Vector((.025*sign,-.065,-.206)).normalized()*lower
            hand = (d-c).rotation_difference(Vector((0,-.21,-1)))
            finger = rigid(d,wrist+hand@(d-c),hand@Quaternion((0,1,0),math.radians(28)*sign))
        else:
            wrist = Vector((sign*grip.x,grip.y,grip.z))
            axis = (wrist-shoulder).normalized()
            if hanging:
                shoulder = wrist-axis*(upper+lower-.001)
            reach = (wrist-shoulder).length
            assert abs(upper-lower) < reach < upper+lower, (t,reach)
            pole = Vector((sign*.53,1,-1))
            perp = (pole-axis*axis.dot(pole)).normalized()
            dx = (reach**2+upper**2-lower**2)/(2*reach)
            elbow = shoulder+axis*dx+perp*math.sqrt(upper**2-dx**2)
            dst = Vector((0,-.035,.103))
            hand = Quaternion(dst,-math.radians(89)*sign)@(d-c).rotation_difference(dst)
            finger = rigid(d,wrist+hand@(d-c),rx(math.radians(104))@hand)
        result["upperarm"+suffix] = rigid(a,shoulder,(b-a).rotation_difference(elbow-shoulder))
        result["lowerarm"+suffix] = rigid(b,elbow,(c-b).rotation_difference(wrist-elbow))
        result["hand"+suffix] = rigid(c,wrist,hand)
        result["curl"+suffix] = finger
    return result

first = pose(0)
for frame in range(1,scene.frame_end+2):
    transforms = pose((frame-1) % scene.frame_end)
    for name,transform in transforms.items():
        if frame == scene.frame_end+1 or (hinge and name == 'foot_l') or (not hinge and name.startswith('hand_')):
            assert transform == first[name]
        pb = rig.pose.bones[name]
        rest = pb.bone.matrix_local
        local = rest.inverted() @ transform @ rest
        pb.location = local.translation
        pb.rotation_quaternion = local.to_quaternion()
        pb.keyframe_insert(data_path="location",frame=frame)
        pb.keyframe_insert(data_path="rotation_quaternion",frame=frame)

scene.frame_set(1)
if os.getenv("METAL"):
    prefs = bpy.context.preferences.addons["cycles"].preferences
    prefs.compute_device_type = "METAL"
    prefs.refresh_devices()
    for device in prefs.devices:
        device.use = device.type == "METAL"
    scene.cycles.device = "GPU"
scene.cycles.samples = 5
scene.cycles.use_adaptive_sampling = False
scene.render.use_persistent_data = True
scene.render.image_settings.file_format = "PNG"
scene.render.image_settings.compression = 20
scene.render.dither_intensity = 0
scene.render.resolution_percentage = 100
output = Path(os.environ.get("MOTION_DIR", "build/motion")).resolve()/move
output.mkdir(parents=True,exist_ok=True)
scene.render.filepath = str(output / "f####")
if os.getenv("PROOF"):
    for frame in (1,scene.frame_end//4,scene.frame_end//2+1):
        scene.frame_set(frame)
        scene.render.filepath = str(output / f"test{frame}.png")
        bpy.ops.render.render(write_still=True)
else:
    bpy.ops.render.render(animation=True)
