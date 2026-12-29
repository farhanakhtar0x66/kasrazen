"""Export a single-draw, poseable LOD from athlete-v2.blend. The source file is never saved.

On top of the source rig this adds what a phone needs to pose any exercise without the skin tearing:
- twist joints: each upper arm and forearm is split so a turn is spread along the limb, not taken by one ring of
  vertices at the elbow or wrist;
- hand shapes: a flat palm for the floor and a fist round a 34 mm bar;
- clothes that move with the skin at their edges. The source body has no skin deeper under them.
"""
from pathlib import Path
import struct
import bpy
import numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree

BONES = ("pelvis", "spine_01", "spine_03", "neck_01", "head", "thigh_l", "thigh_r",
         "calf_l", "calf_r", "foot_l", "foot_r", "upperarm_l", "upperarm_r",
         "lowerarm_l", "lowerarm_r", "hand_l", "hand_r", "curl_l", "curl_r")
# Virtual joints, numbered after the real ones: the far end of (bone, next joint).
TWIST = {19: (11, 13), 20: (12, 14), 21: (13, 15), 22: (14, 16)}
SHAPES = ("Flat hand", "Fist", "Hip flexion", "Build", "Muscle", "Body fat", "Soft", "Full")
SCALE = (2400, 1200, 1400, 4000, 4000, 2400, 4000, 1300)
# Spend most of the geometry on the face silhouette, shoulders, knees and fingers.
BUDGET = {"Body": None, "Shorts": 2550, "Visor": 620, "Cuff_l": 180, "Cuff_r": 180,
          "Sports bra": 1080, "Sports hem": 218}
BODY = (3, 4, 5, 6, 7)  # The shapes that make a different person.
TRIANGLES = 17900  # The body gets what the clothes leave.
BAR = .017
OUT = Path("build/motion").resolve()
OUT.mkdir(parents=True, exist_ok=True)

def space(v):
    # Blender metres to the existing figure module: forward, up, athlete's right.
    return (-v[1], v[2], -v[0])

def unspace(p):
    return (-p[2], -p[0], p[1])

def unit(v):
    return v / np.linalg.norm(v)

def palette(piece, index):
    if piece in ("Body", "Visor"):
        return 0
    if piece == "Sports hem" or piece.startswith("Cuff") and index == 1:
        return 2
    if piece == "Shorts":
        return {3: 2, 4: 3, 5: 3, 6: 4}.get(index, 1)
    return 1

def group_weights(obj, name):
    index = obj.vertex_groups[name].index
    return np.array([sum(g.weight for g in v.groups if g.group == index) for v in obj.data.vertices])

