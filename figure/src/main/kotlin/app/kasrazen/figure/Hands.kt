package app.kasrazen.figure

import kotlin.math.abs

/**
 * What a hand is doing in the scene: resting on something or holding it. The rig only places wrists; this gives the
 * hand a direction, so palms lie on floors, boxes and walls and fists close round bars, rings and towels.
 */
internal class Hold(
    /** Which way the fingers point, and which way the palm faces. */
    val fingers: V,
    val palm: V,
    /** Open hand: a point on the surface the palm rests on, facing -[palm]. Closed: the middle of what is held. Null leaves the wrist be. */
    val at: V?,
    val closed: Boolean,
    /** 0 the hand hangs free, 1 it is on. In between while it arrives. */
    val weight: Float,
    /** Where nothing fixes the hand, how much farther out it goes for a wider body. */
    val out: V = V.ZERO,
    /** Standing on the fingertips. */
    val tips: Boolean = false,
    /** On the thumb and first finger only, the others tucked in. */
    val two: Boolean = false,
)

internal object Hands {
    /** Radius of an ab wheel: the height of its axle. */
    const val WHEEL = .10f

    private fun smooth(x: Float): Float { val c = x.coerceIn(0f, 1f); return c * c * (3 - 2 * c) }

    /** Half the distance between two bars for a body this wide. */
    fun gap(made: Float, hipWidth: Float) = made.coerceAtLeast(minOf(hipWidth + .095f, made + .17f))

    /** Forward along the floor for a body at any angle: upright, in a plank and upside down it is the same way. */
    private fun heading(fr: Frame): V {
        val h = fr.f * fr.u.y - fr.u * fr.f.y
        return V(h.x, 0f, h.z).let { if (it.len < .15f) V(fr.u.x, 0f, fr.u.z) else it }.let { if (it.len < .05f) V.X else it.norm() }
    }

    /**
     * Fingers continue the forearm [d] round a thing lying along [axis]. A grip never changes hands with itself: the
     * thumb points one way along the thing, [thumb], whatever the body does round it. [arm] is the way from the
     * shoulder to the hand, which settles where the fingers go when the forearm lies along the thing.
     */
    private fun pull(d: V, arm: V, axis: V, thumb: V, side: Int): Pair<V, V> {
        fun square(a: V) = a - axis * (a dot axis)
        val along = (square(d) + square(arm) * .35f).let { if (it.len < .05f) d else it.norm() }
        val n = (axis cross along).norm()
        return along to if ((axis dot thumb) * side < 0) -n else n
    }

    /** Which way the thumb points on a thing along [axis]: inward on a bar across, forward on bars either side, up on a pole. */
    private fun thumb(axis: V, medial: V, underhand: Boolean, above: Boolean) = when {
        abs(axis.x) > .7f -> if (above) -V.X else V.X
        abs(axis.y) > .7f -> V.Y
        else -> if (underhand) -medial else medial
    }

    /** Pushing down on a bar: the hand slopes over it, fingers wrapping the far side toward [out]. */
    private fun press(out: V): Pair<V, V> = (out * .80f - V.Y * .60f) to (out * -.60f - V.Y * .80f)

    /** 0 hanging from a thing, 1 pushing down on it, by the slope of the forearm [d]. */
    private fun pressing(d: V) = smooth((-d.y - .30f) / .30f)

    /** From one grip to the other the hand rolls over, as a wrist does; it never flips. */
    private inline fun between(k: Float, pull: () -> Pair<V, V>, press: () -> Pair<V, V>): Pair<V, V> {
        if (k <= 0f) return pull()
        if (k >= 1f) return press()
        val a = pull(); val b = press()
        return Rig.turn(a.first.norm(), b.first.norm(), k) to Rig.turn(a.second.norm(), b.second.norm(), k)
    }

