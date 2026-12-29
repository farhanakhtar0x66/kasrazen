package app.kasrazen.figure

import kotlin.math.sqrt

/**
 * The athlete's surface for one pose. Bends the mesh with [Skin]'s joints, then evens out the skin where joints fold it
 * (shoulders and elbows) and works out fresh normals, so folds shade as they lie. About 10,000 points: a few
 * milliseconds of arithmetic a frame, off the main thread, with nothing allocated per frame here.
 */
class AthleteBody(val mesh: AthleteMesh) {
    val skin = Skin(mesh)
    val count = mesh.vertices.limit() / AthleteMesh.STRIDE
    /** Three floats a vertex, in the rig's metres. */
    val position = FloatArray(count * 3)
    val normal = FloatArray(count * 3)
    val material = ByteArray(count) { mesh.vertices.get(it * AthleteMesh.STRIDE + 9) }

    /** Finds rest points near a place without looking at all of them. */
    private inner class Near(points: IntArray, private val cell: Float) {
        private val cells = HashMap<Int, IntArray>()
        private fun at(v: Float) = kotlin.math.floor(v / cell).toInt()
        private fun key(x: Int, y: Int, z: Int) = (x + 64) * 65536 + (y + 64) * 256 + (z + 64)

        init {
            val lists = HashMap<Int, ArrayList<Int>>()
            for (p in points) lists.getOrPut(key(at(rest[p * 3]), at(rest[p * 3 + 1]), at(rest[p * 3 + 2]))) { ArrayList() }.add(p)
            for ((k, v) in lists) cells[k] = v.toIntArray()
        }

        /** Every point within a cell's width of vertex [i], and some beyond. */
        fun each(i: Int, use: (Int) -> Unit) {
            val x = at(rest[i * 3]); val y = at(rest[i * 3 + 1]); val z = at(rest[i * 3 + 2])
            for (a in -1..1) for (b in -1..1) for (c in -1..1) cells[key(x + a, y + b, z + c)]?.let { for (p in it) use(p) }
        }
    }

    private fun skinned(i: Int) = material[i].toInt().let { it == 0 || it == AthleteMesh.HIDDEN }

    private val rest = FloatArray(count * 3) { mesh.vertices.getShort(it / 3 * AthleteMesh.STRIDE + it % 3 * 2) / AthleteMesh.UNIT }
    private fun shape(offset: Int, unit: Float) = FloatArray(count * 3) { mesh.vertices.get(it / 3 * AthleteMesh.STRIDE + offset + it % 3) / unit }
    private val flat = shape(18, Skin.FLAT.toFloat())
    private val fist = shape(21, 1200f)
    private val fold = shape(24, 1400f)
    private val joints = IntArray(count * 4) { mesh.vertices.get(it / 4 * AthleteMesh.STRIDE + 10 + it % 4).toInt() }
    private val weights = FloatArray(count * 4) { (mesh.vertices.get(it / 4 * AthleteMesh.STRIDE + 14 + it % 4).toInt() and 255) / 255f }
    private val faces = IntArray(mesh.indices.limit() / 2) { mesh.indices.getShort(it * 2).toInt() and 65535 }

    /** The triangles worth drawing: skin that clothes always cover is left out. */
    val drawn: ShortArray = (faces.indices step 3).filter { t -> (0..2).any { material[faces[t + it]].toInt() != AthleteMesh.HIDDEN } }
        .flatMap { t -> listOf(faces[t].toShort(), faces[t + 1].toShort(), faces[t + 2].toShort()) }.toShortArray()

    /** The first vertex at the same place. Colours split vertices; the surface is one. */
    private val weld = IntArray(count).also { w ->
        val seen = HashMap<Long, Int>()
        for (i in 0 until count) {
            val at = i * AthleteMesh.STRIDE
            fun s(k: Int) = mesh.vertices.getShort(at + k).toLong() and 65535
            // Clothes that touch the skin keep their own surface.
            w[i] = seen.getOrPut((s(0) shl 34) or (s(2) shl 18) or (s(4) shl 2) or (if (skinned(i)) 0L else 1L)) { i }
        }
    }

