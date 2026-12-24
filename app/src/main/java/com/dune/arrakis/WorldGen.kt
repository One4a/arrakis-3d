package com.dune.arrakis

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

object WorldGen {

    const val WORLD_LIMIT = 850f

    data class RockIsland(
        val x: Float,
        val z: Float,
        val radius: Float,
        val maxR: Float,
        val maxRSq: Float,
        val height: Float,
        val seed: Float,
        val isMesa: Boolean
    )

    enum class LandmarkType { MESA, CRAG, ARCH, WINDTRAP }
    data class Landmark(
        val type: LandmarkType,
        val x: Float,
        val y: Float,
        val z: Float,
        val radius: Float,
        val height: Float,
        val rotY: Float
    )

    enum class NodeType { SPICE, DEW, SALVAGE, SHELTER, THUMPER }
    data class WorldNode(
        val type: NodeType,
        val x: Float,
        val z: Float,
        val y: Float = getHeight(x, z),
        var active: Boolean = true,
        var respawnTimer: Float = 0f,
        var lifetime: Float = 0f
    )

    data class Raider(
        var x: Float,
        var z: Float,
        var y: Float,
        val homeX: Float,
        val homeZ: Float,
        var yawDeg: Float = 0f,
        var hp: Float = 100f,
        var alive: Boolean = true,
        var respawnTimer: Float = 0f,
        var fireCooldown: Float = 1.5f,
        var walkPhase: Float = 0f,
        var hitFlash: Float = 0f
    )

    private fun makeIsland(x: Float, z: Float, r: Float, h: Float, seed: Float, mesa: Boolean): RockIsland {
        val mr = r * 1.42f
        return RockIsland(x, z, r, mr, mr * mr, h, seed, mesa)
    }

    val islands: List<RockIsland> = buildList {
        val rng = Random(1965)
        add(makeIsland(0f, 0f, 26f, 3.2f, 1.1f, false))
        add(makeIsland(-88f, -72f, 34f, 6.2f, 2.4f, true))
        add(makeIsland(96f, -68f, 30f, 5.4f, 3.7f, false))
        add(makeIsland(12f, -155f, 40f, 8.0f, 4.9f, true))
        add(makeIsland(-105f, 78f, 32f, 5.8f, 6.1f, false))
        add(makeIsland(112f, 86f, 36f, 6.8f, 7.3f, true))

        var attempts = 0
        while (size < 36 && attempts < 1800) {
            attempts++
            val ix = (rng.nextFloat() * 2f - 1f) * 760f
            val iz = (rng.nextFloat() * 2f - 1f) * 760f
            val rad = 24f + rng.nextFloat() * 32f
            val ok = none { other ->
                val dx = ix - other.x
                val dz = iz - other.z
                val minGap = rad + other.radius + 54f
                dx * dx + dz * dz < minGap * minGap
            }
            if (ok) {
                val h = 4.5f + rng.nextFloat() * 9.5f
                add(makeIsland(ix, iz, rad, h, rng.nextFloat() * 40f, rng.nextFloat() < 0.48f))
            }
        }
    }

    val landmarks: List<Landmark> = buildList {
        val rng = Random(10191)
        islands.forEachIndexed { idx, isl ->
            val mesaCount = if (isl.isMesa) 2 else 1
            for (m in 0 until mesaCount) {
                val ang = isl.seed * 1.7f + m * 2.8f + rng.nextFloat() * 0.5f
                val dist = isl.radius * (0.28f + m * 0.25f)
                val mx = isl.x + cos(ang) * dist
                val mz = isl.z + sin(ang) * dist
                if (hypot(mx, mz - 4f) < 16f) continue
                val mr = 5.5f + rng.nextFloat() * 6.5f
                val mh = 9.0f + rng.nextFloat() * 13.5f
                add(Landmark(LandmarkType.MESA, mx, getHeight(mx, mz), mz, mr, mh, rng.nextFloat() * 360f))
            }

            for (c in 0 until 3) {
                val ang = isl.seed * 2.9f + c * (2f * PI.toFloat() / 3f) + 0.4f
                val dist = isl.radius * (0.58f + (c % 2) * 0.16f)
                val cx = isl.x + cos(ang) * dist
                val cz = isl.z + sin(ang) * dist
                if (hypot(cx, cz - 4f) < 14f) continue
                val cr = 2.6f + rng.nextFloat() * 3.0f
                val ch = 5.5f + rng.nextFloat() * 8.5f
                add(Landmark(LandmarkType.CRAG, cx, getHeight(cx, cz), cz, cr, ch, rng.nextFloat() * 360f))
            }

            if (idx % 3 == 1) {
                val ang = isl.seed * 4.1f
                val ax = isl.x + cos(ang) * (isl.radius * 0.72f)
                val az = isl.z + sin(ang) * (isl.radius * 0.72f)
                add(Landmark(LandmarkType.ARCH, ax, getHeight(ax, az), az, 1.35f, 1.15f, ang * 57.3f))
            }

            if (idx == 0 || idx % 4 == 2) {
                val ang = if (idx == 0) -0.95f else isl.seed * 1.3f
                val dist = if (idx == 0) 15f else isl.radius * 0.35f
                val wx = isl.x + cos(ang) * dist
                val wz = isl.z + sin(ang) * dist
                val wh = if (idx == 0) 14.5f else 16f + rng.nextFloat() * 8f
                add(Landmark(LandmarkType.WINDTRAP, wx, getHeight(wx, wz), wz, 3.6f, wh, rng.nextFloat() * 360f))
            }
        }
    }

