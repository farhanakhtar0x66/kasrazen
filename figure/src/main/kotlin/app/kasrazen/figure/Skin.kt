package app.kasrazen.figure

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private operator fun Quat.times(b: Quat) = Quat(
    w * b.w - x * b.x - y * b.y - z * b.z,
    w * b.x + x * b.w + y * b.z - z * b.y,
    w * b.y + y * b.w + z * b.x - x * b.z,
    w * b.z + z * b.w + x * b.y - y * b.x,
)

private fun axis(axis: V, a: Float): Quat {
    val s = sin(a * .5f)
    return Quat(cos(a * .5f), axis.x * s, axis.y * s, axis.z * s)
}

private fun align(a: V, b: V): Quat {
    val u = a.norm()
    val v = b.norm()
    val d = (u dot v).coerceIn(-1f, 1f)
    if (d < -.99999f) {
        val normal = (u cross V.Z).let { if (it.len < .01f) u cross V.X else it }.norm()
        return Quat(0f, normal.x, normal.y, normal.z)
    }
    val n = u cross v
    return Quat(1f + d, n.x, n.y, n.z).normalized()
}

private fun Quat.inverse() = Quat(w, -x, -y, -z)

/** The angle of [q] about the unit [axis], −180..180 degrees in radians. */
private fun twistOf(q: Quat, axis: V): Float {
    val a = 2f * atan2(q.x * axis.x + q.y * axis.y + q.z * axis.z, q.w)
    return if (a > PI_F) a - 2 * PI_F else if (a < -PI_F) a + 2 * PI_F else a
}

private const val PI_F = Math.PI.toFloat()

/** Reusable dual-quaternion palette. The GPU blends four influences per vertex in a single draw. */
class Skin(private val mesh: AthleteMesh) {
    val rotations = FloatArray(AthleteMesh.BONES * 4)
    val duals = FloatArray(AthleteMesh.BONES * 4)
    var flexion: Float = 0f
        private set
    /** Left and right hand: 1 is a flat palm, or a closed fist. */
    val flat = FloatArray(2)
    val fist = FloatArray(2)
    /** 1 folds in every finger but the first and the thumb. */
    val tuck = FloatArray(2)
    /** Where a bar runs through each closed hand. */
    val grips = arrayOf(V.ZERO, V.ZERO)
    /** Where the ankles ended up, and the middle of the back with the way it faces: for what is worn there. */
    val soles = arrayOf(V.ZERO, V.ZERO)
    /** From each ankle up the shin, and how thick the shin is there. */
    val shins = arrayOf(V.Y, V.Y)
    var back = V.ZERO; private set
    var backWay = V.X; private set
    private val rest = mesh.rest
    private val wideFrame = kotlin.math.abs(rest[9].z) > .16f

    private val straight = Array(AthleteMesh.JOINTS) { i ->
        if (i in 5..8 || i in 15..16) align(rest[i + 2] - rest[i], -V.Y) else Quat(1f, 0f, 0f, 0f)
    }