    // ---- where the skin is evened out
    private val share = FloatArray(count)
    private val soft: IntArray
    private val links: Array<IntArray>
    private val nearFaces: IntArray
    private val slot = IntArray(count) { -1 }
    private val smooth: FloatArray
    private val next: FloatArray
    private val turned: FloatArray
    /** Each soft vertex's place relative to the evened-out rest surface: along its normal, a neighbour and across. */
    private val detail: FloatArray
    private val toward: IntArray

    init {
        for (i in 0 until count) {
            if (!skinned(i)) continue // Clothes follow the skin instead: see [worn].
            var most = 0f
            for (side in 0..1) {
                val d = away(i, mesh.rest[11 + side])
                most = maxOf(most, ((.21f - d) / .08f).coerceIn(0f, 1f))
                most = maxOf(most, ((.10f - away(i, mesh.rest[13 + side])) / .05f).coerceIn(0f, 1f) * .7f)
            }
            share[i] = most * most * (3 - 2 * most)
        }
        val around = HashMap<Int, HashSet<Int>>()
        val sides = HashMap<Long, Int>()
        for (t in faces.indices step 3) for (k in 0..2) {
            val a = weld[faces[t + k]]; val b = weld[faces[t + (k + 1) % 3]]
            around.getOrPut(a) { HashSet() }.add(b); around.getOrPut(b) { HashSet() }.add(a)
            sides.merge(minOf(a, b).toLong() shl 32 or maxOf(a, b).toLong(), 1, Int::plus)
        }
        // An open edge stays where it is, or a hem would curl away from what it lies on.
        for ((edge, n) in sides) if (n == 1) { share[(edge shr 32).toInt()] = 0f; share[edge.toInt()] = 0f }
        soft = (0 until count).filter { weld[it] == it && share[it] > 0f }.toIntArray()
        soft.forEachIndexed { k, i -> slot[i] = k }
        links = Array(soft.size) { around.getValue(soft[it]).toIntArray() }
        nearFaces = (faces.indices step 3).filter { t -> (0..2).any { slot[weld[faces[t + it]]] >= 0 } }.toIntArray()
        smooth = FloatArray(count * 3); next = FloatArray(soft.size * 3); turned = FloatArray(count * 3)
        detail = FloatArray(soft.size * 3)
        rest.copyInto(position)
        even()
        // The neighbour that gives the steadiest direction: the farthest.
        toward = IntArray(soft.size) { k ->
            links[k].maxBy { j -> (0..2).sumOf { c -> (smooth[j * 3 + c] - smooth[soft[k] * 3 + c]).toDouble().let { it * it } } }
        }
        val f = FloatArray(9)
        for (k in soft.indices) {
            frame(k, f)
            val p = soft[k] * 3
            for (c in 0..2) detail[k * 3 + c] = (0..2).sumOf { (f[c * 3 + it] * (position[p + it] - smooth[p + it])).toDouble() }.toFloat()
        }
    }

    // ---- clothes
    /** Cloth points close to the skin, the skin points each hangs on, and where it sits in their frames. */
    private val worn: IntArray
    private val hooks: IntArray
    private val pull: FloatArray
    private val held: FloatArray
    private val grip: FloatArray
    private val beside = IntArray(count) { -1 }

