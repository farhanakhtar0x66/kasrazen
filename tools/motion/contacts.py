"""Check the surfaces the phone draws, triangle by triangle, for every studio motion.

Fails on limbs passing through each other, skin showing through clothes, torn joints and anything under the floor.
Poses come from ExportPoseCheck (see README.md). MOTIONS limits the run, STRIDE skips frames and PART=0/4 splits the work.
ready.sh runs it over the whole catalog and records which moves the athlete may demonstrate.
"""
import os
from pathlib import Path
import struct
import sys
import numpy as np
from mathutils.bvhtree import BVHTree

POSES = Path(os.getenv("POSES", "figure/build/pose-check"))
STRIDE = int(os.getenv("STRIDE", 4))
JOINTS = 19
VERTEX = np.dtype([
    ("pos", "<i2", 3), ("normal", "i1", 3), ("mat", "u1"),
    ("bone", "u1", 4), ("weight", "u1", 4), ("delta", "i1", (3, 3)), ("pad", "i1", 5),
])
LEFT, RIGHT = (11, 13, 15, 17, 19, 21), (12, 14, 16, 18, 20, 22)
PARTS = {"left arm": LEFT, "right arm": RIGHT, "left forearm": (13, 15, 17, 21), "right forearm": (14, 16, 18, 22),
         "left leg": (5, 7, 9), "right leg": (6, 8, 10), "left shin": (7, 9), "right shin": (8, 10), "head": (4,), "trunk": (0, 1, 2)}
PAIRS = [("left arm", "left leg"), ("left arm", "right leg"), ("right arm", "right leg"), ("right arm", "left leg"),
         ("left forearm", "trunk"), ("right forearm", "trunk"), ("left arm", "right arm"), ("left leg", "right leg"),
         ("left arm", "head"), ("right arm", "head"), ("left forearm", "shorts"), ("right forearm", "shorts"),
         ("left shin", "trunk"), ("right shin", "trunk"), ("left leg", "head"), ("right leg", "head")]
# Flesh gives where limbs press together. Deeper than this is a limb inside another.
TOUCH = float(os.getenv("TOUCH", .026))
GIVE = {"trunk": .030, "shorts": .030}  # Arms rest against the ribs and hips.
FLOOR = -.008
TORN = .075
RIPPED = .022  # Share of the clothes pulled to over 2.5 times their size. Loose shorts in a deep squat reach .013.
HOVER = .015  # A planted hand or foot no higher than this off what it stands on.
SPEARED = .030  # A bar presses into a lap or a shin.
PRESSED = .030  # Hips and backs sink a little into a bench or a wall.

def mesh(name):
    raw = (POSES / f"{name}.body").read_bytes()
    version, count, tris = struct.unpack_from("<4sHH", raw)
    assert version == b"KZM2" and VERTEX.itemsize == 32
    start = 8 + JOINTS * 12
    data = np.frombuffer(raw, dtype=VERTEX, offset=start, count=count)
    faces = np.frombuffer(raw, dtype="<u2", offset=start + count*32).reshape(tris, 3)
    # Skin that clothes always cover is not drawn.
    return data, faces[(data["mat"][faces] != 9).any(1)]

NAMES = {0: "hips", 1: "belly", 2: "chest", 3: "neck", 4: "head", 5: "thigh", 6: "thigh", 7: "shin", 8: "shin", 9: "foot", 10: "foot",
         11: "upper arm", 12: "upper arm", 13: "forearm", 14: "forearm", 15: "hand", 16: "hand", 17: "fingers", 18: "fingers",
         19: "elbow", 20: "elbow", 21: "wrist", 22: "wrist"}

def rest(vertices):
    return vertices["pos"].astype(np.float32) / 16000.

def frames_of(filename, count):
    """Every frame's positions, then its normals, as AthleteBody made them."""
    raw = np.fromfile(filename, dtype=np.dtype([("pos", "<i2", (count, 3)), ("normal", "i1", (count, 3))]))
    return raw

def areas(p, faces):
    return np.linalg.norm(np.cross(p[faces[:, 1]] - p[faces[:, 0]], p[faces[:, 2]] - p[faces[:, 0]]), axis=1)