def hand_shapes(obj, rig):
    """Deltas that lay the fingers flat in the palm's plane, or roll each one round a bar."""
    points = np.array([space(v.co) for v in obj.data.vertices])
    flat, fist = np.zeros_like(points), np.zeros_like(points)
    links = [[] for _ in points]
    for e in obj.data.edges:
        a, b = e.vertices
        links[a].append(b)
        links[b].append(a)
    joint = lambda name: np.array(space(rig.data.bones[name].head_local))
    for side in "lr":
        wrist, knuckles = joint("hand_" + side), joint("curl_" + side)
        along = unit(knuckles - wrist)
        fingers = group_weights(obj, "curl_" + side) > .02
        local = points - knuckles
        s = local @ along
        # The palm's width, from the hand's own shape; its normal points out of the palm.
        spread = local[fingers] - np.outer(s[fingers], along)
        width = np.linalg.svd(spread - spread.mean(0), full_matrices=False)[2][0]
        palm = np.cross(along, width)
        # Relaxed fingers curl towards the palm, so their tips lie on its side.
        tips, roots = fingers & (s > .055), fingers & (s < .02)
        if (local[tips] @ palm).mean() < (local[roots] @ palm).mean():
            palm = -palm
        # Above the webbing each finger is its own island.
        free = set(np.flatnonzero(fingers & (s > .031)).tolist())
        islands = []
        while free:
            todo, seen = [free.pop()], []
            while todo:
                i = todo.pop()
                seen.append(i)
                for j in links[i]:
                    if j in free:
                        free.remove(j)
                        todo.append(j)
            if len(seen) > 30:
                islands.append(np.array(seen))
        assert len(islands) == 4, (side, [len(i) for i in islands])
        lanes = [(local[i] @ width).mean() for i in islands]
        # Each finger's centre line: how far it leaves the palm's plane, by distance along it.
        curves = [np.polyfit(s[i], local[i] @ palm, 2) for i in islands]
        base = np.mean([np.polyval(c, .02) for c in curves])
        for i in np.flatnonzero(fingers):
            lane = int(np.argmin([abs(local[i] @ width - x) for x in lanes]))
            for k, isle in enumerate(islands):
                if i in isle:
                    lane = k
            t = s[i]
            centre = np.polyval(curves[lane], max(t, .02))
            ease = np.clip((t + .004) / .03, 0, 1)
            flat[i] = palm * (base - centre) * ease * ease * (3 - 2 * ease)
            # Straightened, then rolled: arc length along the finger becomes angle round the bar.
            start = .004
            if t > start:
                r = BAR + .010
                angle = min((t - start) / r, 3.5)
                out = local[i] @ palm - centre
                bent = along * (start + (r - out) * np.sin(angle)) + palm * (base + r - (r - out) * np.cos(angle))
                there = bent + width * (local[i] @ width)
                fade = np.clip((t - start) / .012, 0, 1)
                fist[i] = (there - local[i]) * fade
        # The thumb closes across the front of the fingers.
        thumb = (group_weights(obj, "hand_" + side) > .5) & (np.abs(local @ width) > .042) & (s < .01)
        sign = np.sign((local[thumb] @ width).mean())
        reach = np.clip((np.abs(local @ width) - .040) / .035, 0, 1) * thumb
        fist += np.outer(reach, palm * .030 - width * sign * .030 + along * .012)
    return flat, fist

def softened(obj):
    """Deltas that smooth away the carved muscle, for bodies where fat or age would hide it. Hands, feet and head stay."""
    mesh = obj.data
    co = np.array([space(v.co) for v in mesh.vertices])
    pairs = np.array([e.vertices[:] for e in mesh.edges])
    degree = np.bincount(pairs.ravel(), minlength=len(co)).astype(float)[:, None]
    keep = sum(group_weights(obj, n) for n in ("head", "hand_l", "hand_r", "curl_l", "curl_r", "foot_l", "foot_r"))
    keep += .6 * group_weights(obj, "neck_01")
    free = np.clip(1 - keep * 1.6, 0, 1)
    for i in open_edge(mesh):
        free[i] = 0
    def step(x, amount):
        near = np.zeros_like(x)
        np.add.at(near, pairs[:, 0], x[pairs[:, 1]])
        np.add.at(near, pairs[:, 1], x[pairs[:, 0]])
        return x + amount * (near / degree - x) * free[:, None]
    # Smoothed with the fat on, which would otherwise deepen the grooves between the muscles.
    heavy = co + np.array([space(b.co - v.co) for b, v in zip(mesh.shape_keys.key_blocks["Body fat"].data, mesh.vertices)])
    x = heavy
    for _ in range(350):  # Taubin smoothing: takes out the grooves, keeps the volume.
        x = step(step(x, .60), -.61)
    return x - heavy

def open_edge(mesh):
    sides = {}
    for f in mesh.polygons:
        for key in f.edge_keys:
            sides[key] = sides.get(key, 0) + 1
    return {i for key, n in sides.items() if n == 1 for i in key}