    init {
        for (i in 0 until count) if (weld[i] == i) beside[i] = -1
        for (t in faces.indices step 3) for (k in 0..2) { val a = weld[faces[t + k]]; if (beside[a] < 0) beside[a] = weld[faces[t + (k + 1) % 3]] }
        rest.copyInto(position)
        normals(false)
        val skinPoints = (0 until count).filter { weld[it] == it && skinned(it) && beside[it] >= 0 }.toIntArray()
        val nearSkin = Near(skinPoints, REACH)
        val cloth = ArrayList<Int>(); val on = ArrayList<Int>(); val by = ArrayList<Float>(); val at = ArrayList<Float>(); val firm = ArrayList<Float>()
        val f = FloatArray(9)
        for (i in 0 until count) {
            if (weld[i] != i || skinned(i)) continue
            val near = IntArray(HOOKS) { -1 }; val dist = FloatArray(HOOKS) { REACH }
            nearSkin.each(i) near@{ j ->
                val x = rest[i * 3] - rest[j * 3]; val y = rest[i * 3 + 1] - rest[j * 3 + 1]; val z = rest[i * 3 + 2] - rest[j * 3 + 2]
                if (x > REACH || x < -REACH || y > REACH || y < -REACH || z > REACH || z < -REACH) return@near
                // The skin it covers, not an arm that happens to hang beside it.
                if (normal[i * 3] * normal[j * 3] + normal[i * 3 + 1] * normal[j * 3 + 1] + normal[i * 3 + 2] * normal[j * 3 + 2] < .2f) return@near
                val d = sqrt(x * x + y * y + z * z)
                if (d >= dist[HOOKS - 1] || apart(i, j)) return@near
                var k = HOOKS - 1
                while (k > 0 && dist[k - 1] > d) { dist[k] = dist[k - 1]; near[k] = near[k - 1]; k-- }
                dist[k] = d; near[k] = j
            }
            if (near[0] < 0) continue
            val firmness = ((REACH - dist[0]) / (REACH - SNUG)).coerceIn(0f, 1f)
            var total = 0f
            for (k in 0 until HOOKS) if (near[k] >= 0) total += 1f / (dist[k] + .004f)
            cloth += i; firm += firmness * firmness * (3 - 2 * firmness)
            for (k in 0 until HOOKS) {
                val j = if (near[k] >= 0) near[k] else near[0]
                on += j; by += if (near[k] >= 0) 1f / (dist[k] + .004f) / total else 0f
                hook(j, f)
                for (c in 0..2) at += (0..2).sumOf { (f[c * 3 + it] * (rest[i * 3 + it] - rest[j * 3 + it])).toDouble() }.toFloat()
            }
        }
        worn = cloth.toIntArray(); hooks = on.toIntArray(); pull = by.toFloatArray(); held = at.toFloatArray(); grip = firm.toFloatArray()
    }

    private val fabric = (0 until count).filter { weld[it] == it && !skinned(it) && beside[it] >= 0 }.toIntArray()
    private val weave: Array<IntArray>
    private val firmness = FloatArray(fabric.size)
    private val shift = FloatArray(count * 3)
    /** Kept between frames: each starts from the last one's answer, which it is close to. */
    private val moved = FloatArray(count * 3)

    init {
        val around = HashMap<Int, HashSet<Int>>()
        for (t in faces.indices step 3) for (k in 0..2) {
            val a = weld[faces[t + k]]; val b = weld[faces[t + (k + 1) % 3]]
            if (!skinned(a) && !skinned(b)) { around.getOrPut(a) { HashSet() }.add(b); around.getOrPut(b) { HashSet() }.add(a) }
        }
        weave = Array(fabric.size) { around[fabric[it]]?.toIntArray() ?: intArrayOf(fabric[it]) }
        val tight = HashMap<Int, Float>()
        for (k in worn.indices) tight[worn[k]] = grip[k]
        for (k in fabric.indices) firmness[k] = (tight[fabric[k]] ?: 0f) * .82f // The rest comes from its neighbours: fabric has some stiffness.
    }

    /** Skin just inside the clothes, the cloth point over each, and how far in it is: 0 at the hem, 1 well under. */
    private val tucked: IntArray
    private val over: IntArray
    private val under: FloatArray