    /** Vertices that touch the floor first, relative to their joint: soles and toes, and the palms with flat fingers. */
    private fun contact(bones: IntRange, pivot: V, minWeight: Int, flatten: Boolean): List<V> = buildList {
        val b = mesh.vertices
        for (i in 0 until b.limit() step AthleteMesh.STRIDE) {
            if (b.get(i + 10).toInt() !in bones || (b.get(i + 14).toInt() and 255) < minWeight) continue
            var p = v(b.getShort(i) / 16000f, b.getShort(i + 2) / 16000f, b.getShort(i + 4) / 16000f) - pivot
            if (flatten) p += v(b.get(i + 18), b.get(i + 19), b.get(i + 20)) * (1f / FLAT)
            add(p)
        }
    }
    /** The outermost points round each joint's flesh: enough to know how low it reaches. */
    private val outline = Array(AthleteMesh.BONES) { bone ->
        if (bone in 9..10 || bone in 15..18) return@Array emptyList<V>()
        val all = contact(bone..bone, if (bone < AthleteMesh.JOINTS) rest[bone] else rest[bone - 8], 60, false)
        val ways = (0 until 72).map { k -> val y = 1 - (k + .5f) / 36f; val r = sqrt(1 - y * y); val a = k * 2.39996f; V(r * kotlin.math.cos(a), y, r * sin(a)) }
        if (all.isEmpty()) emptyList() else ways.map { d -> all.maxBy { it dot d } }.distinct()
    }
    private fun lowest(bone: Int, joint: V, q: Quat): Float {
        val up = q.inverse().rotate(V.Y)
        return joint.y + (outline[bone].minOfOrNull { it dot up } ?: 0f)
    }
    /** How far a bound joint's flesh is under the floor. */
    private fun sunk(slot: Int): Float {
        val p = slot * 4
        val q = Quat(rotations[p + 3], rotations[p], rotations[p + 1], rotations[p + 2])
        val up = q.inverse().rotate(V.Y)
        val pivot = if (slot < AthleteMesh.JOINTS) rest[slot] else rest[slot - 8]
        // The dual part holds where the joint went: t = 2 · dual · conjugate(q).
        val x = duals[p]; val y = duals[p + 1]; val z = duals[p + 2]; val w = duals[p + 3]
        val ty = 2f * (-w * q.y + y * q.w - z * q.x + x * q.z)
        return -(ty + q.rotate(pivot).y + (outline[slot].minOfOrNull { it dot up } ?: return 0f))
    }
    private val feet = Array(2) { contact(9 + it..9 + it, rest[9 + it], 225, false) }
    private val palms = Array(2) { side -> contact(15 + side..18 + side, rest[15 + side], 200, true).filter { (it.z > -rest[15 + side].z) == (side == 1) } }

    /** The tip of each first finger, foremost of the fingers and shorter than the middle one. */
    private val firsts = Array(2) { side -> contact(17 + side..17 + side, rest[15 + side], 200, true).let { all -> val x = all.maxOf { it.x }; all.filter { it.x > x - .010f } } }

    /** How far the joint sits off a surface facing [up] when [points] rest on it. */
    private fun resting(points: List<V>, rotation: Quat, up: V = V.Y): Float {
        val local = rotation.inverse().rotate(up)
        return -points.minOf { it dot local }
    }

    /** The palm's facing in the rest pose, and what a fist holds, relative to the wrist (see the "Fist" shape in tools/motion/mobile.py). */
    private val palmDir = Array(2) { straight[15 + it].inverse().rotate(V(0f, 0f, 1f - it * 2f)) }
    private val held = Array(2) { i ->
        val reach = rest[17 + i] - rest[15 + i]
        reach + reach.norm() * .004f + palmDir[i] * (BAR + .010f)
    }

    /** Turns the rest hand so its fingers point along [fingers] and its palm faces [palm]. */
    private fun aim(i: Int, fingers: V, palm: V): Quat {
        val n = (palm - fingers * (palm dot fingers)).norm()
        val s = i * 2f - 1f
        return Quat.of(Frame((fingers cross n) * s, -fingers, n * -s)) * straight[15 + i]
    }

    /** The ground under a foot: the floor, or the box it stands on. */
    private fun ground(at: V, props: List<Prop>): Float? {
        val box = props.filterIsInstance<Prop.Block>().filter { at.y > it.y - .02f && at.x in it.x0 - .04f..it.x1 + .04f && at.z in it.z0 - .04f..it.z1 + .04f }
        for (slope in props) if (slope is Prop.Slope) return slope.at(at.x)
        return box.maxOfOrNull { it.y } ?: if (Prop.Floor in props) 0f else null
    }

    private fun footContact(side: Int, ankle: V, toe: V, rotation: Quat, ground: Float): V {
        val height = resting(feet[side], rotation) + ground
        // A foot in the ground always comes up. One just above it only settles when it is a planted heel or toe.
        val planted = ankle.y - ground < .10f || toe.y - ground < .034f
        return if (ankle.y < height || planted && ankle.y - height < .052f) ankle.withY(height) else ankle
    }

    /** The middle joint of a limb whose end moved from [end] to [now]: the same bend, turned and scaled to fit. */
    private fun carry(root: V, mid: V, end: V, now: V): V {
        val was = end - root
        return root + align(was, now - root).rotate(mid - root) * ((now - root).len / was.len.coerceAtLeast(.01f))
    }