def depth(points, tri, faces, other):
    """How far the crossing vertices of one part lie inside the other."""
    deepest = 0.
    for i in {int(k) for f in tri for k in faces[f]}:
        hit, normal, _, distance = other.find_nearest(points[i])
        if hit is not None and (np.array(points[i]) - np.array(hit)) @ np.array(normal) < 0:
            deepest = max(deepest, distance)
    return deepest

WAYS = [(1, .13, .07), (-1, .11, -.09), (.12, 1, .08), (-.1, -1, .06), (.09, .12, 1), (-.08, .1, -1)]

def inside(point, tree):
    """Skin all round, seen from behind. The surface has openings, at the wrists and between skin and clothes, so one way may miss."""
    behind = 0
    for way in WAYS:
        hit, normal, _, _ = tree.ray_cast(point.tolist(), way)
        behind += hit is not None and np.array(normal) @ np.array(way) > 0
    return behind >= 5

def speared(bar, tree):
    """How deep a bar runs inside the body: its axis, sampled every 2 cm, against the surface."""
    a, b = bar[:3], bar[3:]
    deepest = 0.
    for t in np.linspace(0, 1, max(2, int(np.linalg.norm(b - a) / .02))):
        q = a + (b - a) * t
        hit, _, _, distance = tree.find_nearest(q.tolist(), .25)
        if hit is not None and distance > deepest and distance > .02 and inside(q, tree):
            deepest = distance
    return deepest