    init {
        val sides = HashMap<Long, Int>()
        for (t in faces.indices step 3) for (k in 0..2) {
            val a = weld[faces[t + k]]; val b = weld[faces[t + (k + 1) % 3]]
            if (!skinned(a)) sides.merge(minOf(a, b).toLong() shl 32 or maxOf(a, b).toLong(), 1, Int::plus)
        }
        val hem = sides.filterValues { it == 1 }.keys.flatMap { listOf((it shr 32).toInt(), it.toInt()) }.distinct().toIntArray()
        fun gap(i: Int, j: Int): Float {
            val x = rest[i * 3] - rest[j * 3]; val y = rest[i * 3 + 1] - rest[j * 3 + 1]; val z = rest[i * 3 + 2] - rest[j * 3 + 2]
            return x * x + y * y + z * z
        }
        val nearCloth = Near(worn, .025f)
        val at = ArrayList<Int>(); val top = ArrayList<Int>(); val deep = ArrayList<Float>()
        for (i in 0 until count) {
            if (weld[i] != i || !skinned(i) || beside[i] < 0) continue
            var best = -1; var least = .025f * .025f
            nearCloth.each(i) { j ->
                val d = gap(i, j)
                if (d < least && !apart(i, j) && normal[i * 3] * normal[j * 3] + normal[i * 3 + 1] * normal[j * 3 + 1] + normal[i * 3 + 2] * normal[j * 3 + 2] > .3f) { least = d; best = j }
            }
            if (best < 0) continue
            // Below the cloth, not beyond its edge: the cloth point is nearer than the hem is.
            val edge = sqrt(hem.minOf { gap(i, it) })
            val across = (0..2).sumOf { ((rest[i * 3 + it] - rest[best * 3 + it]) * normal[best * 3 + it]).toDouble() }.toFloat()
            if (across > 0f || edge < .004f || edge < sqrt(least) * .8f) continue
            at += i; top += best; deep += ((edge - .004f) / .008f).coerceIn(0f, 1f)
        }
        tucked = at.toIntArray(); over = top.toIntArray(); under = deep.toFloatArray()
    }

    /** Keeps covered skin below the cloth over it, however the two have bent. */
    private fun tuck() {
        for (k in tucked.indices) {
            val i = tucked[k] * 3; val j = over[k] * 3
            val x = normal[j]; val y = normal[j + 1]; val z = normal[j + 2]
            val d = (position[i] - position[j]) * x + (position[i + 1] - position[j + 1]) * y + (position[i + 2] - position[j + 2]) * z
            if (d <= -CLEAR) continue
            val by = (d + CLEAR) * under[k]
            position[i] -= x * by; position[i + 1] -= y * by; position[i + 2] -= z * by
        }
    }

    private fun hook(j: Int, f: FloatArray) = axes(normal[j * 3], normal[j * 3 + 1], normal[j * 3 + 2], position, j * 3, beside[j] * 3, f)

    /** Clothes go where the skin under them went, and never closer than they were made. */
    private fun dress() {
        for (k in worn.indices) {
            var x = 0f; var y = 0f; var z = 0f
            for (h in k * HOOKS until k * HOOKS + HOOKS) {
                val w = pull[h]
                if (w == 0f) continue
                val j = hooks[h] * 3; val a = held[h * 3]; val b = held[h * 3 + 1]; val c = held[h * 3 + 2]
                hook(hooks[h], basis)
                x += (position[j] + basis[0] * a + basis[3] * b + basis[6] * c) * w
                y += (position[j + 1] + basis[1] * a + basis[4] * b + basis[7] * c) * w
                z += (position[j + 2] + basis[2] * a + basis[5] * b + basis[8] * c) * w
            }
            val i = worn[k] * 3
            shift[i] = x - position[i]; shift[i + 1] = y - position[i + 1]; shift[i + 2] = z - position[i + 2]
        }
        // Cloth with no skin close below shares its neighbours' shift, so the fabric stays one piece.
        repeat(SPREAD) {
            for (k in fabric.indices) {
                val i = fabric[k] * 3; val g = firmness[k]
                var x = 0f; var y = 0f; var z = 0f
                val near = weave[k]
                for (j in near) { x += moved[j * 3]; y += moved[j * 3 + 1]; z += moved[j * 3 + 2] }
                val n = (1 - g) / near.size
                moved[i] = shift[i] * g + x * n; moved[i + 1] = shift[i + 1] * g + y * n; moved[i + 2] = shift[i + 2] * g + z * n
            }
        }
        for (v in fabric) { val i = v * 3; position[i] += moved[i]; position[i + 1] += moved[i + 1]; position[i + 2] += moved[i + 2] }
    }