def simplify(obj, part, rig, budget):
    obj.hide_set(False)
    obj.hide_viewport = False
    obj.modifiers.clear()
    mesh = obj.data
    count = len(mesh.vertices)
    deltas = [np.zeros((count, 3)) for _ in SHAPES]
    if part == "Body":
        deltas[0], deltas[1] = hand_shapes(obj, rig)
        deltas[6] = softened(obj)
    for k, name in enumerate(SHAPES[2:], 2):
        block = mesh.shape_keys.key_blocks.get(name)
        if block:
            deltas[k] = np.array([space(block.data[i].co - v.co) for i, v in enumerate(mesh.vertices)])
    # Interpolate morph deltas and vertex groups through the same collapses as the rest mesh.
    for name, values in zip(SHAPES, deltas):
        attr = mesh.attributes.new("delta_" + name, "FLOAT_VECTOR", "POINT")
        for index, value in enumerate(values):
            attr.data[index].vector = unspace(value)
    obj.shape_key_clear()
    tris = sum(len(p.vertices) - 2 for p in mesh.polygons)
    mod = obj.modifiers.new("Mobile", "DECIMATE")
    mod.ratio = min(budget / tris, 1.0)
    mod.use_collapse_triangulate = True
    if part == "Shorts":
        # Keep the edges of the side stripes: collapses across them leave a torn outline.
        colours = [set() for _ in range(count)]
        for face in mesh.polygons:
            for i in face.vertices:
                colours[i].add(palette(part, face.material_index))
        soft = obj.vertex_groups.new(name="Soft")
        soft.add([i for i, c in enumerate(colours) if len(c) == 1], 1.0, "REPLACE")
        mod.vertex_group = "Soft"
    bpy.context.view_layer.update()
    reduced = obj.evaluated_get(bpy.context.evaluated_depsgraph_get()).data
    reduced.calc_loop_triangles()
    groups = {g.index: BONES.index(g.name) for g in obj.vertex_groups if g.name in BONES}
    weights = np.zeros((len(reduced.vertices), 23))
    for v in reduced.vertices:
        for g in v.groups:
            if g.group in groups:
                weights[v.index, groups[g.group]] += g.weight
    assert (weights.sum(1) > 1e-4).all(), part
    weights /= weights.sum(1, keepdims=True)
    return {
        "part": part,
        "co": np.array([space(v.co) for v in reduced.vertices]),
        "no": np.array([space(v.normal) for v in reduced.vertices]),
        "w": weights,
        "d": [np.array([space(a.vector) for a in reduced.attributes["delta_" + n].data]) for n in SHAPES],
        "tri": np.array([f.vertices[:] for f in reduced.loop_triangles]),
        "mat": np.array([palette(part, f.material_index) for f in reduced.loop_triangles]),
    }

def tree(piece):
    return BVHTree.FromPolygons(piece["co"].tolist(), piece["tri"].tolist(), all_triangles=True)

def dress(body, clothes):
    """Close-fitting cloth takes the weights of the skin below it and sits just clear of it."""
    skin = tree(body)
    for cloth in clothes:
        for i, p in enumerate(cloth["co"]):
            hit, normal, face, _ = skin.find_nearest(Vector(p))
            corners = body["tri"][face]
            a, b, c = (body["co"][k] for k in corners)
            n = np.cross(b - a, c - a)
            area = n @ n
            h = np.array(hit)
            bary = np.clip([np.cross(b - h, c - h) @ n / area, np.cross(c - h, a - h) @ n / area,
                            np.cross(a - h, b - h) @ n / area], 0, 1)
            bary /= bary.sum()
            gap = (p - h) @ np.array(normal)
            # Under the clothes there is no skin: there the nearest point is a far edge, which says nothing.
            near = np.clip(1 - (np.linalg.norm(p - h) - .008) / .014, 0, 1)
            cloth["w"][i] = cloth["w"][i] * (1 - near) + (bary @ body["w"][corners]) * near
            cloth["co"][i] = p + np.array(normal) * max(0, .004 - gap) * near
            # The same skin decides how the cloth fills out on another body.
            for k in BODY:
                cloth["d"][k][i] = cloth["d"][k][i] * (1 - near) + (bary @ body["d"][k][corners]) * near