def check(preset, motion, filename, stride=STRIDE, quiet=False):
    data, faces = mesh(preset)
    primary, material = data["bone"][:, 0], data["mat"][faces]
    skin = (material == 0).all(1)
    region = {k: faces[np.isin(primary[faces], b).all(axis=1) & skin].tolist() for k, b in PARTS.items()}
    region["shorts"] = faces[np.isin(material, (0, 9), invert=True).all(1) & np.isin(primary[faces], (0, 1, 5, 6)).all(1)].tolist()
    give = float((POSES / f"{preset}.give").read_text())  # Soft bodies press deeper.
    # Shorts count as legs: their weights are shared by the pelvis, trunk and both thighs.
    still = areas(rest(data), faces)
    limbs = skin & np.isin(primary[faces], (11, 12, 13, 14, 19, 20, 21, 22)).all(axis=1) & (still > 1e-6)
    sewn = faces[np.isin(material, (0, 9), invert=True).all(1)]
    seams = np.concatenate([sewn[:, [0, 1]], sewn[:, [1, 2]], sewn[:, [2, 0]]])
    made = np.linalg.norm(rest(data)[seams[:, 0]] - rest(data)[seams[:, 1]], axis=1)
    seams, made = seams[made > .003], made[made > .003]
    frames = frames_of(filename, len(data))
    solid = Path(filename).with_suffix(".solid")
    boxes = [np.array(list(map(float, line.split()))) for line in solid.read_text().splitlines()] if solid.exists() else []
    stands = np.loadtxt(Path(filename).with_suffix(".stands"), ndmin=2)
    ends = [np.isin(primary, b) for b in ((15, 17), (16, 18), (9,), (10,))]
    hover = (0, 0., "")
    lines = Path(filename).with_suffix(".bars").read_text().splitlines()
    bars = [np.array(list(map(float, line.split()))) for line in lines]
    whole = [i for i, f in enumerate(faces) if np.isin(primary[f], (0, 1, 2, 3, 4, 5, 6, 7, 8)).all()] if bars else []
    whole = faces[whole].tolist()
    spear = (0, 0.)
    issues, lowest, torn, stuck, ripped = {}, (0, 1., ""), (0, 0.), (0, 0., ""), (0, 0.)
    for index in range(0, len(frames), stride):
        p = frames[index]["pos"].astype(np.float32) / 8000.
        points = p.tolist()
        trees = {k: BVHTree.FromPolygons(points, v, all_triangles=True) for k, v in region.items()}
        for a, b in PAIRS:
            hit = [(x, y) for x, y in trees[a].overlap(trees[b]) if not set(region[a][x]) & set(region[b][y])]
            if hit:
                deep = max(depth(points, {x for x, _ in hit}, region[a], trees[b]), depth(points, {y for _, y in hit}, region[b], trees[a]))
                if deep > max(TOUCH, GIVE.get(b, 0)) + give * (1.6 if b in ("trunk", "shorts") else 1):
                    issues.setdefault(f"{a} in {b}", []).append((index, deep))
        if bars:
            tree = BVHTree.FromPolygons(points, whole, all_triangles=True)
            for bar in bars:
                deep = speared(bar, tree)
                if deep > spear[1]:
                    spear = (index, deep)
        for k, end in enumerate(ends):
            gap = float(p[end, 1].min()) - stands[index][k] if not np.isnan(stands[index][k]) else 0.
            if gap > hover[1]:
                hover = (index, gap, ("left hand", "right hand", "left foot", "right foot")[k])
        low = int(p[:, 1].argmin())
        if p[low, 1] < lowest[1]:
            lowest = (index, float(p[low, 1]), NAMES[int(primary[low])])
        for x0, x1, y0, y1, z0, z1 in boxes:
            sides = np.stack([p[:, 0] - x0, x1 - p[:, 0], p[:, 1] - y0, y1 - p[:, 1], p[:, 2] - z0, z1 - p[:, 2]])
            worst = int(sides.min(0).argmax())
            if sides[:, worst].min() > stuck[1]:
                stuck = (index, float(sides[:, worst].min()), NAMES[int(primary[worst])])
        # Flattened or stretched skin on the arms: the sign of a turn taken by one ring of vertices.
        ratio = areas(p, faces)[limbs] / still[limbs]
        bad = float(((ratio < .3) | (ratio > 3)).mean())
        if bad > torn[1]:
            torn = (index, bad)
        now = np.linalg.norm(p[seams[:, 0]] - p[seams[:, 1]], axis=1)
        rip = float(((now > made * 2.5) & (now > made + .02)).mean())
        if rip > ripped[1]:
            ripped = (index, rip)
    report = [f"{k}: {len(v)} samples, worst {max(x[1] for x in v)*1000:.0f} mm at frame {max(v, key=lambda x: x[1])[0]}" for k, v in issues.items()]
    if lowest[1] < FLOOR and not solid.with_name(motion + ".deep").exists():
        report.append(f"{lowest[2]} under the floor: {lowest[1]*1000:.0f} mm at frame {lowest[0]}")
    if spear[1] > SPEARED + give:
        report.append(f"bar through the body: {spear[1]*1000:.0f} mm at frame {spear[0]}")
    if hover[1] > HOVER:
        report.append(f"{hover[2]} in the air: {hover[1]*1000:.0f} mm at frame {hover[0]}")
    if stuck[1] > PRESSED + give:
        report.append(f"{stuck[2]} inside a box or wall: {stuck[1]*1000:.0f} mm at frame {stuck[0]}")
    if torn[1] > TORN:
        report.append(f"torn arm skin: {torn[1]*100:.1f}% of triangles at frame {torn[0]}")
    if ripped[1] > RIPPED:
        report.append(f"torn clothes: {ripped[1]*100:.1f}% of seams at frame {ripped[0]}")
    if report or not quiet:
        print(preset, motion, len(frames), "frames", "ok" if not report else "", f"(lowest {lowest[1]*1000:.0f} mm, arm skin {torn[1]*100:.1f}%)", flush=True)
        for line in report:
            print("   ", line, flush=True)
    return report

if __name__ == "__main__":
    wanted = set(filter(None, os.getenv("MOTIONS", "").split(",")))
    files = [f for f in sorted(POSES.glob("*.bin")) if not wanted or f.stem.split("_", 1)[1] in wanted]
    assert files, "No poses: run ExportPoseCheck first"
    part, parts = map(int, os.getenv("PART", "0/1").split("/"))
    files = files[part::parts]
    failed = [f.stem for f in files if check(*f.stem.split("_", 1), f, quiet=bool(os.getenv("QUIET")))]
    if os.getenv("RESULTS"):
        Path(os.environ["RESULTS"]).write_text("".join(f"{'fail' if f.stem in failed else 'pass'} {f.stem.split('_', 1)[1]}\n" for f in files))
        sys.exit()
    assert not failed, f"{len(failed)} of {len(files)} motions need work, see above"