    /** Surface normals from [position], of the skin only or of everything. */
    private fun normals(onlySkin: Boolean) {
        normal.fill(0f)
        for (t in faces.indices step 3) if (!onlySkin || skinned(faces[t])) addFace(position, normal, t)
        for (i in 0 until count) if (weld[i] == i) {
            val w = i * 3
            val l = 1f / sqrt(normal[w] * normal[w] + normal[w + 1] * normal[w + 1] + normal[w + 2] * normal[w + 2]).coerceAtLeast(1e-12f)
            normal[w] *= l; normal[w + 1] *= l; normal[w + 2] *= l
        }
    }

    /** One of the two is on an arm and the other is not: a full body's arms rest against its clothes, but do not wear them. */
    private fun apart(i: Int, j: Int) = kotlin.math.abs(armShare(i) - armShare(j)) > .25f

    private fun armShare(i: Int): Float {
        var sum = 0f
        for (k in i * 4 until i * 4 + 4) if (joints[k] >= 11) sum += weights[k]
        return sum
    }

    private fun away(i: Int, j: V): Float {
        val x = rest[i * 3] - j.x; val y = rest[i * 3 + 1] - j.y; val z = rest[i * 3 + 2] - j.z
        return sqrt(x * x + y * y + z * z)
    }

    /** Averages the soft skin with its neighbours, from [position] into [smooth], and finds that surface's normals. */
    private fun even() {
        position.copyInto(smooth)
        repeat(PASSES) {
            for (k in soft.indices) {
                var x = 0f; var y = 0f; var z = 0f
                val near = links[k]
                for (j in near) { x += smooth[j * 3]; y += smooth[j * 3 + 1]; z += smooth[j * 3 + 2] }
                val n = 1f / near.size
                val p = soft[k] * 3
                next[k * 3] = smooth[p] * .4f + x * n * .6f
                next[k * 3 + 1] = smooth[p + 1] * .4f + y * n * .6f
                next[k * 3 + 2] = smooth[p + 2] * .4f + z * n * .6f
            }
            for (k in soft.indices) { val p = soft[k] * 3; smooth[p] = next[k * 3]; smooth[p + 1] = next[k * 3 + 1]; smooth[p + 2] = next[k * 3 + 2] }
        }
        for (i in soft) { turned[i * 3] = 0f; turned[i * 3 + 1] = 0f; turned[i * 3 + 2] = 0f }
        for (t in nearFaces) addFace(smooth, turned, t)
    }

    private fun addFace(p: FloatArray, n: FloatArray, t: Int) {
        val a = weld[faces[t]] * 3; val b = weld[faces[t + 1]] * 3; val c = weld[faces[t + 2]] * 3
        val ux = p[b] - p[a]; val uy = p[b + 1] - p[a + 1]; val uz = p[b + 2] - p[a + 2]
        val vx = p[c] - p[a]; val vy = p[c + 1] - p[a + 1]; val vz = p[c + 2] - p[a + 2]
        val x = uy * vz - uz * vy; val y = uz * vx - ux * vz; val z = ux * vy - uy * vx
        n[a] += x; n[a + 1] += y; n[a + 2] += z
        n[b] += x; n[b + 1] += y; n[b + 2] += z
        n[c] += x; n[c + 1] += y; n[c + 2] += z
    }

    /** Normal, direction to one neighbour and their cross product at soft vertex [k], as rows. */
    private fun frame(k: Int, f: FloatArray) {
        val p = soft[k] * 3
        val x = turned[p]; val y = turned[p + 1]; val z = turned[p + 2]
        val l = 1f / sqrt(x * x + y * y + z * z).coerceAtLeast(1e-12f)
        axes(x * l, y * l, z * l, smooth, p, toward[k] * 3, f)
    }