def rims(piece):
    """Vertices on an open edge."""
    edges = {}
    for tri in piece["tri"]:
        for a, b in ((0, 1), (1, 2), (2, 0)):
            key = tuple(sorted((int(tri[a]), int(tri[b]))))
            edges[key] = edges.get(key, 0) + 1
    return sorted({i for key, n in edges.items() if n == 1 for i in key})

def loosen(body, bras):
    """A bra is held by the ribs: a raised arm only tugs at it and at the skin below. On the phone it follows that skin (AthleteBody.kt)."""
    def ease_arms(piece, share):
        arms = piece["w"][:, 11:15] * share[:, None]
        piece["w"][:, 11:15] -= arms
        piece["w"][:, 2] += arms.sum(1)
    if not bras:
        return
    surfaces = [tree(b) for b in bras]
    def under(p, n):
        # Beneath the cloth, not merely beside it as the inside of a lowered arm is.
        for t in surfaces:
            hit, normal, _, _ = t.ray_cast(Vector(p - n * .006), Vector(n), .030)
            if hit is not None and np.array(normal) @ n > .3:
                return 1.
        return 0.
    covered = np.array([under(p, unit(n)) for p, n in zip(body["co"], body["no"])])
    # Ease in over a few rings, so the skin stretches instead of stepping at the armhole.
    ease = covered.copy()
    a, b, c = body["tri"].T
    for _ in range(4):
        total, near = ease.copy(), np.ones(len(ease))
        for i, j in ((a, b), (b, c), (c, a), (b, a), (c, b), (a, c)):
            np.add.at(total, i, ease[j])
            np.add.at(near, i, 1)
        ease = np.maximum(total / near, covered)
    ease_arms(body, ease * .85)
    for bra in bras:
        ease_arms(bra, np.full(len(bra["co"]), .85))

HIDDEN = 9  # Skin the clothes always cover: it carries them on the phone but is never drawn.

def recess(body, clothes):
    """Sink the skin a little where cloth covers it, and mark what is well inside the clothes as hidden."""
    depth = np.zeros(len(body["co"]))
    for cloth in clothes:
        surface = tree(cloth)
        edge = cloth["co"][rims(cloth)]
        for i, p in enumerate(body["co"]):
            n = unit(body["no"][i])
            hit, normal, _, _ = surface.ray_cast(Vector(p - n * .010), Vector(n), .070)
            if hit is not None and np.array(normal) @ n > .1:
                nearest = np.linalg.norm(edge - p, axis=1)
                # A leg opening shows more of what is inside it than a waistband does.
                loose = cloth["part"] == "Shorts" and edge[nearest.argmin()][1] < .80
                depth[i] = max(depth[i], nearest.min() * (.5 if loose else 1))
    body["co"] = body["co"] - body["no"] * (.007 * np.clip((depth - .007) / .014, 0, 1))[:, None]
    hidden = (depth[body["tri"]] > .003).all(1) & (depth[body["tri"]].mean(1) > .006)
    body["mat"] = np.where(hidden, HIDDEN, body["mat"])
    print("hidden skin:", hidden.sum(), "triangles")

def tuck(body, visor):
    """The source skin stops below the chin in blocky steps. Even them out and lay that edge on the faceplate."""
    face = tree(visor)
    rim = [i for i in rims(body) if face.find_nearest(Vector(body["co"][i]))[3] < .025 and body["co"][i][1] > 1.45]
    inside, links = set(rim), {i: set() for i in rim}
    for tri in body["tri"]:
        for a, b in ((0, 1), (1, 2), (2, 0)):
            i, j = int(tri[a]), int(tri[b])
            if i in inside and j in inside:
                links[i].add(j)
                links[j].add(i)
    for _ in range(12):
        body["co"][rim] = [body["co"][i] * .4 + body["co"][list(links[i])].mean(0) * .6 if links[i] else body["co"][i] for i in rim]
    for i in rim:
        hit, normal, _, _ = face.find_nearest(Vector(body["co"][i]))
        body["co"][i] = np.array(hit) - np.array(normal) * .0015
        body["no"][i] = np.array(normal)
        body["w"][i] = np.eye(23)[4]
        nearest = int(np.linalg.norm(visor["co"] - body["co"][i], axis=1).argmin())
        for k in BODY:
            body["d"][k][i] = visor["d"][k][nearest]