    /** [hipWidth] is half the body's width at the hips: bars either side of it are set wide enough to pass. */
    fun of(p: Pose, s: Skeleton, side: Int, props: List<Prop>, hipWidth: Float = 0f): Hold? {
        val i = if (side < 0) 0 else 1
        val wrist = s.wrist[i]
        val fr = p.frame
        val d = (wrist - s.elbow[i]).norm()
        val mid = (s.shoulder[0] + s.shoulder[1]) * .5f
        val medial = fr.r * -side.toFloat()
        val arm = (wrist - s.shoulder[i]).norm()
        var best: Hold? = null
        fun offer(h: Hold) { if (h.weight > .001f && h.weight > (best?.weight ?: 0f)) best = h }

        /** A bar through [c] along [axis]. */
        fun bar(c: V, axis: V, half: Float) {
            val t = ((wrist - c) dot axis).coerceIn(-half, half)
            val on = c + axis * t
            val w = smooth((.28f - (wrist - on).len) / .16f)
            if (w <= 0f) return
            val pressing = pressing(d) * smooth((wrist.y - on.y + .07f) / .08f)
            val out = if (abs(axis.x) > .7f) V(0f, 0f, if (on.z < mid.z) -1f else 1f) else heading(fr) * (if (p.underhand && abs(axis.y) < .7f) -1f else 1f)
            val (f, n) = between(pressing, { pull(d, arm, axis, thumb(axis, medial, p.underhand, arm.y > 0f), side) }, { press(out) })
            // By the fingertips the bar lies out in the last joints, not in the palm.
            val tips = props.any { it is Prop.Gear && it.kit == Kit.FINGERTIPS }
            offer(Hold(f, n, if (tips) on - f * .028f else on, true, w, tips = tips))
        }
        fun top(y: Float, w: Float, slant: Float = .10f, out: V = V.ZERO) {
            val h = wrist.y - y
            if (h < -.06f) return
            // On its way down the palm turns to the floor; the forearm must come from above.
            val reach = smooth(if (p.fingers != null) (.38f - h) / .28f else (.21f - h) / .11f) * smooth((-d.y - slant) / .18f) * w * p.flat
            if (p.fists) return
            offer(Hold(p.fingers ?: heading(fr), -V.Y, wrist.withY(y), false, reach, out))
        }

        for (prop in props) when (prop) {
            Prop.Floor -> top(0f, 1f)
            Prop.Band -> {
                val across = (s.wrist[1] - s.wrist[0]).norm()
                val (f, n) = pull(d, arm, across, medial, side)
                offer(Hold(f, n, null, true, 1f))
            }
            is Prop.Block -> {
                val inX = minOf(wrist.x - prop.x0, prop.x1 - wrist.x); val inZ = minOf(wrist.z - prop.z0, prop.z1 - wrist.z)
                if (minOf(inX, inZ) > -.08f) top(prop.y, 1f, -.10f, V.Z * prop.aside(hipWidth))
                // Under a table: the fingers hook its near edge.
                if (prop.legs && wrist.y < prop.y) bar(v(prop.x0 + .012, prop.y - .025), V.Z, prop.z1)
            }
            is Prop.Wall -> {
                val gap = wrist.x - prop.x
                val w = smooth((.24f - abs(gap)) / .13f) * smooth((abs(d.x) - .25f) / .2f)
                offer(Hold(V.Y, V.X * (if (gap > 0) -1f else 1f), V(prop.x, wrist.y, wrist.z), false, w))
            }
            is Prop.Bar -> bar(v(prop.x, prop.y), V.Z, .6f)
            is Prop.Dips -> bar(V((prop.x0 + prop.x1) / 2, prop.y, gap(prop.halfGap, hipWidth) * side), V.X, (prop.x1 - prop.x0) / 2)
            is Prop.Handles -> bar(V(prop.x, prop.y, gap(prop.halfGap, hipWidth) * side), V.X, .11f)
            is Prop.Pole -> bar(v(prop.x, 1.6, prop.z), V.Y, 1.6f)
            is Prop.Rings -> if (!prop.one || wrist.y < s.wrist[1 - i].y + .02f) {
                // Rings turn freely and go where the hand is.
                // Turned out, the palms face forward.
                val out = (if (wrist.z < mid.z) -1f else 1f).let { if (p.underhand) V(kotlin.math.sin(rad(p.turnout)), 0f, kotlin.math.cos(rad(p.turnout)) * it) else V(0f, 0f, it) }
                val (f, n) = between(pressing(d), { d to (medial - V.Y * .35f).let { it - d * (it dot d) }.norm() }, { press(out) })
                offer(Hold(f, n, null, true, 1f, -medial * (gap(prop.halfGap, hipWidth) - prop.halfGap)))
            }
            is Prop.Strap, is Prop.Door -> offer(Hold(d, (medial - d * (medial dot d)).norm(), null, true, 1f))
            is Prop.Towels -> if (prop.side == 0 || prop.side == side) offer(Hold(d, (medial - d * (medial dot d)).norm(), null, true, 1f))
            is Prop.Gear -> when (prop.kit) {
                Kit.WHEEL, Kit.TOWEL -> {
                    val (f, n) = pull(d, arm, V.Z, medial, side)
                    // In a one-arm rollout the other hand is on the back.
                    if (prop.kit == Kit.TOWEL) offer(Hold(f, n, null, true, 1f))
                    else if (wrist.x > s.wrist[1 - i].x - .15f) offer(Hold(f, n, wrist.withY(WHEEL + (props.firstNotNullOfOrNull { (it as? Prop.Slope)?.at(wrist.x) } ?: 0f)), true, 1f))
                }
                Kit.ROPE -> offer(Hold(V(0f, 0f, side.toFloat()), V(1f, 0f, 0f), null, true, 1f))
                Kit.BOARD -> offer(Hold(heading(fr), -V.Y, null, false, 1f))
                Kit.FINGERTIPS, Kit.TWO_FINGERS -> heading(fr).let { h ->
                    val two = prop.kit == Kit.TWO_FINGERS
                    // On two, the hand leans in until the thumb stands on the floor too.
                    val down = if (two) (V.Y * -.88f - medial.withY(0f).norm() * .47f).norm() else -V.Y
                    if (d.y < -.2f && wrist.y < .4f) offer(Hold(h * .42f + down * .91f, h * -.91f + down * .42f, null, false, 1f, tips = true, two = two))
                }
                // Fingers turned in to meet under the chest. Very full arms keep them apart.
                Kit.DIAMOND -> if (!p.fists) offer(Hold((heading(fr) * .80f + medial.withY(0f).norm() * .60f).norm(), -V.Y, wrist.withY(0f), false, 1f, medial * -(maxOf(0f, hipWidth - .21f) * .40f)))
                Kit.PLATE -> offer(Hold((d + V.Y * .5f).norm(), medial, null, false, 1f))
                else -> Unit
            }
            is Prop.Bag, is Prop.Water, is Prop.Slope, is Prop.Cone, is Prop.Tether -> Unit
        }
        return best ?: if (p.fists) Hold(d, (medial + fr.f * .35f).let { it - d * (it dot d) }.norm(), null, true, 1f) else null
    }
}