    private fun axes(x: Float, y: Float, z: Float, at: FloatArray, p: Int, q: Int, f: FloatArray) {
        var u = at[q] - at[p]; var v = at[q + 1] - at[p + 1]; var w = at[q + 2] - at[p + 2]
        val d = u * x + v * y + w * z
        u -= x * d; v -= y * d; w -= z * d
        val l = 1f / sqrt(u * u + v * v + w * w).coerceAtLeast(1e-12f)
        u *= l; v *= l; w *= l
        f[0] = x; f[1] = y; f[2] = z; f[3] = u; f[4] = v; f[5] = w
        f[6] = y * w - z * v; f[7] = z * u - x * w; f[8] = x * v - y * u
    }

    private val basis = FloatArray(9)

    fun update(p: Pose, s: Skeleton, props: List<Prop>) {
        skin.update(p, s, props)
        bend()
        even()
        for (k in soft.indices) {
            frame(k, basis)
            val i = soft[k] * 3; val g = share[soft[k]]
            val a = detail[k * 3]; val b = detail[k * 3 + 1]; val c = detail[k * 3 + 2]
            for (n in 0..2) {
                val even = smooth[i + n] + basis[n] * a + basis[3 + n] * b + basis[6 + n] * c
                next[k * 3 + n] = position[i + n] + (even - position[i + n]) * g
            }
        }
        settle()
        // A light last pass takes out single points left standing in a tight fold.
        repeat(2) {
            for (k in soft.indices) {
                val i = soft[k] * 3; val g = share[soft[k]] * .3f
                var x = 0f; var y = 0f; var z = 0f
                for (j in links[k]) { x += position[j * 3]; y += position[j * 3 + 1]; z += position[j * 3 + 2] }
                val n = 1f / links[k].size
                next[k * 3] = position[i] + (x * n - position[i]) * g
                next[k * 3 + 1] = position[i + 1] + (y * n - position[i + 1]) * g
                next[k * 3 + 2] = position[i + 2] + (z * n - position[i + 2]) * g
            }
            settle()
        }
        normals(true)
        dress()
        normals(false)
        tuck()
        rest(props)
        normals(false)
        for (i in 0 until count) {
            val w = weld[i] * 3; val at = i * 3
            if (w != at) for (n in 0..2) { position[at + n] = position[w + n]; normal[at + n] = normal[w + n] }
        }
    }

    /** Fuller bodies press flatter. */
    private val squeeze = SQUEEZE + mesh.physique.full.coerceIn(0f, 2.9f) * .019f

    /** Flesh flattens where it lies on the floor, a wall or a box. Anything deeper than a squeeze is a pose that needs fixing. */
    private fun rest(props: List<Prop>) {
        for (prop in props) when (prop) {
            Prop.Floor -> for (i in 1 until position.size step 3) if (position[i] < 0f) position[i] = minOf(0f, position[i] + squeeze)
            is Prop.Wall -> {
                val side = if (position[mid()] > prop.x) 1f else -1f
                for (i in 0 until position.size step 3) {
                    val d = (position[i] - prop.x) * side
                    if (d < 0f) position[i] = prop.x + minOf(0f, d + squeeze) * side
                }
            }
            is Prop.Block -> prop.fitted(skin.hipWidth).let { prop ->
                val low = if (prop.legs) prop.y - .045f else 0f
                for (i in 0 until position.size step 3) {
                    val x = position[i]; val y = position[i + 1]; val z = position[i + 2]
                    if (x <= prop.x0 || x >= prop.x1 || y <= low || y >= prop.y || z <= prop.z0 || z >= prop.z1) continue
                    val up = prop.y - y; val back = x - prop.x0; val ahead = prop.x1 - x
                    val least = minOf(up, back, ahead)
                    val by = minOf(least, squeeze)
                    when (least) { up -> position[i + 1] = y + by; back -> position[i] = x - by; else -> position[i] = x + by }
                }
            }
            else -> Unit
        }
    }

    /** A point of the hips, to tell which side of a wall the figure is on. */
    private fun mid() = hips * 3
    private val hips = (0 until count).first { joints[it * 4] == 0 }

    private fun settle() {
        for (k in soft.indices) { val i = soft[k] * 3; position[i] = next[k * 3]; position[i + 1] = next[k * 3 + 1]; position[i + 2] = next[k * 3 + 2] }
    }