def bump(x, points):
    """Smooth curve through (position, height) pairs."""
    xs, ys = np.array(points).T
    i = np.clip(np.searchsorted(xs, x) - 1, 0, len(xs) - 2)
    t = np.clip((x - xs[i]) / (xs[i + 1] - xs[i]), 0, 1)
    return ys[i] + (ys[i + 1] - ys[i]) * t * t * (3 - 2 * t)

def filled(piece, joints):
    """Weight all over, for bodies heavier than the sculpted fat shape. One field in space, so clothes grow with the skin."""
    co, w = piece["co"], piece["w"]
    out = np.zeros_like(co)
    # Trunk: outwards from the spine, most in front of the belly and round the hips.
    y = co[:, 1]
    away = co * [1, 0, 1]
    length = np.linalg.norm(away, axis=1, keepdims=True)
    away /= np.maximum(length, .02)
    front, back = np.clip(away[:, 0], 0, 1), np.clip(-away[:, 0], 0, 1)
    side = np.abs(away[:, 2])
    curve = lambda *pts: bump(y, pts)
    ahead = curve((.70, .010), (.84, .035), (.98, .080), (1.08, .085), (1.22, .055), (1.36, .030), (1.46, .010), (1.55, .010))
    beside = curve((.70, .020), (.86, .050), (.98, .056), (1.10, .052), (1.24, .036), (1.38, .018), (1.46, .008), (1.55, .010))
    behind = curve((.70, .020), (.86, .050), (.96, .036), (1.10, .024), (1.30, .022), (1.46, .012), (1.55, .010))
    amount = (ahead * front ** 2 + behind * back ** 2 + beside * side ** 2)[:, None]
    trunk = w[:, :3].sum(1) + .7 * w[:, 3]
    out += away * amount * trunk[:, None]
    # Limbs: outwards from the bone. Inner thighs fill less, or the legs would grow into each other.
    limbs = [((5,), 5, 7, ((0, .052), (.45, .044), (1, .022))), ((7,), 7, 9, ((0, .022), (.3, .024), (1, .005))),
             ((11, 19), 11, 13, ((0, .024), (.45, .028), (1, .016))), ((13, 21), 13, 15, ((0, .016), (.3, .015), (1, .003)))]
    for bones, start, end, points in limbs:
        for k in (0, 1):
            a, b = joints[start + k], joints[end + k]
            axis = b - a
            t = (co - a) @ axis / (axis @ axis)
            off = co - a - np.outer(np.clip(t, 0, 1), axis)
            radial = off / np.maximum(np.linalg.norm(off, axis=1, keepdims=True), .015)
            grow = bump(np.clip(t, 0, 1), points)
            if start == 5:
                inner = np.clip(-radial[:, 2] * (1 if k else -1), 0, 1)
                grow = grow * (1 - .72 * inner)
            out += radial * (grow * sum(w[:, i + k] for i in bones))[:, None]
    return out

def relax(body, joints):
    """Even out the weights round the shoulders: abrupt ones pull the skin into strings when an arm goes up."""
    a, b, c = body["tri"].T
    pairs = np.unique(np.sort(np.concatenate([np.stack([a, b], 1), np.stack([b, c], 1), np.stack([c, a], 1)]), axis=1), axis=0)
    degree = np.bincount(pairs.ravel(), minlength=len(body["co"]))[:, None]
    near = np.minimum(np.linalg.norm(body["co"] - joints[11], axis=1), np.linalg.norm(body["co"] - joints[12], axis=1))
    amount = np.clip((.19 - near) / .06, 0, 1)[:, None] * .7
    for _ in range(10):
        total = np.zeros_like(body["w"])
        np.add.at(total, pairs[:, 0], body["w"][pairs[:, 1]])
        np.add.at(total, pairs[:, 1], body["w"][pairs[:, 0]])
        body["w"] += amount * (total / degree - body["w"])