    /** The elbow for a hand that is not where the pose had it: the bones keep their length and the elbow its side. */
    private fun reach(root: V, mid: V, end: V, now: V): V {
        val side = align(end - root, now - root).rotate(mid - root)
        // Out of reach, the arm is straight and gives a little. It eases into straight, or the elbow would pop.
        val full = Dims.ARM - .001f; val soft = .015f; val far0 = (now - root).len
        val used = if (far0 < full - soft) far0 else full - soft * kotlin.math.exp(-(far0 - full + soft) / soft)
        val far = far0 / used
        // An arm whose hand stays where it was asked to be keeps the elbow it was given.
        val moved = ((now - end).len / .03f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        if (moved <= 0f) return mid
        return (root + (Rig.twoBone(root, root + (now - root) * (1f / far), Dims.UPPER_ARM, Dims.FOREARM, side).first - root) * far).let { lerp(carry(root, mid, end, now), it, moved) }
    }

    /** This body's half depth (front, back) and half width at eight heights from the hips up, and its thigh's radius along the bone. */
    private val girth = Array(3) { FloatArray(LEVELS) }
    private val thigh = FloatArray(LEVELS)

    init {
        val b = mesh.vertices
        val reach = Array(4) { Array(LEVELS) { ArrayList<Float>() } }
        for (i in 0 until b.limit() step AthleteMesh.STRIDE) {
            val bone = b.get(i + 10).toInt()
            val p = v(b.getShort(i) / 16000f, b.getShort(i + 2) / 16000f, b.getShort(i + 4) / 16000f)
            val level = ((p.y - rest[0].y + .10f) / .50f * LEVELS).toInt()
            if (level in 0 until LEVELS && (bone <= 2 || b.get(i + 9).toInt() != 0 && bone in 5..6)) {
                if (p.x > 0) reach[0][level] += p.x else reach[1][level] += -p.x
                reach[2][level] += kotlin.math.abs(p.z)
            }
            if (bone in 5..6) {
                val line = rest[bone + 2] - rest[bone]
                val t = ((p - rest[bone]) dot line) / (line dot line)
                if (t in 0f..1f) reach[3][(t * (LEVELS - 1)).roundToInt()] += (p - rest[bone] - line * t).len
            }
        }
        fun List<Float>.near(share: Float, otherwise: Float) = if (size < 4) otherwise else sorted()[(size * share).toInt().coerceAtMost(size - 1)]
        for (l in 0 until LEVELS) {
            for (k in 0..2) girth[k][l] = reach[k][l].near(.95f, if (l > 0) girth[k][l - 1] else .15f)
            thigh[l] = reach[3][l].near(.94f, if (l > 0) thigh[l - 1] else .09f)
        }
    }

    /** The lower shin's radius, a hand above the ankle. */
    val ankle: Float = run {
        val b = mesh.vertices; val line = rest[9] - rest[7]; val r = ArrayList<Float>()
        for (i in 0 until b.limit() step AthleteMesh.STRIDE) if (b.get(i + 10).toInt() == 7) {
            val p = v(b.getShort(i) / 16000f, b.getShort(i + 2) / 16000f, b.getShort(i + 4) / 16000f) - rest[7]
            val t = (p dot line) / (line dot line)
            if (t in .72f..0.90f) r += (p - line * t).len
        }
        if (r.isEmpty()) .05f else r.sorted()[(r.size * .85f).toInt()]
    }

    /** Half the body's width where it passes between bars. */
    val hipWidth = (0..3).maxOf { girth[2][it] }

    private fun FloatArray.along(t: Float): Float {
        val x = t.coerceIn(0f, 1f) * (size - 1); val i = x.toInt().coerceAtMost(size - 2)
        return lerp(this[i], this[i + 1], x - i)
    }

    /** How far [p] has to move to clear the hips, ribs and thighs, which are fuller than the rig's. [r] is the limb's own radius. */
    private fun clear(p: V, fr: Frame, s: Skeleton, side: Int, r: Float, thighs: Boolean = true): V {
        val l = fr.toLocal(p - s.pelvis)
        var out = V.ZERO
        if (l.y > -.10f && l.y < .40f) {
            val level = (l.y + .10f) / .50f
            val a = girth[if (l.x > 0) 0 else 1].along(level) + r; val b = girth[2].along(level) + r
            val e = sqrt(l.x * l.x / (a * a) + l.z * l.z / (b * b))
            if (e < 1f) {
                // Fades at both ends, so a hand passing the hips does not jump.
                val fade = minOf((l.y + .10f) / .06f, (.40f - l.y) / .06f, 1f)
                val z = if (l.z * side < .02f) side * .02f else l.z
                val k = 1f / sqrt(l.x * l.x / (a * a) + z * z / (b * b)).coerceAtLeast(.05f)
                out = fr.toWorld(V(l.x * k - l.x, 0f, z * k - l.z)) * fade
            }
        }
        if (thighs) for (i in 0..1) {
            val q = p + out
            val bone = s.knee[i] - s.hip[i]
            val t = ((q - s.hip[i]) dot bone) / (bone dot bone)
            if (t < .12f || t > 1f) continue
            val off = q - (s.hip[i] + bone * t)
            val need = thigh.along(t) + r
            if (off.len < need) out += (if (off.len < .01f) fr.r * side.toFloat() else off.norm()) * ((need - off.len) * minOf((t - .12f) / .1f, 1f))
        }
        return out
    }

    /** The nearest a heel comes to its hip: a full thigh and calf press together sooner. */
    private val folded = thigh.along(.5f) * 2.82f

    /** A free foot no closer to the hip than the leg folds, its shin clear of the belly. */
    private fun freeFoot(hip: V, knee: V, ankle: V, fr: Frame, s: Skeleton, side: Int): V {
        val r = thigh.along(.5f) * .55f
        var a = ankle
        repeat(2) {
            val mid = lerp(Rig.twoBone(hip, a, Dims.THIGH, Dims.SHIN, knee - hip).first, a, .6f)
            val end = clear(a, fr, s, side, r, false); val half = clear(mid, fr, s, side, r, false)
            a += if (end.len > half.len) end else half
            val d = a - hip
            if (d.len < folded) a = hip + (if (d.len < .02f) fr.f else d.norm()) * folded
        }
        return a
    }

    /** A foot on its way over the edge of a box: a leg too full to fold that far reaches out in front, not down into the box. */
    private fun overBox(hip: V, wanted: V, foot: V, props: List<Prop>): V {
        var out = foot
        for (box in props) if (box is Prop.Block && foot.x in box.x0 - .24f..box.x1 && foot.x > hip.x - .05f && foot.y < wanted.y) {
            val w = ((wanted.y - box.y - .06f) / .08f).coerceIn(0f, 1f)
            val drop = hip.y - wanted.y
            val x = hip.x + kotlin.math.sqrt(maxOf(0f, folded * folded - drop * drop))
            if (w > 0f) out = lerp(foot, wanted.copy(x = maxOf(x, foot.x)), w)
        }
        return out
    }

    /** Swings an elbow round the line from shoulder to hand, no further than it takes to clear the floor and the ribs. */
    private fun freeElbow(shoulder: V, elbow: V, hand: V, fr: Frame, s: Skeleton, side: Int, floor: Boolean): V {
        // The elbow itself, and the forearm half way down, which is what meets a fuller waist.
        fun cost(e: V) = maxOf(if (floor) ELBOW - e.y else 0f, clear(e, fr, s, side, .046f).len, clear(lerp(e, hand, .4f), fr, s, side, .044f).len * .8f)
        var best = elbow; var least = cost(elbow)
        if (least < .004f) return elbow
        val line = (hand - shoulder).norm()
        for (step in 1..17) for (sign in intArrayOf(-side, side)) {
            fun at(deg: Float) = shoulder + axis(line, rad(deg * sign)).rotate(elbow - shoulder)
            val e = at(step * 10f)
            val c = cost(e)
            if (c < .004f) {
                // Just far enough and no more, so that it moves with the body and not in steps.
                var low = step * 10f - 10f; var high = step * 10f
                repeat(5) { val m = (low + high) / 2; if (cost(at(m)) < .004f) high = m else low = m }
                return at(high)
            }
            if (c < least - .004f) { least = c; best = e }
        }
        return if (floor && best.y < ELBOW) best.withY(ELBOW) else best
    }

    private val armDir = Array(6) { (rest[13 + it] - rest[11 + it]).norm() }
    /** The axis each elbow folds about, square to the upper arm, from the slight bend of the rest pose. */
    private val hinge = Array(2) { (armDir[it] cross armDir[it + 2]).norm() }

    private fun bind(i: Int, joint: V, q: Quat, pivot: V = rest[i]) {
        val t = (joint - q.rotate(pivot)) * .5f
        val p = i * 4
        rotations[p] = q.x
        rotations[p + 1] = q.y
        rotations[p + 2] = q.z
        rotations[p + 3] = q.w
        duals[p] = t.x * q.w + t.y * q.z - t.z * q.y
        duals[p + 1] = t.y * q.w + t.z * q.x - t.x * q.z
        duals[p + 2] = t.z * q.w + t.x * q.y - t.y * q.x
        duals[p + 3] = -(t.x * q.x + t.y * q.y + t.z * q.z)
    }

    /** Hips bend in the torso plane, with abduction applied separately. */
    private fun swing(d: V, restIndex: Int): Quat {
        val sagittal = sqrt(d.x * d.x + d.y * d.y)
        val pitch = if (sagittal > .0001f) atan2(d.x, -d.y) else 0f
        return axis(V.Z, pitch) * axis(V.X, -atan2(d.z, sagittal)) * straight[restIndex]
    }

    /** Binds a limb bone between two joints, splitting the small difference in length between its ends. */
    private fun span(bone: Int, from: V, to: V, q: Quat, slot: Int = bone) =
        bind(slot, (from + to - q.rotate(rest[bone + 2] - rest[bone])) * .5f, q, rest[bone])

    /**
     * One arm. The upper arm takes the shortest turn from rest, then rolls to face the elbow's fold; the forearm only
     * folds; the hand's turn runs along the forearm. Each roll is spread between a bone and its twist joint, so no
     * ring of skin takes it all.
     */
    private fun arm(i: Int, torso: Quat, shoulder: V, elbow: V, hand: V, palm: Quat?, weight: Float): Quat {
        val upperDir = (elbow - shoulder).norm()
        val foreDir = (hand - elbow).norm()
        val base = torso * align(armDir[i], torso.inverse().rotate(upperDir))
        val fold = upperDir cross foreDir
        // A nearly straight arm has no fold to face, so the roll fades in as the elbow bends.
        val bend = ((fold.len - .20f) / .36f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        val from = base.rotate(hinge[i])
        val roll = if (bend > 0f) atan2((from cross fold.norm()) dot upperDir, from dot fold.norm()) * bend else 0f
        // The shoulder takes half the roll and the length of the upper arm the rest: all in one place, the skin pulls into strings.
        // Near half a turn either way round is as good, so there the shoulder takes none: it would flip from one to the other.
        val share = ((Math.PI.toFloat() - kotlin.math.abs(roll)) / .9f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        val root = axis(upperDir, roll * .5f * share) * base
        val upper = axis(upperDir, roll) * base
        val fore = upper * align(armDir[i + 2], upper.inverse().rotate(foreDir))
        span(11 + i, shoulder, elbow, root)
        span(11 + i, shoulder, elbow, upper, 19 + i)
        val relaxed = fore * align(armDir[i + 4], armDir[i + 2])
        val turned = if (palm == null) relaxed else Quat.slerp(relaxed, palm, weight)
        val turn = twistOf(turned * relaxed.inverse(), foreDir)
        // A forearm turns about its length, not at the elbow.
        span(13 + i, elbow, hand, fore)
        span(13 + i, elbow, hand, axis(foreDir, turn) * fore, 21 + i)
        return turned
    }

    fun update(p: Pose, s: Skeleton, props: List<Prop>) {
        val lift = trunk(p, s, props)
        limbs(p, if (lift == V.ZERO) s else s.moved(lift), s, props)
    }

    /** The upper back's bend: the pose's, and the stoop of an older body. */
    private fun chestBend(p: Pose) = axis(V.Z, p.arch * .24f - mesh.physique.stoop * .16f)

    private fun upper(p: Pose, s: Skeleton, i: Int): V {
        val high = Quat.of(p.frame) * chestBend(p)
        return (s.shoulder[0] + s.shoulder[1]) * .5f + high.rotate(rest[i] - (rest[11] + rest[12]) * .5f)
    }

    /** Binds the hips to the head. Returns how far the whole figure was moved to lie on the floor or lean on a wall, not in it. */
    private fun trunk(p: Pose, s: Skeleton, props: List<Prop>): V {
        val q = Quat.of(p.frame)
        val center = (s.hip[0] + s.hip[1]) * .5f
        val origin = (rest[5] + rest[6]) * .5f
        val legBend = (0..1).sumOf {
            val dir = p.frame.toLocal(s.knee[it] - s.hip[it]).norm()
            atan2(dir.x, -dir.y).coerceIn(0f, 2.4f).toDouble()
        }.toFloat() * .5f
        flexion = ((legBend - .8f) / 1.45f).coerceIn(0f, 1f)
        val turns = arrayOf(q * axis(V.Z, legBend * .22f), q * axis(V.Z, -p.arch * .24f), q * chestBend(p), Quat.IDENTITY, Quat.IDENTITY)
        val at = arrayOf(center + turns[0].rotate(rest[0] - origin), center + turns[1].rotate(rest[1] - origin), upper(p, s, 2), upper(p, s, 3), V.ZERO)
        fun head(extra: Float) {
            turns[4] = q * axis(V.Z, -rad(p.nod + extra))
            turns[3] = Quat.slerp(turns[2], turns[4], .55f)
            at[4] = at[3] + turns[4].rotate(rest[4] - rest[3])
        }
        head(0f)
        var lift = 0f
        if (Prop.Floor in props) {
            lift = (-(0..2).minOf { lowest(it, at[it], turns[it]) }).coerceIn(0f, .32f)
            // A head lying on the floor tips up at the neck, whichever way is shorter.
            fun low() = lowest(4, at[4], turns[4]) + lift
            if (low() < -.001f) {
                val best = (1..12).flatMap { listOf(it * 4f, it * -4f) }.firstOrNull { head(it); low() >= -.001f }
                if (best == null) {
                    // Too low to tip clear, as in the middle of a roll: the whole figure comes up.
                    head(0f)
                    lift = (lift - low()).coerceAtMost(.30f)
                }
            }
        }
        // Upper back on a bench: a fuller one lies higher.
        for (prop in props) if (prop is Prop.Block && at[2].y > prop.y && at[2].x in prop.x0 - .16f..prop.x1)
            lift = maxOf(lift, (prop.y - .012f - minOf(lowest(2, at[2], turns[2]), lowest(4, at[4], turns[4]), if (at[1].x > prop.x0) lowest(1, at[1], turns[1]) else 9f)).coerceAtMost(.24f))
        // A fuller back or seat meets a wall or the side of a bench sooner.
        fun edge(way: V, below: Float) = (0..2).maxOf { i -> val local = turns[i].inverse().rotate(way); if (at[i].y > below) -9f else (at[i] dot way) + (outline[i].maxOfOrNull { it dot local } ?: 0f) }
        var slide = 0f
        for (prop in props) when (prop) {
            is Prop.Wall -> if (s.pelvis.x > prop.x) slide = maxOf(slide, prop.x + edge(-V.X, 9f)) else slide = minOf(slide, prop.x - edge(V.X, 9f))
            // A rope hangs in front of the belly.
            is Prop.Pole -> if (prop.rope) slide = minOf(slide, prop.x - .02f - edge(V.X, 9f))
            is Prop.Block -> if (!prop.legs && s.pelvis.y < prop.y + .10f && s.pelvis.x > prop.x1) slide = maxOf(slide, prop.x1 + edge(-V.X, prop.y + .05f))
            else -> Unit
        }
        val move = V(slide.coerceIn(-.24f, .14f), lift, 0f) + besideBars(p, s, props)
        for (i in 0..4) bind(i, at[i] + move, turns[i])
        return move
    }

    /** The height each hand then each foot stands at, or NaN for one in the air. For the checks. */
    val stands = FloatArray(4)

    /** [s] is where the body ended up, [set] the pose as drawn up: hands and feet that stand on something stay where that is. */
    /** How far the body moves so that a bar passes in front of its chest and belly, or behind its back, and not through. */
    private fun besideBars(p: Pose, s: Skeleton, props: List<Prop>): V {
        var out = V.ZERO
        for (bar in props) if (bar is Prop.Bar) {
            // Hanging by the knees: fuller legs sit higher on the bar.
            val pit = (s.knee[0] + s.knee[1]) * .5f - v(bar.x, bar.y, s.pelvis.z)
            if (kotlin.math.abs(pit.x) < .14f && pit.y in -.02f..0.20f && s.pelvis.y < bar.y && s.chest.y < bar.y && s.wrist.none { kotlin.math.abs(it.x - bar.x) < .2f && kotlin.math.abs(it.y - bar.y) < .2f }) {
                // The bar lies in the fold: behind the thigh, under the calf.
                val hip = (s.hip[0] + s.hip[1]) * .5f; val knee = (s.knee[0] + s.knee[1]) * .5f; val foot = (s.ankle[0] + s.ankle[1]) * .5f
                val side = if (foot.x < knee.x) 1f else -1f
                val at = lerp(hip.x, knee.x, ((bar.y - hip.y) / (knee.y - hip.y)).coerceIn(0f, 1f)) - bar.x
                val over = thigh.along(.80f) + BAR + .004f - at * side
                val rise = thigh.along(.95f) * .95f + BAR - (pit.y - over * .45f)
                out += V(over * side, maxOf(0f, rise), 0f); continue
            }
            val l = p.frame.toLocal(v(bar.x, bar.y, s.pelvis.z) - s.pelvis)
            if (l.y < -.32f || l.y > .96f || kotlin.math.abs(l.x) > .55f || kotlin.math.abs(p.frame.r.z) < .5f) continue
            val front = l.x > 0
            // Chest and belly as measured, then the neck and face.
            val body = girth[if (front) 0 else 1].along((l.y + .10f) / .50f); val face = .117f * mesh.physique.head + mesh.physique.stoop * .022f
            val need = lerp(body, face, ((l.y - .44f) / .08f).coerceIn(0f, 1f)) + BAR + .006f
            // Eases in above the head and below the hips.
            val near = minOf((l.y + .32f) / .10f, (.96f - l.y) / .12f, 1f)
            val short = (need - kotlin.math.abs(l.x)) * near
            if (short > 0f) out += p.frame.f * (if (front) -short else short)
        }
        return if (out.len > .46f) out.norm() * .46f else out
    }

    private fun limbs(p: Pose, s: Skeleton, set: Skeleton, props: List<Prop>) {
        val fr = p.frame
        val q = Quat.of(fr)
        val center = (s.hip[0] + s.hip[1]) * .5f
        for (i in 0..1) {
            val side = i * 2 - 1
            val hip = center + fr.r * rest[i + 5].z
            val under = ground(set.ankle[i], props)
            val height = minOf(set.ankle[i].y - .075f, set.toe[i].y) - (under ?: -9f)
            val stood = ((.10f - height) / .06f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
            val ankle = lerp(s.ankle[i], set.ankle[i], stood)
            val toe = set.toe[i] - set.ankle[i]
            stands[2 + i] = if (height < .02f) under!! + maxOf(0f, height) else Float.NaN
            val forward = v(.17, -.05, (if (wideFrame) .048 else .026) * side)
            val ground = ground(ankle, props)
            val flatFoot = kotlin.math.abs(toe.y + .05f) < .009f && ankle.y - (ground ?: 0f) < .09f && fr.u.y > .5f
            val grade = props.firstNotNullOfOrNull { (it as? Prop.Slope)?.grade } ?: 0f
            val foot = if (flatFoot) axis(V.Z, atan2(grade, 1f)) * axis(V.Y, atan2(forward.z, forward.x) - atan2(toe.z, toe.x))
                else q * align(forward, fr.toLocal(toe))
            val free = if (ankle.y - (ground ?: -1f) < .13f) ankle else overBox(s.hip[i], ankle, freeFoot(s.hip[i], s.knee[i], ankle, fr, s, side), props)
            val planted = if (ground == null) free else footContact(i, free, free + toe, foot, ground)
            val bent = if (free == ankle) s.knee[i] else Rig.twoBone(s.hip[i], free, Dims.THIGH, Dims.SHIN, s.knee[i] - s.hip[i]).first
            val knee = carry(s.hip[i], bent, free, planted).let { if (Prop.Floor in props && it.y < KNEE) it.withY(KNEE) else it }
            fun leg(knee: V, ankle: V) {
                span(5 + i, hip, knee, q * swing(fr.toLocal(knee - hip), 5 + i))
                span(7 + i, knee, ankle, q * swing(fr.toLocal(ankle - knee), 7 + i))
            }
            leg(knee, planted)
            if (Prop.Floor in props) {
                // A fuller leg rests higher: first the knee comes up, then, for a calf lying flat, the ankle.
                val up = maxOf(sunk(5 + i), sunk(7 + i))
                if (up > .002f) {
                    leg(knee + V.Y * up, planted)
                    val calf = sunk(7 + i)
                    if (calf > .004f) leg(knee + V.Y * up, planted + V.Y * minOf(calf * 1.5f, .05f))
                }
            }
            bind(9 + i, planted, foot)
            soles[i] = planted
            shins[i] = (knee - planted).norm()
        }
        val spine = v(-girth[1].along(.72f), .26, 0)
        back = s.pelvis + fr.toWorld(spine); backWay = -fr.f
        for (i in 0..1) {
            val side = i * 2 - 1
            // A hand that can reach the raised foot holds it. On a body that cannot, it stays by the hip.
            val foot = if (p.grasp == side || kotlin.math.abs(p.grasp) == 2) soles[if (p.grasp > 0) 1 else 0] else null
            val grasping = foot?.let { ((.62f - (it - s.shoulder[i]).len) / .06f).coerceIn(0f, 1f) } ?: 0f
            val hold = if (grasping > 0f) null else Hands.of(p, set, side, props, hipWidth)
            val w = hold?.weight ?: 0f
            stands[i] = if (hold?.at != null && !hold.closed && w > .98f && hold.palm.y < -.9f) hold.at.y else Float.NaN
            val aimed = hold?.let { aim(i, it.fingers, it.palm) }
            var hand = lerp(s.wrist[i], set.wrist[i], w)
            if (hold?.at != null && aimed != null) {
                val target = if (hold.closed) hold.at - aimed.rotate(held[i])
                    // Slide along the surface, never off it.
                    else hand + hold.palm * (((hold.at - hand) dot hold.palm) - resting(palms[i], aimed, -hold.palm))
                hand = lerp(hand, target, w)
            }
            if (hold != null) hand += hold.out * w
            if (hold?.tips == true && !hold.closed && aimed != null) { hand = hand.withY(resting(if (hold.two) firsts[i] else palms[i], aimed)); stands[i] = 0f }
            val floor = Prop.Floor in props
            // Fists in the air are free, whatever shape the hand is in.
            val fixed = if (grasping > 0f) grasping else if (p.fists && hold?.at == null) 0f else w
            if (foot != null) hand = lerp(hand, foot + fr.r * (side * .035f) + V.Y * .03f, grasping)
            if (fixed < 1f) {
                // A free hand keeps clear of the body and the floor.
                val d = (hand - s.elbow[i]).norm()
                var free = hand + clear(hand, fr, s, side, .036f)
                val tip = free + d * .15f
                free += clear(tip, fr, s, side, .018f)
                if (floor) free += V.Y * maxOf(0f, .035f - free.y, .014f - (free + d * .17f).y)
                hand = lerp(free, hand, fixed)
            }
            var elbow = reach(s.shoulder[i], s.elbow[i], s.wrist[i], hand)
            elbow = freeElbow(s.shoulder[i], elbow, hand, fr, s, side, floor)
            var turned = arm(i, q, upper(p, s, 11 + i), elbow, hand, aimed, w)
            if (floor && hand.y < .25f) {
                // Whatever the hand is doing, no finger goes through the floor.
                val sunk = resting(if (hold?.two == true) firsts[i] else palms[i], turned) - hand.y
                if (sunk > .003f) {
                    hand += V.Y * sunk
                    turned = arm(i, q, upper(p, s, 11 + i), carry(s.shoulder[i], elbow, hand - V.Y * sunk, hand), hand, aimed, w)
                }
            }
            if (floor) {
                val low = maxOf(sunk(11 + i), sunk(13 + i), maxOf(sunk(19 + i), sunk(21 + i)))
                if (low > .003f) turned = arm(i, q, upper(p, s, 11 + i), elbow + V.Y * low * 1.2f, hand, aimed, w)
            }
            val knuckles = hand + turned.rotate(rest[17 + i] - rest[15 + i])
            bind(15 + i, hand, turned)
            bind(17 + i, knuckles, turned)
            flat[i] = if (hold?.closed == false) w else 0f
            fist[i] = if (grasping > 0f) grasping * .7f else if (hold?.closed == true) w * (if (hold.tips) .62f else 1f) else 0f
            tuck[i] = if (hold?.two == true) w else 0f
            grips[i] = hand + turned.rotate(held[i])
        }
    }

    companion object {
        /** Units per metre of the packed "Flat hand" shape (tools/motion/mobile.py). */
        const val FLAT = 2400
        /** Radius of the bar the "Fist" shape is rolled round. */
        const val BAR = .017f
        /** Heights at which a knee or an elbow rests on the floor. */
        private const val LEVELS = 8
        private const val KNEE = .070f
        private const val ELBOW = .060f
    }
}
