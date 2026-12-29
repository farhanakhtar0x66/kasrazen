"""Collects the results of ready.sh into StudioReady.kt."""
import collections
import pathlib
import sys

poses, results = map(pathlib.Path, sys.argv[1:])
bodies = [line for line in pathlib.Path("tools/motion/bodies.txt").read_text().splitlines() if line]
groups = [line.split() for line in (poses / "same.txt").read_text().splitlines()]
checked, failed = collections.Counter(), set()
for f in results.glob("*.txt"):
    for line in f.read_text().splitlines():
        state, name = line.split()
        checked[name] += 1
        if state == "fail":
            failed.add(name)
assert all(checked[g[0]] == len(bodies) for g in groups), "A check did not finish, see " + str(results)
ready = sorted(i for g in groups if g[0] not in failed for i in g)
lines, line = [], ""
for name in ready:
    if len(line) + len(name) > 118:
        lines.append(line.rstrip())
        line = ""
    line += name + " "
lines.append(line.rstrip())
body = "\n".join("        " + l for l in lines)
pathlib.Path("figure/src/main/kotlin/app/kasrazen/figure/StudioReady.kt").write_text(f'''package app.kasrazen.figure

/** Exercises the 3D athlete demonstrates, in any body, without passing through itself, its clothes, the floor or the equipment. */
object StudioReady {{
    operator fun contains(exerciseId: String) = exerciseId in ids

    // Written by tools/motion/ready.sh. Run it again after changing a demo, the skin or the athlete meshes.
    private val ids = """
{body}
    """.split(Regex("\\\\s+")).filterTo(HashSet()) {{ it.isNotEmpty() }}
}}
''')
print(f"{len(ready)} exercises ready, {len(groups) - len(failed)} of {len(groups)} demos clean in {len(bodies)} bodies")