def twist(piece, joints):
    """Hand part of each arm bone's weight to its far twist joint, growing along the bone."""
    for new, (bone, end) in TWIST.items():
        axis = joints[end] - joints[bone]
        t = np.clip(((piece["co"] - joints[bone]) @ axis / (axis @ axis) - .06) / .86, 0, 1)
        moved = piece["w"][:, bone] * t
        piece["w"][:, bone] -= moved
        piece["w"][:, new] += moved

def export(preset):
    rig = bpy.data.objects["RIG-" + preset]
    for col in bpy.data.collections:
        col.hide_viewport = False
    joints = np.array([space(rig.data.bones[name].head_local) for name in BONES])
    parts = {part: obj for part in BUDGET if (obj := bpy.data.objects.get(f"GEO-{preset}-{part}"))}
    assert len(parts) == (5 if preset == "male" else 7)
    rest = TRIANGLES - sum(BUDGET[part] for part in parts if BUDGET[part])
    pieces = [simplify(obj, part, rig, BUDGET[part] or rest) for part, obj in parts.items()]
    body = pieces[0]
    worn = [p for p in pieces if p["part"] in ("Shorts", "Sports bra", "Sports hem")]
    relax(body, joints)
    for piece in pieces:
        piece["d"][7] = filled(piece, joints)
    tuck(body, next(p for p in pieces if p["part"] == "Visor"))
    dress(body, worn)
    loosen(body, [p for p in pieces if p["part"].startswith("Sports")])
    recess(body, worn)
    vertices, indices = bytearray(), bytearray()
    for piece in pieces:
        twist(piece, joints)
        lookup = {}
        for face, material in zip(piece["tri"], piece["mat"]):
            for idx in face:
                key = int(idx), int(material)
                if key not in lookup:
                    bones = np.argsort(-piece["w"][idx])[:4]
                    share = piece["w"][idx][bones]
                    weights = np.round(share / share.sum() * 255).astype(int)
                    weights[0] += 255 - weights.sum()
                    bones = np.where(weights > 0, bones, 0)
                    morphs = [int(np.clip(round(x * k), -127, 127)) for d, k in zip(piece["d"], SCALE) for x in d[idx]]
                    lookup[key] = len(vertices) // 44
                    vertices.extend(struct.pack("<3h3bB4B4B24b2x", *(round(x * 16000) for x in piece["co"][idx]),
                                                *(round(x * 127) for x in unit(piece["no"][idx])), material, *bones, *weights, *morphs))
                indices.extend(struct.pack("<H", lookup[key]))
    count, triangles = len(vertices) // 44, len(indices) // 6
    assert count < 65536 and triangles < 18000, (count, triangles)
    path = OUT / f"athlete_{preset}.kzm"
    path.write_bytes(struct.pack("<4sHH", b"KZM5", count, triangles) + joints.astype("<f4").tobytes() + vertices + indices)
    # Independently decode the final stream before accepting the export.
    packed = path.read_bytes()
    points = list(struct.iter_unpack("<3h3bB4B4B24b2x", packed[236:236 + count*44]))
    assert len(points) == count and 1.76 < max(p[1] for p in points) / 16000 < 1.80
    assert all(sum(p[11:15]) == 255 and max(p[7:11]) < 23 for p in points)
    assert all(i[0] < count for i in struct.iter_unpack("<H", packed[236 + count*44:]))
    print(path, count, "vertices", triangles, "triangles", len(packed), "bytes")

for preset in ("male", "female"):
    export(preset)