    /** Vertices of the middle, ring and little fingers: four pieces of skin apart from each other below the knuckles, first finger foremost. */
    private val outer = BooleanArray(count).also { out ->
        for (side in 0..1) {
            val on = (0 until count).filter { joints[it * 4] == 17 + side }
            if (on.isEmpty()) continue
            val low = on.minOf { rest[it * 3 + 1] }; val cut = low + (on.maxOf { rest[it * 3 + 1] } - low) * .85f
            val into = HashMap<Int, Int>()
            for (i in on) if (rest[i * 3 + 1] < cut) into[weld[i]] = weld[i]
            fun root(i: Int): Int { var r = i; while (into.getValue(r) != r) r = into.getValue(r); return r }
            for (t in faces.indices step 3) for (k in 0..1) {
                val a = weld[faces[t + k]]; val b = weld[faces[t + k + 1]]
                if (a in into && b in into) into[root(a)] = root(b)
            }
            val fingers = into.keys.groupBy(::root).values
            val first = fingers.maxByOrNull { f -> f.sumOf { rest[it * 3].toDouble() } / f.size } ?: continue
            val edge = first.minOf { rest[it * 3] }; val mine = first.toSet()
            for (i in on) out[i] = if (weld[i] in into) weld[i] !in mine else rest[i * 3] < edge
        }
    }

    /** Dual quaternion blending of up to four joints a vertex. */
    private fun bend() {
        val r = skin.rotations; val d = skin.duals
        for (i in 0 until count) {
            if (weld[i] != i) continue
            val at = i * 3; val j = i * 4
            val right = if (rest[at + 2] > 0f) 1 else 0
            val tuck = if (outer[i]) skin.tuck[right] else 0f
            val open = skin.flat[right] * (1f - tuck); val shut = maxOf(skin.fist[right], tuck); val flex = skin.flexion
            val x = rest[at] + flat[at] * open + fist[at] * shut + fold[at] * flex
            val y = rest[at + 1] + flat[at + 1] * open + fist[at + 1] * shut + fold[at + 1] * flex
            val z = rest[at + 2] + flat[at + 2] * open + fist[at + 2] * shut + fold[at + 2] * flex
            val o = joints[j] * 4
            var qx = 0f; var qy = 0f; var qz = 0f; var qw = 0f; var tx = 0f; var ty = 0f; var tz = 0f; var tw = 0f
            for (k in 0..3) {
                var w = weights[j + k]
                if (w == 0f) continue
                val b = joints[j + k] * 4
                if (k > 0 && r[o] * r[b] + r[o + 1] * r[b + 1] + r[o + 2] * r[b + 2] + r[o + 3] * r[b + 3] < 0f) w = -w
                qx += r[b] * w; qy += r[b + 1] * w; qz += r[b + 2] * w; qw += r[b + 3] * w
                tx += d[b] * w; ty += d[b + 1] * w; tz += d[b + 2] * w; tw += d[b + 3] * w
            }
            val n = 1f / sqrt(qx * qx + qy * qy + qz * qz + qw * qw).coerceAtLeast(1e-6f)
            qx *= n; qy *= n; qz *= n; qw *= n; tx *= n; ty *= n; tz *= n; tw *= n
            val cx = qy * z - qz * y + qw * x; val cy = qz * x - qx * z + qw * y; val cz = qx * y - qy * x + qw * z
            position[at] = x + 2f * (qy * cz - qz * cy + qw * tx - tw * qx + qy * tz - qz * ty)
            position[at + 1] = y + 2f * (qz * cx - qx * cz + qw * ty - tw * qy + qz * tx - qx * tz)
            position[at + 2] = z + 2f * (qx * cy - qy * cx + qw * tz - tw * qz + qx * ty - qy * tx)
        }
    }

    private companion object {
        const val PASSES = 14
        const val HOOKS = 3
        const val SPREAD = 24
        const val CLEAR = .004f
        const val SQUEEZE = .045f
        /** Cloth this close to the skin moves with it entirely; beyond [REACH] it hangs free. */
        const val SNUG = .014f
        const val REACH = .034f
    }
}