    fun createInitialNodes(): MutableList<WorldNode> {
        val list = ArrayList<WorldNode>()
        val rng = Random(2026)

        // Guaranteed starter salvage wrecks near Hagga South Basin so player can build an Ornithopter quickly
        val starterWrecks = arrayOf(
            19f to -14f,
            -22f to -18f,
            -62f to -54f,
            68f to -48f
        )
        for ((sx, sz) in starterWrecks) {
            list.add(WorldNode(NodeType.SALVAGE, sx, sz))
        }

        for (isl in islands) {
            for (i in 0 until 2) {
                val a = isl.seed * 3.1f + i * 2.7f + 0.5f
                val d = isl.radius * 0.72f
                list.add(WorldNode(NodeType.DEW, isl.x + cos(a) * d, isl.z + sin(a) * d))
            }
            val sa = isl.seed * 1.8f + 1.4f
            val sd = isl.radius * 0.96f
            list.add(WorldNode(NodeType.SALVAGE, isl.x + cos(sa) * sd, isl.z + sin(sa) * sd))
        }

        var spiceAdded = 0
        var tries = 0
        while (spiceAdded < 46 && tries < 1600) {
            tries++
            val sx = if (spiceAdded < 4) {
                val a = spiceAdded * 1.55f + 0.35f
                cos(a) * (62f + spiceAdded * 16f)
            } else {
                (rng.nextFloat() * 2f - 1f) * 780f
            }
            val sz = if (spiceAdded < 4) {
                val a = spiceAdded * 1.55f + 0.35f
                sin(a) * (62f + spiceAdded * 16f)
            } else {
                (rng.nextFloat() * 2f - 1f) * 780f
            }
            if (rockFactor(sx, sz) < 0.08f) {
                list.add(WorldNode(NodeType.SPICE, sx, sz))
                spiceAdded++
            }
        }
        return list
    }

    fun createInitialRaiders(): MutableList<Raider> {
        val list = ArrayList<Raider>()
        islands.forEachIndexed { idx, isl ->
            if (idx == 0) return@forEachIndexed // Keep starting island peaceful
            if (idx % 2 == 1 && list.size < 16) {
                val ang = isl.seed * 2.1f + 0.9f
                val rx = isl.x + cos(ang) * (isl.radius * 0.85f)
                val rz = isl.z + sin(ang) * (isl.radius * 0.85f)
                list.add(Raider(rx, rz, getHeight(rx, rz), rx, rz))
            }
        }
        return list
    }

    fun getRegionName(x: Float, z: Float): String {
        val r = hypot(x, z)
        return when {
            r < 145f -> "HAGGA SOUTH BASIN"
            x > 300f -> "EASTERN SHIELD WALL"
            x < -300f -> "THE WESTERN ERG"
            z < -160f -> "VERMILLIUS GAP"
            z > 160f -> "SOUTHERN SPICE FLATS"
            else -> "DEEP OPEN SAND"
        }
    }

    fun duneHeight(x: Float, z: Float): Float {
        val swell1 = sin(x * 0.021f + z * 0.014f) * 5.6f
        val swell2 = cos(x * 0.013f - z * 0.026f) * 4.1f
        val ridge = sin(x * 0.052f + z * 0.039f + sin(z * 0.017f) * 1.8f) * 1.55f
        return swell1 + swell2 + ridge
    }

    fun sampleHeightAndRock(x: Float, z: Float, out: FloatArray) {
        val dune = duneHeight(x, z)
        var rockElev = dune
        var maxBlend = 0f

        for (i in islands.indices) {
            val isl = islands[i]
            val dx = x - isl.x
            if (abs(dx) > isl.maxR) continue
            val dz = z - isl.z
            if (abs(dz) > isl.maxR) continue
            val dSq = dx * dx + dz * dz
            if (dSq > isl.maxRSq) continue

            val dist = sqrt(dSq)
            val ang = atan2(dz, dx)
            val edge =
                sin(ang * 3f + isl.seed) * 0.16f +
                cos(ang * 5f - isl.seed * 1.7f) * 0.09f
            val effR = isl.radius * (1f + edge)
            val f = smoothstep(effR * 1.20f, effR * 0.70f, dist)
            if (f > maxBlend) {
                maxBlend = f
                val strataBump = sin(x * 0.18f) * cos(z * 0.17f) * 0.75f
                val plateau = isl.height + strataBump
                rockElev = dune * (1f - f) + plateau * f
            }
        }
        out[0] = rockElev
        out[1] = maxBlend
    }

    fun rockFactor(x: Float, z: Float): Float {
        var best = 0f
        for (i in islands.indices) {
            val isl = islands[i]
            val dx = x - isl.x
            if (abs(dx) > isl.maxR) continue
            val dz = z - isl.z
            if (abs(dz) > isl.maxR) continue
            val dSq = dx * dx + dz * dz
            if (dSq > isl.maxRSq) continue

            val dist = sqrt(dSq)
            val ang = atan2(dz, dx)
            val edge =
                sin(ang * 3f + isl.seed) * 0.16f +
                cos(ang * 5f - isl.seed * 1.7f) * 0.09f
            val effR = isl.radius * (1f + edge)
            val f = smoothstep(effR * 1.20f, effR * 0.70f, dist)
            if (f > best) best = f
        }
        return best
    }

    fun getHeight(x: Float, z: Float): Float {
        val tmp = FloatArray(2)
        sampleHeightAndRock(x, z, tmp)
        return tmp[0]
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
