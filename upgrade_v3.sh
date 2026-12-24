#!/data/data/com.termux/files/usr/bin/bash
set -e

cd ~/arrakis-3d
PKG_DIR="app/src/main/java/com/dune/arrakis"

# 1. WorldGen.kt (1.7km x 1.7km Arrakis Basin, 6 Regions, 35 Plateaus, Mesas, Arches, Windtraps)
cat << 'EOF' > "$PKG_DIR/WorldGen.kt"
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
        val height: Float,
        val seed: Float,
        val isMesa: Boolean
    )

    enum class LandmarkType { MESA, CRAG, ARCH, WINDTRAP }
    data class Landmark(
        val type: LandmarkType,
        val x: Float,
        val z: Float,
        val radius: Float,
        val height: Float,
        val rotY: Float
    )

    enum class NodeType { SPICE, DEW, SALVAGE, SHELTER }
    data class WorldNode(
        val type: NodeType,
        val x: Float,
        val z: Float,
        var active: Boolean = true,
        var respawnTimer: Float = 0f
    )

    val islands: List<RockIsland> = buildList {
        val rng = Random(1965)
        // 0: Spawn basin plateau
        add(RockIsland(0f, 0f, 26f, 3.2f, 1.1f, false))

        // Nearby starter islands so the horizon immediately has dramatic silhouettes
        add(RockIsland(-88f, -72f, 34f, 6.2f, 2.4f, true))
        add(RockIsland(96f, -68f, 30f, 5.4f, 3.7f, false))
        add(RockIsland(12f, -155f, 40f, 8.0f, 4.9f, true))
        add(RockIsland(-105f, 78f, 32f, 5.8f, 6.1f, false))
        add(RockIsland(112f, 86f, 36f, 6.8f, 7.3f, true))

        // Scatter 30 more huge outcrops across the 1.7km x 1.7km desert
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
                val mesa = rng.nextFloat() < 0.48f
                add(RockIsland(ix, iz, rad, h, rng.nextFloat() * 40f, mesa))
            }
        }
    }

    val landmarks: List<Landmark> = buildList {
        val rng = Random(10191)
        islands.forEachIndexed { idx, isl ->
            // Flat-topped eroded mesas
            val mesaCount = if (isl.isMesa) 2 else 1
            for (m in 0 until mesaCount) {
                val ang = isl.seed * 1.7f + m * 2.8f + rng.nextFloat() * 0.5f
                val dist = isl.radius * (0.28f + m * 0.25f)
                val mx = isl.x + cos(ang) * dist
                val mz = isl.z + sin(ang) * dist
                if (hypot(mx, mz - 4f) < 16f) continue
                val mr = 5.5f + rng.nextFloat() * 6.5f
                val mh = 9.0f + rng.nextFloat() * 13.5f
                add(Landmark(LandmarkType.MESA, mx, mz, mr, mh, rng.nextFloat() * 360f))
            }

            // Sculpted rock crags around island perimeter
            for (c in 0 until 3) {
                val ang = isl.seed * 2.9f + c * (2f * PI.toFloat() / 3f) + 0.4f
                val dist = isl.radius * (0.58f + (c % 2) * 0.16f)
                val cx = isl.x + cos(ang) * dist
                val cz = isl.z + sin(ang) * dist
                if (hypot(cx, cz - 4f) < 14f) continue
                val cr = 2.6f + rng.nextFloat() * 3.0f
                val ch = 5.5f + rng.nextFloat() * 8.5f
                add(Landmark(LandmarkType.CRAG, cx, cz, cr, ch, rng.nextFloat() * 360f))
            }

            // Natural sandstone arches you can pass underneath
            if (idx % 3 == 1) {
                val ang = isl.seed * 4.1f
                val ax = isl.x + cos(ang) * (isl.radius * 0.72f)
                val az = isl.z + sin(ang) * (isl.radius * 0.72f)
                add(Landmark(LandmarkType.ARCH, ax, az, 1.35f, 1.15f, ang * 57.3f))
            }

            // Brutalist ruined Imperial Windtrap towers as long-range horizon landmarks
            if (idx == 0 || idx % 4 == 2) {
                val ang = if (idx == 0) -0.95f else isl.seed * 1.3f
                val dist = if (idx == 0) 15f else isl.radius * 0.35f
                val wx = isl.x + cos(ang) * dist
                val wz = isl.z + sin(ang) * dist
                val wh = if (idx == 0) 14.5f else 16f + rng.nextFloat() * 8f
                add(Landmark(LandmarkType.WINDTRAP, wx, wz, 3.6f, wh, rng.nextFloat() * 360f))
            }
        }
    }

    fun createInitialNodes(): MutableList<WorldNode> {
        val list = ArrayList<WorldNode>()
        val rng = Random(2026)

        for (isl in islands) {
            // Dew agave clusters along shaded rocky margins
            for (i in 0 until 2) {
                val a = isl.seed * 3.1f + i * 2.7f + 0.5f
                val d = isl.radius * 0.72f
                list.add(WorldNode(NodeType.DEW, isl.x + cos(a) * d, isl.z + sin(a) * d))
            }
            // Crashed Ornithopter salvage near outer rock edges
            val sa = isl.seed * 1.8f + 1.4f
            val sd = isl.radius * 0.96f
            list.add(WorldNode(NodeType.SALVAGE, isl.x + cos(sa) * sd, isl.z + sin(sa) * sd))
        }

        // 44 Deep-Sand Spice Blows scattered across the open erg
        var spiceAdded = 0
        var tries = 0
        while (spiceAdded < 44 && tries < 1500) {
            tries++
            val sx = if (spiceAdded < 4) {
                // Guarantee a few spice blows within first 120m so players see them right away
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

    fun rockFactor(x: Float, z: Float): Float {
        var best = 0f
        for (isl in islands) {
            val maxR = isl.radius * 1.42f
            val dx = x - isl.x
            if (abs(dx) > maxR) continue
            val dz = z - isl.z
            if (abs(dz) > maxR) continue
            val dSq = dx * dx + dz * dz
            if (dSq > maxR * maxR) continue

            val dist = sqrt(dSq)
            val ang = atan2(dz, dx)
            val edge =
                sin(ang * 3f + isl.seed) * 0.16f +
                cos(ang * 5f - isl.seed * 1.7f) * 0.09f
            val effR = isl.radius * (1f + edge)
            val f = smoothstep(effR * 1.18f, effR * 0.72f, dist)
            if (f > best) best = f
        }
        return best
    }

    fun duneHeight(x: Float, z: Float): Float {
        // Grand sweeping erg dunes rather than small choppy bumps
        val swell1 = sin(x * 0.021f + z * 0.014f) * 5.6f
        val swell2 = cos(x * 0.013f - z * 0.026f) * 4.1f
        val ridge = sin(x * 0.052f + z * 0.039f + sin(z * 0.017f) * 1.8f) * 1.55f
        return swell1 + swell2 + ridge
    }

    fun getHeight(x: Float, z: Float): Float {
        val dune = duneHeight(x, z)
        var rockElev = dune
        var maxBlend = 0f
        for (isl in islands) {
            val maxR = isl.radius * 1.42f
            val dx = x - isl.x
            if (abs(dx) > maxR) continue
            val dz = z - isl.z
            if (abs(dz) > maxR) continue
            val dSq = dx * dx + dz * dz
            if (dSq > maxR * maxR) continue

            val dist = sqrt(dSq)
            val ang = atan2(dz, dx)
            val edge =
                sin(ang * 3f + isl.seed) * 0.16f +
                cos(ang * 5f - isl.seed * 1.7f) * 0.09f
            val effR = isl.radius * (1f + edge)
            val f = smoothstep(effR * 1.22f, effR * 0.68f, dist)
            if (f > maxBlend) {
                maxBlend = f
                val strataBump = sin(x * 0.18f) * cos(z * 0.17f) * 0.75f
                val plateau = isl.height + strataBump
                rockElev = dune * (1f - f) + plateau * f
            }
        }
        return rockElev
    }

    fun getNormal(x: Float, z: Float, out: FloatArray) {
        val eps = 1.0f
        val hL = getHeight(x - eps, z)
        val hR = getHeight(x + eps, z)
        val hD = getHeight(x, z - eps)
        val hU = getHeight(x, z + eps)
        var nx = hL - hR
        var ny = 2f * eps
        var nz = hD - hU
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        out[0] = nx / len
        out[1] = ny / len
        out[2] = nz / len
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
EOF

# 2. MeshBuilder.kt (Sculpted Capsules, Lathed Mesas, Rock Arches, Windtraps, Ornithopter Wreck, Articulated Stillsuit)
cat << 'EOF' > "$PKG_DIR/MeshBuilder.kt"
package com.dune.arrakis

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object MeshBuilder {

    private data class Ring(
        val y: Float,
        val rx: Float,
        val rz: Float,
        val r: Float,
        val g: Float,
        val b: Float
    )

    // ---- Articulated Stillsuit Survivor Parts ----

    fun buildTorso(): FloatArray {
        val out = ArrayList<Float>()
        // Sculpted armored stillsuit torso (origin at waist y=0, up to shoulders y=0.66)
        val rings = listOf(
            Ring(0.00f, 0.18f, 0.13f, 0.16f, 0.17f, 0.19f),
            Ring(0.14f, 0.17f, 0.13f, 0.22f, 0.21f, 0.20f), // utility belt
            Ring(0.32f, 0.23f, 0.15f, 0.15f, 0.16f, 0.18f), // ribbed chest
            Ring(0.52f, 0.28f, 0.16f, 0.19f, 0.20f, 0.22f), // broad chest armor
            Ring(0.64f, 0.24f, 0.14f, 0.38f, 0.31f, 0.22f), // desert scarf collar
            Ring(0.70f, 0.12f, 0.11f, 0.34f, 0.28f, 0.20f)
        )
        addLathe(out, rings, sides = 10, mat = 2f, smooth = true)

        // Diagonal Fremen desert sash / chest harness
        addBox(out, 0f, 0.38f, -0.155f, 0.32f, 0.08f, 0.04f, 0.48f, 0.38f, 0.26f, 2f)
        addBox(out, 0f, 0.15f, -0.135f, 0.34f, 0.09f, 0.06f, 0.34f, 0.26f, 0.18f, 2f)
        return out.toFloatArray()
    }

    fun buildHeadHood(): FloatArray {
        val out = ArrayList<Float>()
        // Draped desert cowl & hooded head (origin at neck base y=0)
        val hoodRings = listOf(
            Ring(0.00f, 0.19f, 0.19f, 0.44f, 0.35f, 0.24f),
            Ring(0.08f, 0.16f, 0.17f, 0.48f, 0.39f, 0.27f),
            Ring(0.20f, 0.17f, 0.19f, 0.50f, 0.40f, 0.28f),
            Ring(0.31f, 0.15f, 0.17f, 0.46f, 0.37f, 0.26f),
            Ring(0.38f, 0.09f, 0.11f, 0.42f, 0.33f, 0.23f),
            Ring(0.41f, 0.01f, 0.01f, 0.40f, 0.31f, 0.22f)
        )
        addLathe(out, hoodRings, sides = 10, mat = 2f, smooth = true)

        // Dark stillsuit breather face-mask facing -Z
        addBox(out, 0f, 0.16f, -0.155f, 0.16f, 0.14f, 0.08f, 0.11f, 0.12f, 0.14f, 2f)
        // Glowing blue Eyes of Ibad / desert goggles
        addQuad(
            out,
            -0.075f, 0.195f, -0.20f,
             0.075f, 0.195f, -0.20f,
             0.075f, 0.235f, -0.20f,
            -0.075f, 0.235f, -0.20f,
            0.25f, 0.88f, 1.0f, 3f
        )
        return out.toFloatArray()
    }

    fun buildShoulderPad(): FloatArray {
        val out = ArrayList<Float>()
        val rings = listOf(
            Ring(-0.08f, 0.11f, 0.11f, 0.24f, 0.22f, 0.20f),
            Ring(0.00f, 0.13f, 0.12f, 0.46f, 0.37f, 0.26f),
            Ring(0.08f, 0.10f, 0.10f, 0.50f, 0.40f, 0.28f),
            Ring(0.12f, 0.02f, 0.02f, 0.46f, 0.37f, 0.26f)
        )
        addLathe(out, rings, sides = 8, mat = 2f, smooth = true)
        return out.toFloatArray()
    }

    // Tapered capsule limb extending downward from joint pivot (0,0,0) to (0,-len,0)
    fun buildLimb(len: Float, topR: Float, botR: Float, r: Float, g: Float, b: Float): FloatArray {
        val out = ArrayList<Float>()
        val rings = listOf(
            Ring(-len - botR * 0.5f, 0.01f, 0.01f, r * 0.85f, g * 0.85f, b * 0.85f),
            Ring(-len, botR, botR, r * 0.92f, g * 0.92f, b * 0.92f),
            Ring(-len * 0.5f, (topR + botR) * 0.52f, (topR + botR) * 0.52f, r, g, b),
            Ring(0f, topR, topR, r * 1.04f, g * 1.04f, b * 1.04f),
            Ring(topR * 0.55f, 0.01f, 0.01f, r, g, b)
        )
        addLathe(out, rings, sides = 8, mat = 2f, smooth = true)
        return out.toFloatArray()
    }

    fun buildBootShin(len: Float): FloatArray {
        val out = ArrayList<Float>()
        val rings = listOf(
            Ring(-len, 0.085f, 0.10f, 0.14f, 0.13f, 0.12f),
            Ring(-len * 0.72f, 0.095f, 0.10f, 0.26f, 0.22f, 0.17f), // desert wrappings
            Ring(-len * 0.25f, 0.090f, 0.095f, 0.17f, 0.18f, 0.20f),
            Ring(0f, 0.095f, 0.095f, 0.18f, 0.19f, 0.21f),
            Ring(0.05f, 0.01f, 0.01f, 0.18f, 0.19f, 0.21f)
        )
        addLathe(out, rings, sides = 8, mat = 2f, smooth = true)
        // Desert boot toe extending toward -Z
        addBox(out, 0f, -len + 0.055f, -0.08f, 0.13f, 0.10f, 0.22f, 0.15f, 0.13f, 0.11f, 2f)
        return out.toFloatArray()
    }

    fun buildBackpack(): FloatArray {
        val out = ArrayList<Float>()
        // Central stillsuit reclaimer housing
        addBox(out, 0f, 0f, 0f, 0.22f, 0.44f, 0.14f, 0.20f, 0.20f, 0.21f, 2f)
        // Twin vertical metallic water canisters
        for (side in floatArrayOf(-0.14f, 0.14f)) {
            val cyl = ArrayList<Float>()
            val rings = listOf(
                Ring(-0.22f, 0.01f, 0.01f, 0.28f, 0.26f, 0.24f),
                Ring(-0.19f, 0.068f, 0.068f, 0.34f, 0.31f, 0.28f),
                Ring(0.19f, 0.068f, 0.068f, 0.38f, 0.34f, 0.30f),
                Ring(0.22f, 0.01f, 0.01f, 0.32f, 0.29f, 0.26f)
            )
            addLathe(cyl, rings, sides = 8, mat = 2f, smooth = true, ox = side, oz = 0.03f)
            out.addAll(cyl)
        }
        // Subtle blue hydration indicator bar
        addQuad(out, -0.04f, -0.06f, 0.085f, 0.04f, -0.06f, 0.085f, 0.04f, 0.08f, 0.085f, -0.04f, 0.08f, 0.085f, 0.25f, 0.85f, 1.0f, 3f)
        return out.toFloatArray()
    }

    fun buildCapeUpper(): FloatArray {
        val out = ArrayList<Float>()
        // Curved 3-panel upper mantle from shoulder (y=0) to mid-back (y=-0.56)
        val topY = 0f; val botY = -0.56f
        val ptsTop = arrayOf(
            floatArrayOf(-0.26f, topY, -0.02f),
            floatArrayOf(-0.10f, topY, 0.05f),
            floatArrayOf( 0.10f, topY, 0.05f),
            floatArrayOf( 0.26f, topY, -0.02f)
        )
        val ptsBot = arrayOf(
            floatArrayOf(-0.34f, botY, 0.06f),
            floatArrayOf(-0.13f, botY, 0.12f),
            floatArrayOf( 0.13f, botY, 0.12f),
            floatArrayOf( 0.34f, botY, 0.06f)
        )
        for (i in 0 until 3) {
            val shade = if (i == 1) 1.04f else 0.94f
            addQuad(
                out,
                ptsTop[i][0], ptsTop[i][1], ptsTop[i][2],
                ptsTop[i + 1][0], ptsTop[i + 1][1], ptsTop[i + 1][2],
                ptsBot[i + 1][0], ptsBot[i + 1][1], ptsBot[i + 1][2],
                ptsBot[i][0], ptsBot[i][1], ptsBot[i][2],
                0.56f * shade, 0.44f * shade, 0.30f * shade, 2f
            )
        }
        return out.toFloatArray()
    }

    fun buildCapeLower(): FloatArray {
        val out = ArrayList<Float>()
        // Flowing lower cape hem chained at end of upper mantle (y=0 down to y=-0.62)
        val topY = 0f; val botY = -0.62f
        val ptsTop = arrayOf(
            floatArrayOf(-0.34f, topY, 0.00f),
            floatArrayOf(-0.13f, topY, 0.06f),
            floatArrayOf( 0.13f, topY, 0.06f),
            floatArrayOf( 0.34f, topY, 0.00f)
        )
        val ptsBot = arrayOf(
            floatArrayOf(-0.44f, botY, 0.08f),
            floatArrayOf(-0.16f, botY - 0.06f, 0.16f),
            floatArrayOf( 0.16f, botY - 0.06f, 0.16f),
            floatArrayOf( 0.44f, botY, 0.08f)
        )
        for (i in 0 until 3) {
            val shade = if (i == 1) 0.98f else 0.88f
            addQuad(
                out,
                ptsTop[i][0], ptsTop[i][1], ptsTop[i][2],
                ptsTop[i + 1][0], ptsTop[i + 1][1], ptsTop[i + 1][2],
                ptsBot[i + 1][0], ptsBot[i + 1][1], ptsBot[i + 1][2],
                ptsBot[i][0], ptsBot[i][1], ptsBot[i][2],
                0.52f * shade, 0.40f * shade, 0.27f * shade, 2f
            )
        }
        return out.toFloatArray()
    }

    // ---- Desert Landmarks (Mesas, Crags, Stone Arches, Imperial Windtrap) ----

    fun buildMesa(): FloatArray {
        val out = ArrayList<Float>()
        // Eroded flat-topped Monument Valley / Arrakis sandstone mesa (unit radius ~1, height ~1)
        val rings = listOf(
            Ring(0.00f, 1.28f, 1.15f, 0.46f, 0.32f, 0.20f), // broad sandy talus apron
            Ring(0.22f, 0.96f, 0.88f, 0.40f, 0.27f, 0.17f), // lower cliff foot
            Ring(0.54f, 0.86f, 0.78f, 0.35f, 0.23f, 0.15f), // dark basalt band
            Ring(0.62f, 0.74f, 0.67f, 0.44f, 0.30f, 0.19f), // eroded mid-shelf
            Ring(0.92f, 0.68f, 0.62f, 0.48f, 0.34f, 0.22f), // sheer upper rim
            Ring(1.00f, 0.62f, 0.56f, 0.52f, 0.38f, 0.25f), // flat tabletop rim
            Ring(1.02f, 0.01f, 0.01f, 0.50f, 0.36f, 0.24f)  // cap
        )
        addLathe(out, rings, sides = 12, mat = 1f, smooth = false, wobbleAmp = 0.17f, wobbleSeed = 2.1f)
        return out.toFloatArray()
    }

    fun buildCrag(): FloatArray {
        val out = ArrayList<Float>()
        // Stratified desert rock spire / hoodoo (not a plain cone!)
        val rings = listOf(
            Ring(0.00f, 1.18f, 1.05f, 0.42f, 0.29f, 0.19f),
            Ring(0.28f, 0.84f, 0.76f, 0.36f, 0.24f, 0.16f),
            Ring(0.55f, 0.66f, 0.72f, 0.44f, 0.31f, 0.20f),
            Ring(0.78f, 0.46f, 0.40f, 0.38f, 0.26f, 0.17f),
            Ring(0.95f, 0.28f, 0.22f, 0.46f, 0.33f, 0.22f),
            Ring(1.05f, 0.01f, 0.01f, 0.48f, 0.35f, 0.23f)
        )
        addLathe(out, rings, sides = 9, mat = 1f, smooth = false, wobbleAmp = 0.24f, wobbleSeed = 5.4f)
        return out.toFloatArray()
    }

    fun buildRockArch(): FloatArray {
        val out = ArrayList<Float>()
        // Natural sandstone arch spanning X in [-6.5, +6.5], crown at Y = 8.2
        val segs = 12
        val sides = 7
        val ringPts = Array(segs + 1) { Array(sides) { FloatArray(3) } }

        for (i in 0..segs) {
            val t = i.toFloat() / segs
            val theta = t * PI.toFloat() // 0 -> PI
            val cx = -cos(theta) * 6.5f
            val cy = sin(theta) * 8.2f - 0.8f
            // Tangent along arch
            val tx = sin(theta) * 6.5f
            val ty = cos(theta) * 8.2f
            val tLen = sqrt(tx * tx + ty * ty).coerceAtLeast(1e-4f)
            // Normal in XY plane pointing outward from arch center
            val nx = -ty / tLen
            val ny = tx / tLen
            // Thicker pillars at base, sculpted narrower bridge at top
            val rad = 1.85f - sin(theta) * 0.72f
            for (s in 0 until sides) {
                val a = (s.toFloat() / sides) * 2f * PI.toFloat()
                val wobble = 1f + sin(a * 3f + i * 1.1f) * 0.14f
                val ca = cos(a) * rad * wobble
                val sa = sin(a) * rad * 1.15f * wobble
                ringPts[i][s][0] = cx + nx * ca
                ringPts[i][s][1] = cy + ny * ca
                ringPts[i][s][2] = sa
            }
        }

        for (i in 0 until segs) {
            val shade = 0.90f + (i % 2) * 0.08f
            val r = 0.44f * shade; val g = 0.30f * shade; val b = 0.19f * shade
            for (s in 0 until sides) {
                val sn = (s + 1) % sides
                val p00 = ringPts[i][s]
                val p10 = ringPts[i + 1][s]
                val p11 = ringPts[i + 1][sn]
                val p01 = ringPts[i][sn]
                addQuad(
                    out,
                    p00[0], p00[1], p00[2],
                    p10[0], p10[1], p10[2],
                    p11[0], p11[1], p11[2],
                    p01[0], p01[1], p01[2],
                    r, g, b, 1f
                )
            }
        }
        return out.toFloatArray()
    }

    fun buildWindtrapTower(): FloatArray {
        val out = ArrayList<Float>()
        // Brutalist Dune-style sloped Imperial Windtrap / Outpost monolith (unit height ~1)
        val rings = listOf(
            Ring(0.00f, 1.15f, 1.15f, 0.30f, 0.27f, 0.23f), // heavy concrete plinth
            Ring(0.14f, 0.95f, 0.95f, 0.34f, 0.31f, 0.27f),
            Ring(0.62f, 0.68f, 0.68f, 0.38f, 0.35f, 0.30f), // tapered brutalist shaft
            Ring(0.66f, 0.78f, 0.78f, 0.24f, 0.22f, 0.20f), // louver collar 1
            Ring(0.76f, 0.72f, 0.72f, 0.38f, 0.35f, 0.30f),
            Ring(0.80f, 0.80f, 0.80f, 0.22f, 0.20f, 0.19f), // louver collar 2
            Ring(0.96f, 0.56f, 0.56f, 0.42f, 0.38f, 0.33f), // crown
            Ring(1.00f, 0.01f, 0.01f, 0.36f, 0.33f, 0.28f)
        )
        addLathe(out, rings, sides = 4, mat = 2f, smooth = false)
        // Glowing amber Imperial navigation beacon on peak
        val beacon = buildOctahedronOffset(0f, 1.05f, 0f, 0.14f, 0.06f, 1.0f, 0.72f, 0.24f, 3f)
        for (f in beacon) out.add(f)
        return out.toFloatArray()
    }

    // ---- World Props (Spice Blow, Dew Agave, Crashed Ornithopter, Stilltent) ----

    fun buildSpiceCrater(): FloatArray {
        val out = ArrayList<Float>()
        // Raised crater rim with dark violet-amber melange basin
        val rings = listOf(
            Ring(0.00f, 4.4f, 4.4f, 0.66f, 0.38f, 0.24f),
            Ring(0.55f, 3.1f, 3.1f, 0.52f, 0.22f, 0.36f),
            Ring(0.18f, 1.9f, 1.9f, 0.46f, 0.15f, 0.44f),
            Ring(0.12f, 0.01f, 0.01f, 0.58f, 0.20f, 0.54f)
        )
        addLathe(out, rings, sides = 14, mat = 2f, smooth = true, wobbleAmp = 0.12f, wobbleSeed = 1.7f)
        return out.toFloatArray()
    }

    fun buildSpiceCluster(): FloatArray {
        val out = ArrayList<Float>()
        // Cluster of 4 jagged glowing melange spires
        val specs = arrayOf(
            floatArrayOf(0.0f, 0.0f, 0.55f, 2.3f),
            floatArrayOf(0.75f, 0.45f, 0.36f, 1.45f),
            floatArrayOf(-0.68f, 0.52f, 0.34f, 1.3f),
            floatArrayOf(0.15f, -0.78f, 0.32f, 1.2f)
        )
        for (sp in specs) {
            val rings = listOf(
                Ring(0.0f, sp[2], sp[2], 0.75f, 0.25f, 0.90f),
                Ring(sp[3] * 0.65f, sp[2] * 0.65f, sp[2] * 0.65f, 0.92f, 0.42f, 1.0f),
                Ring(sp[3], 0.01f, 0.01f, 1.0f, 0.78f, 1.0f)
            )
            addLathe(out, rings, sides = 5, mat = 3f, smooth = false, ox = sp[0], oz = sp[1])
        }
        return out.toFloatArray()
    }

    fun buildSpiceRing(): FloatArray {
        val out = ArrayList<Float>()
        // Rising glowing spice vapor halo
        val sides = 14
        val rIn = 1.35f; val rOut = 1.75f
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / sides) * 2f * PI.toFloat()
            addQuad(
                out,
                cos(a0) * rIn, 0f, sin(a0) * rIn,
                cos(a1) * rIn, 0f, sin(a1) * rIn,
                cos(a1) * rOut, 0.28f, sin(a1) * rOut,
                cos(a0) * rOut, 0.28f, sin(a0) * rOut,
                0.88f, 0.42f, 1.0f, 3f
            )
        }
        return out.toFloatArray()
    }

    fun buildDewPlant(): FloatArray {
        val out = ArrayList<Float>()
        // 8 arched desert agave / aloe fronds curving gracefully outward
        val count = 8
        for (i in 0 until count) {
            val a = i * (2f * PI.toFloat() / count)
            val dx = cos(a); val dz = sin(a)
            val px = -dz; val pz = dx
            val hMid = 0.65f + (i % 2) * 0.16f
            val rMid = 0.55f
            val rTip = 1.18f + (i % 2) * 0.18f
            val hTip = 0.48f + (i % 2) * 0.14f
            // Lower blade segment
            addQuad(
                out,
                px * 0.14f, 0.05f, pz * 0.14f,
                -px * 0.14f, 0.05f, -pz * 0.14f,
                dx * rMid - px * 0.11f, hMid, dz * rMid - pz * 0.11f,
                dx * rMid + px * 0.11f, hMid, dz * rMid + pz * 0.11f,
                0.18f, 0.36f, 0.22f, 2f
            )
            // Tapered arched tip
            addTri(
                out,
                dx * rMid + px * 0.11f, hMid, dz * rMid + pz * 0.11f,
                dx * rMid - px * 0.11f, hMid, dz * rMid - pz * 0.11f,
                dx * rTip, hTip, dz * rTip,
                0.24f, 0.46f, 0.28f, 2f
            )
        }
        return out.toFloatArray()
    }

    fun buildDewPods(): FloatArray {
        val out = ArrayList<Float>()
        val offsets = arrayOf(
            floatArrayOf(0f, 0.46f, 0f, 0.24f),
            floatArrayOf(0.28f, 0.36f, 0.16f, 0.16f),
            floatArrayOf(-0.24f, 0.34f, -0.20f, 0.15f)
        )
        for (o in offsets) {
            val p = buildOctahedronOffset(o[0], o[1], o[2], o[3], o[3] * 1.35f, 0.25f, 0.90f, 1.0f, 3f)
            for (f in p) out.add(f)
        }
        return out.toFloatArray()
    }

    fun buildCrashedOrnithopter(): FloatArray {
        val out = ArrayList<Float>()
        // Tapered dragonfly hull half-buried in sand (along Z axis)
        val hullRings = listOf(
            Ring(-1.9f, 0.02f, 0.02f, 0.32f, 0.30f, 0.28f),
            Ring(-1.0f, 0.48f, 0.38f, 0.36f, 0.34f, 0.30f),
            Ring( 0.2f, 0.56f, 0.46f, 0.40f, 0.37f, 0.32f),
            Ring( 1.5f, 0.26f, 0.22f, 0.32f, 0.30f, 0.28f),
            Ring( 2.4f, 0.04f, 0.04f, 0.28f, 0.26f, 0.24f)
        )
        // Rotate lathe so hull lies horizontally along Z
        val raw = ArrayList<Float>()
        addLathe(raw, hullRings, sides = 8, mat = 2f, smooth = false)
        var i = 0
        while (i < raw.size) {
            val x = raw[i]; val y = raw[i + 1]; val z = raw[i + 2]
            val nx = raw[i + 3]; val ny = raw[i + 4]; val nz = raw[i + 5]
            // Swap Y -> Z, Z -> -Y
            out.add(x); out.add(-z + 0.38f); out.add(y)
            out.add(nx); out.add(-nz); out.add(ny)
            out.add(raw[i + 6]); out.add(raw[i + 7]); out.add(raw[i + 8]); out.add(raw[i + 9])
            i += 10
        }
        // Broken swept dragonfly wing blades sticking up out of the sand
        addQuad(out, 0.35f, 0.45f, -0.2f, 2.8f, 1.45f, 0.1f, 2.5f, 1.38f, 0.55f, 0.35f, 0.45f, 0.35f, 0.28f, 0.29f, 0.31f, 2f)
        addQuad(out, -0.35f, 0.38f, -0.1f, -2.1f, 0.85f, 0.4f, -1.9f, 0.76f, 0.78f, -0.35f, 0.38f, 0.32f, 0.25f, 0.26f, 0.28f, 2f)
        // Amber canopy + distress beacon
        val beacon = buildOctahedronOffset(0f, 0.92f, -0.55f, 0.22f, 0.26f, 1.0f, 0.76f, 0.22f, 3f)
        for (f in beacon) out.add(f)
        return out.toFloatArray()
    }

    fun buildStilltent(): FloatArray {
        val out = ArrayList<Float>()
        // Smooth geodesic desert survival dome (Fremen Stilltent)
        val rings = listOf(
            Ring(0.00f, 2.75f, 2.75f, 0.54f, 0.44f, 0.30f),
            Ring(0.65f, 2.62f, 2.62f, 0.68f, 0.56f, 0.40f),
            Ring(1.38f, 2.15f, 2.15f, 0.74f, 0.62f, 0.45f),
            Ring(1.98f, 1.35f, 1.35f, 0.78f, 0.66f, 0.48f),
            Ring(2.35f, 0.52f, 0.52f, 0.72f, 0.60f, 0.44f),
            Ring(2.46f, 0.01f, 0.01f, 0.68f, 0.56f, 0.40f)
        )
        addLathe(out, rings, sides = 12, mat = 2f, smooth = true)
        // Dark sealed entryway flap
        addBox(out, 0f, 0.80f, -2.42f, 1.05f, 1.45f, 0.42f, 0.14f, 0.12f, 0.10f, 2f)
        // Soft green shelter beacon at dome peak
        val beacon = buildOctahedronOffset(0f, 2.68f, 0f, 0.20f, 0.28f, 0.30f, 1.0f, 0.58f, 3f)
        for (f in beacon) out.add(f)
        return out.toFloatArray()
    }

    // ---- Shai-Hulud Sandworm ----

    fun buildWormSegment(): FloatArray {
        val out = ArrayList<Float>()
        // 16-sided smooth ringed dermal carapace with raised rib ridge
        val rings = listOf(
            Ring(-1.60f, 2.45f, 2.45f, 0.36f, 0.25f, 0.16f),
            Ring(-0.70f, 2.85f, 2.85f, 0.44f, 0.31f, 0.20f),
            Ring( 0.00f, 3.05f, 3.05f, 0.50f, 0.36f, 0.24f), // raised armor ring
            Ring( 0.70f, 2.85f, 2.85f, 0.44f, 0.31f, 0.20f),
            Ring( 1.60f, 2.45f, 2.45f, 0.36f, 0.25f, 0.16f)
        )
        val raw = ArrayList<Float>()
        addLathe(raw, rings, sides = 16, mat = 1f, smooth = true)
        var i = 0
        while (i < raw.size) {
            out.add(raw[i]); out.add(raw[i + 2]); out.add(raw[i + 1])
            out.add(raw[i + 3]); out.add(raw[i + 5]); out.add(raw[i + 4])
            out.add(raw[i + 6]); out.add(raw[i + 7]); out.add(raw[i + 8]); out.add(raw[i + 9])
            i += 10
        }
        return out.toFloatArray()
    }

    fun buildWormMaw(): FloatArray {
        val out = ArrayList<Float>()
        for (f in buildWormSegment()) out.add(f)
        val sides = 16
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / sides) * 2f * PI.toFloat()
            val am = (a0 + a1) * 0.5f
            val x0 = cos(a0) * 2.95f; val y0 = sin(a0) * 2.95f
            val x1 = cos(a1) * 2.95f; val y1 = sin(a1) * 2.95f
            // Deep shadowy furnace throat facing -Z
            addTri(out, 0f, 0f, -0.2f, x0, y0, -1.65f, x1, y1, -1.65f, 0.08f, 0.03f, 0.02f, 2f)
            // Outer ring of long pale curved crysknife teeth
            addTri(out, x0, y0, -1.65f, x1, y1, -1.65f, cos(am) * 1.15f, sin(am) * 1.15f, -2.05f, 0.96f, 0.91f, 0.80f, 2f)
            // Inner ring of teeth
            addTri(out, x0 * 0.62f, y0 * 0.62f, -1.25f, x1 * 0.62f, y1 * 0.62f, -1.25f, cos(am) * 0.35f, sin(am) * 0.35f, -1.55f, 0.88f, 0.80f, 0.68f, 2f)
        }
        return out.toFloatArray()
    }

    // ---- Utility Primitives ----

    fun buildSuspensorFlare(): FloatArray =
        buildOctahedronOffset(0f, 0f, 0f, 0.30f, 0.30f, 0.28f, 0.88f, 1.0f, 3f)

    fun buildDustMote(): FloatArray =
        buildOctahedronOffset(0f, 0f, 0f, 0.07f, 0.04f, 0.95f, 0.78f, 0.52f, 3f)

    fun buildDisc(rad: Float, sides: Int, r: Float, g: Float, b: Float, mat: Float): FloatArray {
        val out = ArrayList<Float>()
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / sides) * 2f * PI.toFloat()
            addTri(out, 0f, 0f, 0f, cos(a0) * rad, 0f, sin(a0) * rad, cos(a1) * rad, 0f, sin(a1) * rad, r, g, b, mat)
        }
        return out.toFloatArray()
    }

    private fun buildOctahedronOffset(
        ox: Float, oy: Float, oz: Float, rad: Float, h: Float, r: Float, g: Float, b: Float, mat: Float
    ): FloatArray {
        val out = ArrayList<Float>()
        val pts = arrayOf(
            floatArrayOf(rad, 0f, 0f), floatArrayOf(0f, 0f, rad),
            floatArrayOf(-rad, 0f, 0f), floatArrayOf(0f, 0f, -rad)
        )
        for (i in 0 until 4) {
            val a = pts[i]; val c = pts[(i + 1) % 4]
            addTri(out, ox, oy + h, oz, ox + a[0], oy, oz + a[2], ox + c[0], oy, oz + c[2], r, g, b, mat)
            addTri(out, ox, oy - h, oz, ox + c[0], oy, oz + c[2], ox + a[0], oy, oz + a[2], r * 0.8f, g * 0.8f, b * 0.9f, mat)
        }
        return out.toFloatArray()
    }

    private fun addLathe(
        out: ArrayList<Float>,
        rings: List<Ring>,
        sides: Int,
        mat: Float,
        smooth: Boolean,
        wobbleAmp: Float = 0f,
        wobbleSeed: Float = 0f,
        ox: Float = 0f,
        oy: Float = 0f,
        oz: Float = 0f
    ) {
        val nR = rings.size
        val pos = Array(nR) { Array(sides) { FloatArray(3) } }
        val norm = Array(nR) { Array(sides) { FloatArray(3) } }

        for (ri in 0 until nR) {
            val rg = rings[ri]
            for (si in 0 until sides) {
                val a = (si.toFloat() / sides) * 2f * PI.toFloat()
                val w = if (wobbleAmp > 0f && rg.rx > 0.05f) {
                    1f + (sin(a * 3f + wobbleSeed + ri * 0.6f) * 0.65f +
                        cos(a * 5f - wobbleSeed * 1.4f) * 0.35f) * wobbleAmp
                } else 1f
                pos[ri][si][0] = ox + cos(a) * rg.rx * w
                pos[ri][si][1] = oy + rg.y
                pos[ri][si][2] = oz + sin(a) * rg.rz * w
            }
        }

        if (smooth) {
            for (ri in 0 until nR) {
                val rPrev = (ri - 1).coerceAtLeast(0)
                val rNext = (ri + 1).coerceAtMost(nR - 1)
                for (si in 0 until sides) {
                    val sPrev = (si + sides - 1) % sides
                    val sNext = (si + 1) % sides
                    val ux = pos[ri][sNext][0] - pos[ri][sPrev][0]
                    val uy = pos[ri][sNext][1] - pos[ri][sPrev][1]
                    val uz = pos[ri][sNext][2] - pos[ri][sPrev][2]
                    val vx = pos[rNext][si][0] - pos[rPrev][si][0]
                    val vy = pos[rNext][si][1] - pos[rPrev][si][1]
                    val vz = pos[rNext][si][2] - pos[rPrev][si][2]
                    // cross(T_v, T_u) points outward
                    var nx = vy * uz - vz * uy
                    var ny = vz * ux - vx * uz
                    var nz = vx * uy - vy * ux
                    val len = sqrt(nx * nx + ny * ny + nz * nz)
                    if (len < 1e-4f) {
                        val a = (si.toFloat() / sides) * 2f * PI.toFloat()
                        nx = cos(a); ny = if (ri == nR - 1) 1f else if (ri == 0) -1f else 0f; nz = sin(a)
                        val l2 = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
                        nx /= l2; ny /= l2; nz /= l2
                    } else {
                        nx /= len; ny /= len; nz /= len
                    }
                    norm[ri][si][0] = nx; norm[ri][si][1] = ny; norm[ri][si][2] = nz
                }
            }
        }

        for (ri in 0 until nR - 1) {
            val r0 = rings[ri]
            val r1 = rings[ri + 1]
            for (si in 0 until sides) {
                val sn = (si + 1) % sides
                val p00 = pos[ri][si]; val p10 = pos[ri + 1][si]
                val p11 = pos[ri + 1][sn]; val p01 = pos[ri][sn]
                if (smooth) {
                    val n00 = norm[ri][si]; val n10 = norm[ri + 1][si]
                    val n11 = norm[ri + 1][sn]; val n01 = norm[ri][sn]
                    pushVert(out, p00, n00, r0.r, r0.g, r0.b, mat)
                    pushVert(out, p10, n10, r1.r, r1.g, r1.b, mat)
                    pushVert(out, p11, n11, r1.r, r1.g, r1.b, mat)

                    pushVert(out, p00, n00, r0.r, r0.g, r0.b, mat)
                    pushVert(out, p11, n11, r1.r, r1.g, r1.b, mat)
                    pushVert(out, p01, n01, r0.r, r0.g, r0.b, mat)
                } else {
                    val cr = (r0.r + r1.r) * 0.5f
                    val cg = (r0.g + r1.g) * 0.5f
                    val cb = (r0.b + r1.b) * 0.5f
                    addQuad(
                        out,
                        p00[0], p00[1], p00[2],
                        p10[0], p10[1], p10[2],
                        p11[0], p11[1], p11[2],
                        p01[0], p01[1], p01[2],
                        cr, cg, cb, mat
                    )
                }
            }
        }
    }

    private fun pushVert(
        out: ArrayList<Float>, p: FloatArray, n: FloatArray,
        r: Float, g: Float, b: Float, mat: Float
    ) {
        out.add(p[0]); out.add(p[1]); out.add(p[2])
        out.add(n[0]); out.add(n[1]); out.add(n[2])
        out.add(r); out.add(g); out.add(b); out.add(mat)
    }

    private fun addBox(
        out: ArrayList<Float>,
        cx: Float, cy: Float, cz: Float,
        w: Float, h: Float, d: Float,
        r: Float, g: Float, b: Float, mat: Float
    ) {
        val x0 = cx - w * 0.5f; val x1 = cx + w * 0.5f
        val y0 = cy - h * 0.5f; val y1 = cy + h * 0.5f
        val z0 = cz - d * 0.5f; val z1 = cz + d * 0.5f
        addQuad(out, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, mat)
        addQuad(out, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b, mat)
        addQuad(out, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r * 0.9f, g * 0.9f, b * 0.9f, mat)
        addQuad(out, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r * 0.9f, g * 0.9f, b * 0.9f, mat)
        addQuad(out, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, r * 1.08f, g * 1.08f, b * 1.08f, mat)
        addQuad(out, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r * 0.72f, g * 0.72f, b * 0.72f, mat)
    }

    private fun addQuad(
        out: ArrayList<Float>,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        r: Float, g: Float, b: Float, mat: Float
    ) {
        addTri(out, x0, y0, z0, x1, y1, z1, x2, y2, z2, r, g, b, mat)
        addTri(out, x0, y0, z0, x2, y2, z2, x3, y3, z3, r, g, b, mat)
    }

    private fun addTri(
        out: ArrayList<Float>,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        r: Float, g: Float, b: Float, mat: Float
    ) {
        val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
        val vx = x2 - x0; val vy = y2 - y0; val vz = z2 - z0
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= len; ny /= len; nz /= len

        fun push(px: Float, py: Float, pz: Float) {
            out.add(px); out.add(py); out.add(pz)
            out.add(nx); out.add(ny); out.add(nz)
            out.add(r); out.add(g); out.add(b); out.add(mat)
        }
        push(x0, y0, z0); push(x1, y1, z1); push(x2, y2, z2)
    }
}
EOF

# 3. DuneRenderer.kt (Dual-Tier LOD Terrain 560m Span, Articulated Character, ACES-Lite Filmic Shader)
cat << 'EOF' > "$PKG_DIR/DuneRenderer.kt"
package com.dune.arrakis

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

class DuneRenderer(
    initialBest: Int,
    private val onSaveBest: (Int) -> Unit
) : GLSurfaceView.Renderer {

    data class HudState(
        val started: Boolean = false,
        val dead: Boolean = false,
        val deathReason: String = "",
        val water: Float = 100f,
        val heat: Float = 10f,
        val suspensor: Float = 100f,
        val inShade: Boolean = false,
        val onRock: Boolean = true,
        val wormThreat: Float = 0f,
        val wormActive: Boolean = false,
        val wormX: Float = 0f,
        val wormZ: Float = 0f,
        val spice: Int = 0,
        val bestSpice: Int = 0,
        val salvage: Int = 0,
        val playerX: Float = 0f,
        val playerZ: Float = 0f,
        val camYaw: Float = 0f,
        val regionName: String = "HAGGA SOUTH BASIN",
        val nearbyPrompt: String = "",
        val toastText: String = ""
    )

    @Volatile var hudState = HudState(bestSpice = initialBest)
        private set

    @Volatile var nodesSnapshot: List<WorldGen.WorldNode> = emptyList()
        private set

    // Multi-touch inputs
    @Volatile private var inMoveX = 0f
    @Volatile private var inMoveY = 0f
    @Volatile private var inSprint = false
    @Volatile private var inGlideHeld = false
    @Volatile private var pendingJump = false
    @Volatile private var pendingHarvest = false
    @Volatile private var pendingBuild = false
    @Volatile private var pendingStart = false
    @Volatile private var pendingYawDelta = 0f
    @Volatile private var pendingPitchDelta = 0f

    // Player & survival state
    private var started = false
    private var dead = false
    private var deathReason = ""
    private var playerX = 0f
    private var playerY = 0f
    private var playerZ = 4f
    private var velY = 0f
    private var grounded = true
    private var charYawDeg = 0f
    private var moveSpeedNorm = 0f
    private var walkCycle = 0f

    private var camYaw = 0f
    private var camPitch = 0.22f
    private var aspect = 1.77f
    private val fovDeg = 60f

    private var water = 100f
    private var heat = 10f
    private var suspensor = 100f
    private var spice = 0
    private var bestSpice = initialBest
    private var salvage = 0
    private var wormThreat = 0f
    private var toastText = ""
    private var toastTimer = 0f
    private var shakeTime = 0f
    private var elapsed = 0f
    private var lastFrameNs = 0L

    // Shai-Hulud state
    private var wormActive = false
    private var wormX = 0f
    private var wormZ = 0f
    private var wormDirX = 0f
    private var wormDirZ = -1f
    private var wormTimer = 0f

    private val nodes = WorldGen.createInitialNodes()

    // Wind-blown sand dust
    private val dustCount = 48
    private val dustPos = FloatArray(dustCount * 3)

    // Matrices
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val savedMatrix = FloatArray(16)

    // Sky shader
    private var skyProg = 0
    private var skyVbo = 0
    private var uSkyFwd = 0
    private var uSkyRight = 0
    private var uSkyUp = 0
    private var uSkyAspect = 0
    private var uSkyTanHalfFov = 0
    private var uSkySunDir = 0

    // World shader
    private var worldProg = 0
    private var uMvp = 0
    private var uModel = 0
    private var uSunDir = 0
    private var uCamPos = 0

    // Dual-Tier LOD Terrain (Inner detail 44x44 + Outer horizon 36x36 = ~560m visible span!)
    private val innerN = 44
    private val innerCell = 2.8f
    private val innerVertCount = innerN * innerN
    private val innerIndexCount = (innerN - 1) * (innerN - 1) * 6
    private val innerFloats = FloatArray(innerVertCount * 10)
    private lateinit var innerVBuf: FloatBuffer
    private var innerVbo = 0
    private var innerIbo = 0
    private var lastInnerX = Int.MIN_VALUE
    private var lastInnerZ = Int.MIN_VALUE

    private val outerN = 36
    private val outerCell = 16.0f
    private val outerVertCount = outerN * outerN
    private val outerIndexCount = (outerN - 1) * (outerN - 1) * 6
    private val outerFloats = FloatArray(outerVertCount * 10)
    private lateinit var outerVBuf: FloatBuffer
    private var outerVbo = 0
    private var outerIbo = 0
    private var lastOuterX = Int.MIN_VALUE
    private var lastOuterZ = Int.MIN_VALUE

    // Sculpted meshes
    private class Mesh(val vbo: Int, val count: Int)
    private lateinit var torsoMesh: Mesh
    private lateinit var headHoodMesh: Mesh
    private lateinit var shoulderMesh: Mesh
    private lateinit var upperArmMesh: Mesh
    private lateinit var forearmMesh: Mesh
    private lateinit var thighMesh: Mesh
    private lateinit var shinBootMesh: Mesh
    private lateinit var backpackMesh: Mesh
    private lateinit var capeUpperMesh: Mesh
    private lateinit var capeLowerMesh: Mesh
    private lateinit var suspensorFlareMesh: Mesh
    private lateinit var shadowMesh: Mesh

    private lateinit var mesaMesh: Mesh
    private lateinit var cragMesh: Mesh
    private lateinit var archMesh: Mesh
    private lateinit var windtrapMesh: Mesh
    private lateinit var spiceCraterMesh: Mesh
    private lateinit var spiceClusterMesh: Mesh
    private lateinit var spiceRingMesh: Mesh
    private lateinit var dewPlantMesh: Mesh
    private lateinit var dewPodsMesh: Mesh
    private lateinit var salvageWreckMesh: Mesh
    private lateinit var stilltentMesh: Mesh
    private lateinit var wormSegMesh: Mesh
    private lateinit var wormHeadMesh: Mesh
    private lateinit var dustMoteMesh: Mesh

    private val sunX = 0.50f
    private val sunY = 0.36f
    private val sunZ = -0.78f

    fun setInput(mx: Float, my: Float, sprint: Boolean, glide: Boolean) {
        inMoveX = mx
        inMoveY = my
        inSprint = sprint
        inGlideHeld = glide
    }

    fun triggerJumpOrGlide(down: Boolean) {
        inGlideHeld = down
        if (down) pendingJump = true
    }

    fun addLookDelta(dyaw: Float, dpitch: Float) {
        pendingYawDelta += dyaw
        pendingPitchDelta += dpitch
    }

    fun requestHarvest() {
        pendingHarvest = true
    }

    fun requestBuildShelter() {
        pendingBuild = true
    }

    fun startOrRespawn() {
        pendingStart = true
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        // Sky shader
        skyProg = buildProgram(SKY_VS, SKY_FS)
        uSkyFwd = GLES30.glGetUniformLocation(skyProg, "uFwd")
        uSkyRight = GLES30.glGetUniformLocation(skyProg, "uRight")
        uSkyUp = GLES30.glGetUniformLocation(skyProg, "uUp")
        uSkyAspect = GLES30.glGetUniformLocation(skyProg, "uAspect")
        uSkyTanHalfFov = GLES30.glGetUniformLocation(skyProg, "uTanHalfFov")
        uSkySunDir = GLES30.glGetUniformLocation(skyProg, "uSunDir")

        val quad = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)
        val qBuf = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(quad)
        qBuf.position(0)
        val tmp = IntArray(1)
        GLES30.glGenBuffers(1, tmp, 0)
        skyVbo = tmp[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, qBuf, GLES30.GL_STATIC_DRAW)

        // World shader
        worldProg = buildProgram(WORLD_VS, WORLD_FS)
        uMvp = GLES30.glGetUniformLocation(worldProg, "uMVP")
        uModel = GLES30.glGetUniformLocation(worldProg, "uModel")
        uSunDir = GLES30.glGetUniformLocation(worldProg, "uSunDir")
        uCamPos = GLES30.glGetUniformLocation(worldProg, "uCamPos")

        // Dual-Tier Terrain Buffers
        val tIds = IntArray(4)
        GLES30.glGenBuffers(4, tIds, 0)
        innerVbo = tIds[0]; innerIbo = tIds[1]
        outerVbo = tIds[2]; outerIbo = tIds[3]

        innerVBuf = ByteBuffer.allocateDirect(innerFloats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, innerVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, innerFloats.size * 4, null, GLES30.GL_DYNAMIC_DRAW)
        uploadGridIndices(innerIbo, innerN)

        outerVBuf = ByteBuffer.allocateDirect(outerFloats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, outerVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, outerFloats.size * 4, null, GLES30.GL_DYNAMIC_DRAW)
        uploadGridIndices(outerIbo, outerN)

        // Build sculpted meshes
        torsoMesh = createMesh(MeshBuilder.buildTorso())
        headHoodMesh = createMesh(MeshBuilder.buildHeadHood())
        shoulderMesh = createMesh(MeshBuilder.buildShoulderPad())
        upperArmMesh = createMesh(MeshBuilder.buildLimb(0.32f, 0.082f, 0.068f, 0.44f, 0.36f, 0.25f))
        forearmMesh = createMesh(MeshBuilder.buildLimb(0.30f, 0.066f, 0.052f, 0.22f, 0.23f, 0.25f))
        thighMesh = createMesh(MeshBuilder.buildLimb(0.45f, 0.115f, 0.092f, 0.16f, 0.17f, 0.19f))
        shinBootMesh = createMesh(MeshBuilder.buildBootShin(0.47f))
        backpackMesh = createMesh(MeshBuilder.buildBackpack())
        capeUpperMesh = createMesh(MeshBuilder.buildCapeUpper())
        capeLowerMesh = createMesh(MeshBuilder.buildCapeLower())
        suspensorFlareMesh = createMesh(MeshBuilder.buildSuspensorFlare())
        shadowMesh = createMesh(MeshBuilder.buildDisc(0.92f, 14, 0.14f, 0.08f, 0.04f, 2f))

        mesaMesh = createMesh(MeshBuilder.buildMesa())
        cragMesh = createMesh(MeshBuilder.buildCrag())
        archMesh = createMesh(MeshBuilder.buildRockArch())
        windtrapMesh = createMesh(MeshBuilder.buildWindtrapTower())
        spiceCraterMesh = createMesh(MeshBuilder.buildSpiceCrater())
        spiceClusterMesh = createMesh(MeshBuilder.buildSpiceCluster())
        spiceRingMesh = createMesh(MeshBuilder.buildSpiceRing())
        dewPlantMesh = createMesh(MeshBuilder.buildDewPlant())
        dewPodsMesh = createMesh(MeshBuilder.buildDewPods())
        salvageWreckMesh = createMesh(MeshBuilder.buildCrashedOrnithopter())
        stilltentMesh = createMesh(MeshBuilder.buildStilltent())
        wormSegMesh = createMesh(MeshBuilder.buildWormSegment())
        wormHeadMesh = createMesh(MeshBuilder.buildWormMaw())
        dustMoteMesh = createMesh(MeshBuilder.buildDustMote())

        resetPlayer(startGame = false)
        initDust()
        lastFrameNs = System.nanoTime()
    }

    private fun uploadGridIndices(ibo: Int, n: Int) {
        val count = (n - 1) * (n - 1) * 6
        val indices = ShortArray(count)
        var ii = 0
        for (z in 0 until n - 1) {
            for (x in 0 until n - 1) {
                val i00 = (z * n + x).toShort()
                val i10 = (z * n + x + 1).toShort()
                val i01 = ((z + 1) * n + x).toShort()
                val i11 = ((z + 1) * n + x + 1).toShort()
                indices[ii++] = i00; indices[ii++] = i10; indices[ii++] = i01
                indices[ii++] = i10; indices[ii++] = i11; indices[ii++] = i01
            }
        }
        val buf: ShortBuffer = ByteBuffer.allocateDirect(indices.size * 2)
            .order(ByteOrder.nativeOrder()).asShortBuffer().put(indices)
        buf.position(0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, buf, GLES30.GL_STATIC_DRAW)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, fovDeg, aspect, 0.35f, 360f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameNs = now

        if (pendingStart) {
            pendingStart = false
            resetPlayer(startGame = true)
        }

        updateGame(dt)
        renderScene()
    }

    private fun resetPlayer(startGame: Boolean) {
        started = startGame
        dead = false
        deathReason = ""
        playerX = 0f
        playerZ = 4f
        playerY = WorldGen.getHeight(playerX, playerZ)
        velY = 0f
        grounded = true
        camYaw = 0f
        camPitch = 0.22f
        charYawDeg = 0f
        water = 100f
        heat = 10f
        suspensor = 100f
        wormThreat = 0f
        wormActive = false
        shakeTime = 0f
        toastText = if (startGame) "EXPLORE ARRAKIS • HOLD GLIDE OVER DUNES • WATCH WORM SIGN" else ""
        toastTimer = 4.5f
        lastInnerX = Int.MIN_VALUE
        lastOuterX = Int.MIN_VALUE
        nodesSnapshot = nodes.toList()
        publishHud("")
    }

    private fun initDust() {
        for (i in 0 until dustCount) {
            dustPos[i * 3] = playerX + (Random.nextFloat() - 0.5f) * 34f
            dustPos[i * 3 + 1] = playerY + Random.nextFloat() * 7f
            dustPos[i * 3 + 2] = playerZ + (Random.nextFloat() - 0.5f) * 34f
        }
    }

    private fun showToast(msg: String, duration: Float = 2.6f) {
        toastText = msg
        toastTimer = duration
    }

    private fun updateGame(dt: Float) {
        elapsed += dt

        // Wind-blown sand dust particles
        for (i in 0 until dustCount) {
            val base = i * 3
            dustPos[base] += 4.6f * dt
            dustPos[base + 2] += 1.6f * dt
            if (hypot(dustPos[base] - playerX, dustPos[base + 2] - playerZ) > 22f) {
                dustPos[base] = playerX + (Random.nextFloat() - 0.5f) * 36f
                dustPos[base + 2] = playerZ + (Random.nextFloat() - 0.5f) * 36f
                dustPos[base + 1] = WorldGen.getHeight(dustPos[base], dustPos[base + 2]) + 0.5f + Random.nextFloat() * 5.5f
            }
        }

        if (!started) {
            camYaw += dt * 0.12f
            updateTerrainIfNeeded()
            publishHud("")
            return
        }

        if (dead) {
            if (shakeTime > 0f) shakeTime = max(0f, shakeTime - dt)
            publishHud("")
            return
        }

        if (toastTimer > 0f) {
            toastTimer -= dt
            if (toastTimer <= 0f) toastText = ""
        }

        // Camera orbit
        val dyaw = pendingYawDelta
        val dpitch = pendingPitchDelta
        pendingYawDelta = 0f
        pendingPitchDelta = 0f
        camYaw += dyaw
        camPitch = (camPitch + dpitch).coerceIn(-0.18f, 0.90f)

        // Jump & Suspensor Belt Glide
        if (pendingJump) {
            pendingJump = false
            if (grounded) {
                velY = 11.0f
                grounded = false
            }
        }
        val gliding = !grounded && inGlideHeld && suspensor > 1f && velY < 1.2f
        if (gliding) {
            suspensor = (suspensor - dt * 20f).coerceAtLeast(0f)
        } else if (grounded) {
            suspensor = (suspensor + dt * 32f).coerceAtMost(100f)
        }

        // Movement relative to camera yaw
        val fwdX = sin(camYaw)
        val fwdZ = -cos(camYaw)
        val rightX = cos(camYaw)
        val rightZ = sin(camYaw)

        val mx = inMoveX
        val my = inMoveY
        val mag = hypot(mx, my).coerceAtMost(1f)
        val sprinting = inSprint && mag > 0.25f && water > 5f

        var moveX = 0f
        var moveZ = 0f
        if (mag > 0.08f) {
            val worldDirX = fwdX * (-my) + rightX * mx
            val worldDirZ = fwdZ * (-my) + rightZ * mx
            val dLen = hypot(worldDirX, worldDirZ).coerceAtLeast(1e-4f)
            val ux = worldDirX / dLen
            val uz = worldDirZ / dLen
            val baseSpeed = when {
                gliding -> 18.2f
                sprinting -> 15.2f
                else -> 8.2f
            }
            val speed = baseSpeed * mag
            moveX = ux * speed
            moveZ = uz * speed

            val targetDeg = atan2(-ux, -uz) * (180f / PI.toFloat())
            var diff = targetDeg - charYawDeg
            while (diff > 180f) diff -= 360f
            while (diff < -180f) diff += 360f
            charYawDeg += diff * (dt * 11f).coerceAtMost(1f)
            moveSpeedNorm = (speed / 15.2f).coerceIn(0f, 1f)
            walkCycle += dt * (if (sprinting) 13.5f else 8.8f)
        } else {
            moveSpeedNorm *= (1f - dt * 10f).coerceAtLeast(0f)
        }

        val lim = WorldGen.WORLD_LIMIT
        var nextX = (playerX + moveX * dt).coerceIn(-lim, lim)
        var nextZ = (playerZ + moveZ * dt).coerceIn(-lim, lim)

        // Solid collision against mesas, crags, and windtrap bases (arches are pass-through!)
        for (lm in WorldGen.landmarks) {
            if (lm.type == WorldGen.LandmarkType.ARCH) continue
            val dx = nextX - lm.x
            val dz = nextZ - lm.z
            val colR = when (lm.type) {
                WorldGen.LandmarkType.MESA -> lm.radius * 0.88f
                WorldGen.LandmarkType.WINDTRAP -> lm.radius * 1.0f
                else -> lm.radius * 0.85f
            } + 0.6f
            val dSq = dx * dx + dz * dz
            if (dSq < colR * colR && dSq > 1e-5f) {
                val baseH = WorldGen.getHeight(lm.x, lm.z)
                if (playerY < baseH + lm.height * 0.9f) {
                    val d = sqrt(dSq)
                    nextX = lm.x + (dx / d) * colR
                    nextZ = lm.z + (dz / d) * colR
                }
            }
        }
        playerX = nextX
        playerZ = nextZ

        // Vertical physics
        val gravity = if (gliding) 3.6f else 23.0f
        velY -= gravity * dt
        if (gliding && velY < -2.1f) velY = -2.1f
        playerY += velY * dt

        val groundY = WorldGen.getHeight(playerX, playerZ)
        if (playerY <= groundY) {
            playerY = groundY
            velY = 0f
            grounded = true
        }

        updateTerrainIfNeeded()

        // Biome & shade checks
        val onRock = WorldGen.rockFactor(playerX, playerZ) > 0.34f
        var inShade = false
        for (lm in WorldGen.landmarks) {
            val shadeR = if (lm.type == WorldGen.LandmarkType.ARCH) 6.5f else lm.radius + 4.0f
            if (hypot(playerX - lm.x, playerZ - lm.z) < shadeR) {
                inShade = true
                break
            }
        }
        for (n in nodes) {
            if (n.type == WorldGen.NodeType.SHELTER && hypot(playerX - n.x, playerZ - n.z) < 5.5f) {
                inShade = true
                water = (water + dt * 12f).coerceAtMost(100f)
            }
        }

        // Hydration & heat
        if (inShade) {
            heat = (heat - dt * 18f).coerceAtLeast(0f)
            water = (water - dt * 0.25f).coerceAtLeast(0f)
        } else {
            val heatGain = if (sprinting) 2.8f else 1.15f
            heat = (heat + dt * heatGain).coerceAtMost(100f)
            val waterDrain = 0.65f + (if (sprinting) 1.1f else 0f) + (heat / 100f) * 1.2f
            water = (water - dt * waterDrain).coerceAtLeast(0f)
        }

        if (water <= 0f) {
            triggerDeath("CLAIMED BY DEHYDRATION")
            return
        }

        // Nodes proximity & harvest
        var nearby: WorldGen.WorldNode? = null
        var bestDist = 5.0f
        for (n in nodes) {
            if (!n.active) {
                n.respawnTimer -= dt
                if (n.respawnTimer <= 0f) n.active = true
                continue
            }
            if (n.type == WorldGen.NodeType.SHELTER) continue
            val d = hypot(playerX - n.x, playerZ - n.z)
            if (d < bestDist) {
                bestDist = d
                nearby = n
            }
        }

        val prompt = when (nearby?.type) {
            WorldGen.NodeType.SPICE -> "TAP [USE] TO HARVEST SPICE MELANGE (+25)"
            WorldGen.NodeType.DEW -> "TAP [USE] TO COLLECT DEW (+45% WATER)"
            WorldGen.NodeType.SALVAGE -> "TAP [USE] TO SALVAGE ORNITHOPTER WRECK (+1)"
            else -> ""
        }

        if (pendingHarvest) {
            pendingHarvest = false
            if (nearby != null) {
                nearby.active = false
                nearby.respawnTimer = 50f
                when (nearby.type) {
                    WorldGen.NodeType.SPICE -> {
                        spice += 25
                        if (spice > bestSpice) {
                            bestSpice = spice
                            onSaveBest(bestSpice)
                        }
                        wormThreat = (wormThreat + 0.20f).coerceAtMost(1f)
                        showToast("HARVESTED +25 SPICE MELANGE!")
                    }
                    WorldGen.NodeType.DEW -> {
                        water = (water + 45f).coerceAtMost(100f)
                        heat = (heat - 22f).coerceAtLeast(0f)
                        showToast("STILLSUIT REFILLED (+45% WATER)")
                    }
                    WorldGen.NodeType.SALVAGE -> {
                        salvage += 1
                        showToast("SALVAGE COLLECTED ($salvage/3 FOR STILLTENT)")
                    }
                    else -> {}
                }
                nodesSnapshot = nodes.toList()
            }
        }

        if (pendingBuild) {
            pendingBuild = false
            if (salvage >= 3) {
                salvage -= 3
                nodes.add(WorldGen.WorldNode(WorldGen.NodeType.SHELTER, playerX, playerZ))
                nodesSnapshot = nodes.toList()
                showToast("STILLTENT DEPLOYED (SHADE & WATER REFILL)")
            } else {
                showToast("NEED 3 SALVAGE TO BUILD STILLTENT ($salvage/3)")
            }
        }

        // Shai-Hulud Sandworm vibration & chase
        if (!wormActive) {
            if (onRock) {
                wormThreat = (wormThreat - dt * 0.28f).coerceAtLeast(0f)
            } else {
                val vibration = when {
                    !grounded -> 0.015f
                    sprinting -> 0.135f
                    moveSpeedNorm > 0.15f -> 0.058f
                    else -> -0.04f
                }
                wormThreat = (wormThreat + vibration * dt).coerceIn(0f, 1f)
                if (wormThreat >= 0.99f) spawnWorm()
            }
        } else {
            wormTimer -= dt
            val toPX = playerX - wormX
            val toPZ = playerZ - wormZ
            val dist = hypot(toPX, toPZ).coerceAtLeast(0.01f)
            val turnRate = if (onRock) 0.15f else 1.75f
            wormDirX += (toPX / dist - wormDirX) * (dt * turnRate).coerceAtMost(1f)
            wormDirZ += (toPZ / dist - wormDirZ) * (dt * turnRate).coerceAtMost(1f)
            val dLen = hypot(wormDirX, wormDirZ).coerceAtLeast(1e-4f)
            wormDirX /= dLen
            wormDirZ /= dLen

            wormX += wormDirX * 16.5f * dt
            wormZ += wormDirZ * 16.5f * dt

            if (WorldGen.rockFactor(wormX, wormZ) > 0.62f || wormTimer <= 0f) {
                wormActive = false
                wormThreat = 0.22f
                showToast("SHAI-HULUD SUBMERGED INTO THE DEEP ERG")
            } else if (!onRock && dist < 4.0f && (playerY - groundY) < 5.0f) {
                triggerDeath("DEVOURED BY SHAI-HULUD")
                return
            }
            if (dist < 34f) shakeTime = max(shakeTime, 0.25f)
        }

        if (shakeTime > 0f) shakeTime = max(0f, shakeTime - dt)
        publishHud(prompt, onRock, inShade)
    }

    private fun spawnWorm() {
        wormActive = true
        wormTimer = 15f
        val angle = camYaw + (Random.nextFloat() - 0.5f) * 1.5f
        wormX = playerX + sin(angle) * 56f
        wormZ = playerZ - cos(angle) * 56f
        val dx = playerX - wormX
        val dz = playerZ - wormZ
        val len = hypot(dx, dz).coerceAtLeast(1f)
        wormDirX = dx / len
        wormDirZ = dz / len
        shakeTime = 1.6f
        showToast("!! SHAI-HULUD BREACHING — REACH BEDROCK !!", 3.5f)
    }

    private fun triggerDeath(reason: String) {
        dead = true
        deathReason = reason
        shakeTime = 0.8f
        publishHud("")
    }

    private fun publishHud(prompt: String, onRock: Boolean = true, inShade: Boolean = false) {
        hudState = HudState(
            started = started,
            dead = dead,
            deathReason = deathReason,
            water = water,
            heat = heat,
            suspensor = suspensor,
            inShade = inShade,
            onRock = onRock,
            wormThreat = wormThreat,
            wormActive = wormActive,
            wormX = wormX,
            wormZ = wormZ,
            spice = spice,
            bestSpice = bestSpice,
            salvage = salvage,
            playerX = playerX,
            playerZ = playerZ,
            camYaw = camYaw,
            regionName = WorldGen.getRegionName(playerX, playerZ),
            nearbyPrompt = prompt,
            toastText = toastText
        )
    }

    private fun updateTerrainIfNeeded() {
        // 1. Inner high-detail terrain (updates every 2.8m)
        val ixSnap = floor(playerX / innerCell).toInt()
        val izSnap = floor(playerZ / innerCell).toInt()
        if (ixSnap != lastInnerX || izSnap != lastInnerZ) {
            lastInnerX = ixSnap
            lastInnerZ = izSnap
            fillTerrainGrid(
                floats = innerFloats,
                vbuf = innerVBuf,
                vbo = innerVbo,
                n = innerN,
                cell = innerCell,
                centerX = ixSnap * innerCell,
                centerZ = izSnap * innerCell,
                isOuter = false
            )
        }

        // 2. Outer horizon terrain (updates only every 16m, covers 560m across!)
        val oxSnap = (playerX / outerCell).roundToInt()
        val ozSnap = (playerZ / outerCell).roundToInt()
        if (oxSnap != lastOuterX || ozSnap != lastOuterZ) {
            lastOuterX = oxSnap
            lastOuterZ = ozSnap
            fillTerrainGrid(
                floats = outerFloats,
                vbuf = outerVBuf,
                vbo = outerVbo,
                n = outerN,
                cell = outerCell,
                centerX = oxSnap * outerCell,
                centerZ = ozSnap * outerCell,
                isOuter = true
            )
        }
    }

    private fun fillTerrainGrid(
        floats: FloatArray,
        vbuf: FloatBuffer,
        vbo: Int,
        n: Int,
        cell: Float,
        centerX: Float,
        centerZ: Float,
        isOuter: Boolean
    ) {
        val half = (n / 2) * cell
        val originX = centerX - half
        val originZ = centerZ - half
        val norm = FloatArray(3)
        var idx = 0

        for (iz in 0 until n) {
            val wz = originZ + iz * cell
            for (ix in 0 until n) {
                val wx = originX + ix * cell
                var wy = WorldGen.getHeight(wx, wz)
                val rock = WorldGen.rockFactor(wx, wz)
                WorldGen.getNormal(wx, wz, norm)

                if (!isOuter) {
                    // Skirt drop on very outer edge of inner grid to hide LOD stitch
                    if (ix == 0 || ix == n - 1 || iz == 0 || iz == n - 1) {
                        wy -= 1.8f
                    }
                } else {
                    // Depress outer mesh slightly inside inner-grid footprint so zero Z-fighting
                    val d = hypot(wx - centerX, wz - centerZ)
                    if (d < 52f) {
                        val t = ((52f - d) / 10f).coerceIn(0f, 1f)
                        wy -= 1.5f * t
                    }
                }

                val elevT = ((wy + 6f) / 16f).coerceIn(0f, 1f)
                val sr = 0.79f + elevT * 0.15f
                val sg = 0.51f + elevT * 0.17f
                val sb = 0.24f + elevT * 0.12f

                val rr = 0.35f + elevT * 0.10f
                val rg = 0.25f + elevT * 0.08f
                val rb = 0.17f + elevT * 0.06f

                floats[idx++] = wx
                floats[idx++] = wy
                floats[idx++] = wz
                floats[idx++] = norm[0]
                floats[idx++] = norm[1]
                floats[idx++] = norm[2]
                floats[idx++] = sr * (1f - rock) + rr * rock
                floats[idx++] = sg * (1f - rock) + rg * rock
                floats[idx++] = sb * (1f - rock) + rb * rock
                floats[idx++] = rock
            }
        }

        vbuf.position(0)
        vbuf.put(floats)
        vbuf.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, floats.size * 4, vbuf)
    }

    private fun renderScene() {
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)

        val fwdX = sin(camYaw)
        val fwdZ = -cos(camYaw)
        val rightX = cos(camYaw)
        val rightZ = sin(camYaw)

        val shakeX = if (shakeTime > 0f) (Random.nextFloat() - 0.5f) * 0.32f * shakeTime else 0f
        val shakeY = if (shakeTime > 0f) (Random.nextFloat() - 0.5f) * 0.32f * shakeTime else 0f

        val camDist = 6.2f
        val shoulder = 0.72f
        val camX = playerX - fwdX * camDist * cos(camPitch) + rightX * shoulder + shakeX
        val camZ = playerZ - fwdZ * camDist * cos(camPitch) + rightZ * shoulder
        val desiredCamY = playerY + 1.95f + sin(camPitch) * camDist + shakeY
        val camY = max(desiredCamY, WorldGen.getHeight(camX, camZ) + 1.0f)

        val lookX = playerX + fwdX * 10f + rightX * 0.48f
        val lookY = playerY + 1.55f - sin(camPitch) * 2.4f
        val lookZ = playerZ + fwdZ * 10f + rightZ * 0.48f

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Exact camera basis for procedural sky dome
        var fx = lookX - camX; var fy = lookY - camY; var fz = lookZ - camZ
        val fLen = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-5f)
        fx /= fLen; fy /= fLen; fz /= fLen
        var rx = -fz; var ry = 0f; var rz = fx
        val rLen = sqrt(rx * rx + rz * rz).coerceAtLeast(1e-5f)
        rx /= rLen; rz /= rLen
        val ux = ry * fz - rz * fy
        val uy = rz * fx - rx * fz
        val uz = rx * fy - ry * fx

        // 1. Arrakis Sky Dome
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(skyProg)
        GLES30.glUniform3f(uSkyFwd, fx, fy, fz)
        GLES30.glUniform3f(uSkyRight, rx, ry, rz)
        GLES30.glUniform3f(uSkyUp, ux, uy, uz)
        GLES30.glUniform1f(uSkyAspect, aspect)
        GLES30.glUniform1f(uSkyTanHalfFov, tan((fovDeg * 0.5f) * PI.toFloat() / 180f))
        GLES30.glUniform3f(uSkySunDir, sunX, sunY, sunZ)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)

        // 2. World Pass
        GLES30.glUseProgram(worldProg)
        GLES30.glUniform3f(uSunDir, sunX, sunY, sunZ)
        GLES30.glUniform3f(uCamPos, camX, camY, camZ)

        // 2a. Dual-Tier Terrain (Inner detail + Outer horizon out to ~280m)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)

        bindVertexAttribs(innerVbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, innerIbo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, innerIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        bindVertexAttribs(outerVbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, outerIbo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, outerIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        // 2b. Eroded Mesas, Crags, Stone Arches, and Imperial Windtrap Towers (visible out to 300m!)
        for (lm in WorldGen.landmarks) {
            if (hypot(lm.x - playerX, lm.z - playerZ) > 300f) continue
            val ly = WorldGen.getHeight(lm.x, lm.z) - 1.4f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, lm.x, ly, lm.z)
            Matrix.rotateM(modelMatrix, 0, lm.rotY, 0f, 1f, 0f)
            when (lm.type) {
                WorldGen.LandmarkType.MESA -> {
                    Matrix.scaleM(modelMatrix, 0, lm.radius, lm.height, lm.radius)
                    drawMesh(mesaMesh)
                }
                WorldGen.LandmarkType.CRAG -> {
                    Matrix.scaleM(modelMatrix, 0, lm.radius, lm.height, lm.radius)
                    drawMesh(cragMesh)
                }
                WorldGen.LandmarkType.ARCH -> {
                    Matrix.scaleM(modelMatrix, 0, lm.radius, lm.height, lm.radius)
                    drawMesh(archMesh)
                }
                WorldGen.LandmarkType.WINDTRAP -> {
                    Matrix.scaleM(modelMatrix, 0, lm.radius, lm.height, lm.radius)
                    drawMesh(windtrapMesh)
                }
            }
        }

        // 2c. World Nodes
        for (n in nodes) {
            if (!n.active) continue
            val dist = hypot(n.x - playerX, n.z - playerZ)
            if (dist > 250f) continue
            val ny = WorldGen.getHeight(n.x, n.z)
            when (n.type) {
                WorldGen.NodeType.SPICE -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny - 0.1f, n.z)
                    drawMesh(spiceCraterMesh)

                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny + 0.1f, n.z)
                    Matrix.rotateM(modelMatrix, 0, n.x * 5f, 0f, 1f, 0f)
                    drawMesh(spiceClusterMesh)

                    // Rising glowing spice vapor halo visible from far away
                    val ringLift = ((elapsed * 1.4f + n.x * 0.1f) % 4.5f)
                    val ringScale = 0.7f + ringLift * 0.22f
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny + 1.0f + ringLift, n.z)
                    Matrix.rotateM(modelMatrix, 0, elapsed * 40f, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, ringScale, 1f, ringScale)
                    drawMesh(spiceRingMesh)
                }
                WorldGen.NodeType.DEW -> {
                    if (dist > 140f) continue
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny, n.z)
                    drawMesh(dewPlantMesh)
                    drawMesh(dewPodsMesh)
                }
                WorldGen.NodeType.SALVAGE -> {
                    if (dist > 180f) continue
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny - 0.1f, n.z)
                    Matrix.rotateM(modelMatrix, 0, n.x * 11f, 0f, 1f, 0f)
                    Matrix.rotateM(modelMatrix, 0, 10f, 0f, 0f, 1f)
                    drawMesh(salvageWreckMesh)
                }
                WorldGen.NodeType.SHELTER -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny - 0.15f, n.z)
                    drawMesh(stilltentMesh)
                }
            }
        }

        // 2d. Articulated Stillsuit Survivor
        renderCharacter()

        // 2e. Shai-Hulud Sandworm
        if (wormActive) {
            val wormYaw = atan2(-wormDirX, -wormDirZ) * (180f / PI.toFloat())
            for (seg in 0 until 18) {
                val distBack = seg * 2.55f
                val sway = sin(elapsed * 5.0f - seg * 0.52f) * 1.6f
                val perpX = -wormDirZ
                val perpZ = wormDirX
                val sx = wormX - wormDirX * distBack + perpX * sway
                val sz = wormZ - wormDirZ * distBack + perpZ * sway
                val arch = sin((seg / 17f) * PI.toFloat()) * 4.8f - 0.5f
                val sy = WorldGen.getHeight(sx, sz) + arch + 2.0f

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, sx, sy, sz)
                Matrix.rotateM(modelMatrix, 0, wormYaw, 0f, 1f, 0f)
                val taper = 1.18f - (seg / 22f) * 0.45f
                Matrix.scaleM(modelMatrix, 0, taper, taper, taper)
                drawMesh(if (seg == 0) wormHeadMesh else wormSegMesh)
            }
        }

        // 2f. Blowing desert dust
        for (i in 0 until dustCount) {
            val base = i * 3
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, dustPos[base], dustPos[base + 1], dustPos[base + 2])
            drawMesh(dustMoteMesh)
        }
    }

    private fun renderCharacter() {
        val groundY = WorldGen.getHeight(playerX, playerZ)
        val heightAbove = (playerY - groundY).coerceAtLeast(0f)

        // Contact ground shadow
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, playerX, groundY + 0.08f, playerZ)
        val shScale = (1f - heightAbove * 0.06f).coerceIn(0.32f, 1f)
        Matrix.scaleM(modelMatrix, 0, shScale, 1f, shScale)
        drawMesh(shadowMesh)

        val bob = if (grounded) sin(walkCycle * 2f) * 0.055f * moveSpeedNorm else 0f
        val stride = sin(walkCycle)
        val strideCos = cos(walkCycle)
        val lean = if (!grounded && inGlideHeld) 22f else moveSpeedNorm * 11f

        // Base character root matrix
        fun setRoot() {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, playerX, playerY + bob, playerZ)
            Matrix.rotateM(modelMatrix, 0, charYawDeg, 0f, 1f, 0f)
        }

        // Torso (from hips y=0.92 up to shoulders y=1.58)
        setRoot()
        Matrix.translateM(modelMatrix, 0, 0f, 0.90f, 0f)
        Matrix.rotateM(modelMatrix, 0, -lean, 1f, 0f, 0f)
        System.arraycopy(modelMatrix, 0, savedMatrix, 0, 16)
        drawMesh(torsoMesh)

        // Head & Desert Hood attached to torso top
        System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, 0.67f, 0f)
        Matrix.rotateM(modelMatrix, 0, lean * 0.6f, 1f, 0f, 0f)
        drawMesh(headHoodMesh)

        // Stillsuit Reclaimer Backpack
        System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, 0.36f, 0.22f)
        drawMesh(backpackMesh)

        // 2-Segment Flowing Desert Cloak (chained at mid-back for wave ripple!)
        val cape1 = 15f + moveSpeedNorm * 28f + (if (!grounded) 18f else 0f) + sin(elapsed * 6.5f) * 6f
        val cape2 = 8f + moveSpeedNorm * 16f + sin(elapsed * 6.5f - 1.2f) * 10f
        System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, 0.62f, 0.14f)
        Matrix.rotateM(modelMatrix, 0, cape1, 1f, 0f, 0f)
        drawMesh(capeUpperMesh)
        Matrix.translateM(modelMatrix, 0, 0f, -0.55f, 0.06f)
        Matrix.rotateM(modelMatrix, 0, cape2, 1f, 0f, 0f)
        drawMesh(capeLowerMesh)

        // Left & Right Articulated Arms (Shoulder Pad -> Upper Arm -> Elbow -> Forearm)
        for (side in floatArrayOf(-1f, 1f)) {
            val armSwing = if (grounded) stride * side * 34f * moveSpeedNorm else -25f
            val elbowBend = if (grounded) (18f + max(0f, -stride * side) * 28f * moveSpeedNorm) else 32f

            System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
            Matrix.translateM(modelMatrix, 0, side * 0.30f, 0.56f, 0f)
            drawMesh(shoulderMesh)

            Matrix.rotateM(modelMatrix, 0, armSwing, 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, side * 8f, 0f, 0f, 1f)
            drawMesh(upperArmMesh)

            Matrix.translateM(modelMatrix, 0, 0f, -0.32f, 0f)
            Matrix.rotateM(modelMatrix, 0, elbowBend, 1f, 0f, 0f)
            drawMesh(forearmMesh)
        }

        // Left & Right Articulated Legs (Hip -> Thigh -> Knee -> Shin & Boot)
        for (side in floatArrayOf(-1f, 1f)) {
            val phase = if (side < 0f) stride else -stride
            val phaseCos = if (side < 0f) strideCos else -strideCos
            val hipAngle = if (grounded) phase * 38f * moveSpeedNorm else (if (side < 0f) 26f else -14f)
            val kneeBend = if (grounded) {
                -(max(0f, phaseCos) * 44f * moveSpeedNorm + 6f * moveSpeedNorm)
            } else {
                -38f
            }

            setRoot()
            Matrix.translateM(modelMatrix, 0, side * 0.14f, 0.92f, 0f)
            Matrix.rotateM(modelMatrix, 0, hipAngle, 1f, 0f, 0f)
            drawMesh(thighMesh)

            Matrix.translateM(modelMatrix, 0, 0f, -0.45f, 0f)
            Matrix.rotateM(modelMatrix, 0, kneeBend, 1f, 0f, 0f)
            drawMesh(shinBootMesh)
        }

        // Holtzman Suspensor Belt Flare
        if (!grounded && inGlideHeld && suspensor > 1f) {
            System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
            Matrix.translateM(modelMatrix, 0, 0f, 0.16f, 0.22f)
            Matrix.rotateM(modelMatrix, 0, elapsed * 380f, 0f, 1f, 0f)
            drawMesh(suspensorFlareMesh)
        }
    }

    private fun drawMesh(mesh: Mesh) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
        bindVertexAttribs(mesh.vbo)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, mesh.count)
    }

    private fun bindVertexAttribs(vbo: Int) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 40, 0)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 40, 12)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, 40, 24)
        GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, 40, 36)
    }

    private fun createMesh(data: FloatArray): Mesh {
        val buf = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(data)
        buf.position(0)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buf, GLES30.GL_STATIC_DRAW)
        return Mesh(ids[0], data.size / 10)
    }

    private fun buildProgram(vs: String, fs: String): Int {
        val v = compileShader(GLES30.GL_VERTEX_SHADER, vs)
        val f = compileShader(GLES30.GL_FRAGMENT_SHADER, fs)
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, v)
        GLES30.glAttachShader(p, f)
        GLES30.glLinkProgram(p)
        return p
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        return s
    }

    companion object {
        private const val SKY_VS = """#version 300 es
layout(location = 0) in vec2 aPos;
out vec2 vNdc;
void main() {
    vNdc = aPos;
    gl_Position = vec4(aPos, 0.999, 1.0);
}
"""

        private const val SKY_FS = """#version 300 es
precision highp float;
in vec2 vNdc;
uniform vec3 uFwd;
uniform vec3 uRight;
uniform vec3 uUp;
uniform float uAspect;
uniform float uTanHalfFov;
uniform vec3 uSunDir;
out vec4 fragColor;

void main() {
    vec3 dir = normalize(uFwd + uRight * (vNdc.x * uAspect * uTanHalfFov) + uUp * (vNdc.y * uTanHalfFov));
    float h = clamp(dir.y, 0.0, 1.0);

    vec3 horizonCol = vec3(0.91, 0.63, 0.37);
    vec3 midCol     = vec3(0.73, 0.45, 0.27);
    vec3 zenithCol  = vec3(0.22, 0.27, 0.40);

    vec3 sky = mix(horizonCol, midCol, smoothstep(0.0, 0.26, h));
    sky = mix(sky, zenithCol, smoothstep(0.18, 0.85, h));

    vec3 L = normalize(uSunDir);
    float sunDot = max(dot(dir, L), 0.0);
    float sunDisc = smoothstep(0.9965, 0.9985, sunDot);
    float sunHalo = pow(sunDot, 14.0) * 0.48 + pow(sunDot, 120.0) * 0.80;
    sky += vec3(1.0, 0.84, 0.52) * sunHalo + vec3(1.0, 0.96, 0.82) * sunDisc;

    float dustBand = exp(-abs(dir.y) * 8.5) * 0.26;
    sky = mix(sky, vec3(0.93, 0.66, 0.40), dustBand);

    // Subtle filmic curve matching world pass
    sky = (sky * (2.2 * sky + 0.04)) / (sky * (2.15 * sky + 0.56) + 0.12);
    fragColor = vec4(sky, 1.0);
}
"""

        private const val WORLD_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec3 aColor;
layout(location = 3) in float aMat;

uniform mat4 uMVP;
uniform mat4 uModel;

out vec3 vWorldPos;
out vec3 vNormal;
out vec3 vColor;
out float vMat;

void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    vWorldPos = wp.xyz;
    vNormal = normalize(mat3(uModel) * aNormal);
    vColor = aColor;
    vMat = aMat;
    gl_Position = uMVP * vec4(aPos, 1.0);
}
"""

        private const val WORLD_FS = """#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec3 vColor;
in float vMat;

uniform vec3 uSunDir;
uniform vec3 uCamPos;

out vec4 fragColor;

void main() {
    vec3 N = normalize(vNormal);
    vec3 L = normalize(uSunDir);
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 baseCol = vColor;
    float dist = length(uCamPos - vWorldPos);

    // Fog color matched to filmic Arrakis horizon
    vec3 fogColor = vec3(0.84, 0.58, 0.36);

    if (vMat > 2.5) {
        float fogE = clamp((dist - 90.0) / 210.0, 0.0, 0.65);
        vec3 colE = mix(baseCol * 1.25, fogColor, fogE);
        fragColor = vec4(colE, 1.0);
        return;
    }

    float specStrength = 0.14;
    float specPower = 24.0;

    if (vMat < 0.99) {
        // Lightweight wind-carved sand ripples (faded out past 90m to avoid aliasing)
        float sandMask = (1.0 - clamp(vMat, 0.0, 1.0)) * clamp(1.0 - dist / 95.0, 0.0, 1.0);
        float phase = vWorldPos.x * 2.4 + vWorldPos.z * 1.45 + sin(vWorldPos.z * 0.25) * 2.0;
        float r1 = sin(phase);
        N = normalize(N + vec3(r1 * 0.08, 0.0, cos(phase * 0.5) * 0.04) * sandMask);
        baseCol *= (1.0 + r1 * 0.03 * sandMask);
        specStrength = mix(0.08, 0.30, sandMask);
        specPower = 36.0;
    }

    if (vMat > 0.15 && vMat < 1.5) {
        // Sedimentary rock bands on mesas, cliffs, and outcrops
        float rockMask = clamp(vMat, 0.0, 1.0);
        float strata = sin(vWorldPos.y * 2.8 + sin(vWorldPos.x * 0.18 + vWorldPos.z * 0.18) * 1.5);
        baseCol *= mix(1.0, 0.90 + strata * 0.12, rockMask);
    }

    float ndl = max(dot(N, L), 0.0);
    // Warm-cool contrast on leeward vs sunward dune slopes (gives strong depth without shadow maps!)
    float skyFill = max(N.y * 0.5 + 0.5, 0.0);
    float sandBounce = max(-N.y * 0.5 + 0.5, 0.0);

    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), specPower) * specStrength * ndl;
    float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0) * (vMat > 1.5 ? 0.30 : 0.08);

    vec3 ambient = vec3(0.24, 0.23, 0.34) * skyFill + vec3(0.44, 0.24, 0.12) * sandBounce;
    vec3 direct = vec3(1.22, 0.98, 0.72) * ndl;
    vec3 lit = baseCol * (ambient * 0.58 + direct * 0.95) + vec3(1.0, 0.86, 0.60) * (spec + rim);

    // ACES-lite filmic tone mapping (zero extra render passes!)
    lit = (lit * (2.2 * lit + 0.04)) / (lit * (2.15 * lit + 0.56) + 0.12);

    // Smooth atmospheric perspective out to 285m
    float fog = clamp((dist - 70.0) / 215.0, 0.0, 1.0);
    fog = fog * fog;
    vec3 finalCol = mix(lit, fogColor, fog);

    fragColor = vec4(finalCol, 1.0);
}
"""
    }
}
EOF

# 4. HudOverlayView.kt (Compass Tape, Region Banner, Suspensor Bar, 260m Radar, Worm-Sign Wave)
cat << 'EOF' > "$PKG_DIR/HudOverlayView.kt"
package com.dune.arrakis

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

class HudOverlayView(
    context: Context,
    private val renderer: DuneRenderer
) : View(context) {

    private var joyPointerId = -1
    private var joyOriginX = 0f
    private var joyOriginY = 0f
    private var joyKnobX = 0f
    private var joyKnobY = 0f

    private var lookPointerId = -1
    private var lookLastX = 0f
    private var lookLastY = 0f

    private var glidePointerId = -1
    private var sprintToggle = false

    private data class TouchBtn(var cx: Float = 0f, var cy: Float = 0f, var r: Float = 60f)
    private val btnGlide = TouchBtn()
    private val btnSprint = TouchBtn()
    private val btnHarvest = TouchBtn()
    private val btnTent = TouchBtn()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        setShadowLayer(5f, 1.5f, 1.5f, Color.argb(215, 0, 0, 0))
    }
    private val wavePath = Path()
    private val rectF = RectF()
    private var uiTime = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val unit = min(w, h).toFloat()
        val rMain = unit * 0.105f
        val rSub = unit * 0.082f
        val pad = unit * 0.055f

        btnGlide.apply { r = rMain; cx = w - pad - rMain; cy = h - pad - rMain }
        btnHarvest.apply { r = rSub; cx = btnGlide.cx - rMain * 2.15f; cy = h - pad - rSub * 1.05f }
        btnSprint.apply { r = rSub; cx = btnGlide.cx - rMain * 1.45f; cy = btnGlide.cy - rMain * 1.85f }
        btnTent.apply { r = rSub; cx = w - pad - rSub; cy = btnGlide.cy - rMain * 2.25f }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val state = renderer.hudState

        if (!state.started || state.dead) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                sprintToggle = false
                renderer.setInput(0f, 0f, false, false)
                renderer.startOrRespawn()
                invalidate()
            }
            return true
        }

        val action = event.actionMasked
        val idx = event.actionIndex
        val pid = event.getPointerId(idx)

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = event.getX(idx)
                val y = event.getY(idx)
                when {
                    hit(btnGlide, x, y) -> {
                        glidePointerId = pid
                        renderer.triggerJumpOrGlide(true)
                    }
                    hit(btnSprint, x, y) -> {
                        sprintToggle = !sprintToggle
                        syncMove()
                    }
                    hit(btnHarvest, x, y) -> renderer.requestHarvest()
                    hit(btnTent, x, y) -> renderer.requestBuildShelter()
                    x < width * 0.44f && joyPointerId == -1 -> {
                        joyPointerId = pid
                        joyOriginX = x; joyOriginY = y
                        joyKnobX = x; joyKnobY = y
                        syncMove()
                    }
                    lookPointerId == -1 -> {
                        lookPointerId = pid
                        lookLastX = x; lookLastY = y
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val id = event.getPointerId(i)
                    val x = event.getX(i)
                    val y = event.getY(i)
                    if (id == joyPointerId) {
                        val maxR = min(width, height) * 0.14f
                        val dx = x - joyOriginX
                        val dy = y - joyOriginY
                        val d = hypot(dx, dy).coerceAtLeast(0.001f)
                        val clamped = min(d, maxR)
                        joyKnobX = joyOriginX + (dx / d) * clamped
                        joyKnobY = joyOriginY + (dy / d) * clamped
                        syncMove()
                    } else if (id == lookPointerId) {
                        val dx = x - lookLastX
                        val dy = y - lookLastY
                        lookLastX = x; lookLastY = y
                        renderer.addLookDelta(dx * 0.0052f, dy * 0.0036f)
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if (pid == joyPointerId || action == MotionEvent.ACTION_CANCEL) {
                    joyPointerId = -1
                    syncMove()
                }
                if (pid == lookPointerId || action == MotionEvent.ACTION_CANCEL) {
                    lookPointerId = -1
                }
                if (pid == glidePointerId || action == MotionEvent.ACTION_CANCEL) {
                    glidePointerId = -1
                    renderer.triggerJumpOrGlide(false)
                }
            }
        }
        return true
    }

    private fun hit(b: TouchBtn, x: Float, y: Float): Boolean {
        val dx = x - b.cx
        val dy = y - b.cy
        return dx * dx + dy * dy <= (b.r * 1.18f) * (b.r * 1.18f)
    }

    private fun syncMove() {
        if (joyPointerId == -1) {
            renderer.setInput(0f, 0f, sprintToggle, glidePointerId != -1)
            return
        }
        val maxR = (min(width, height) * 0.14f).coerceAtLeast(1f)
        val nx = ((joyKnobX - joyOriginX) / maxR).coerceIn(-1f, 1f)
        val ny = ((joyKnobY - joyOriginY) / maxR).coerceIn(-1f, 1f)
        renderer.setInput(nx, ny, sprintToggle, glidePointerId != -1)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        uiTime += 0.05f
        val state = renderer.hudState
        val w = width.toFloat()
        val h = height.toFloat()
        val u = min(w, h)

        if (!state.started) {
            drawTitleOverlay(canvas, w, h, u)
            postInvalidateOnAnimation()
            return
        }

        drawVitalsPanel(canvas, u, state)
        drawCompassAndWormSign(canvas, w, u, state)
        drawRadar(canvas, w, u, state)
        drawJoystick(canvas, u)
        drawActionButtons(canvas, u, state)

        if (state.toastText.isNotEmpty()) {
            textPaint.color = Color.rgb(255, 232, 175)
            textPaint.textSize = u * 0.034f
            textPaint.textAlign = Paint.Align.CENTER
            canvas.drawText(state.toastText, w * 0.5f, h * 0.78f, textPaint)
        } else if (state.nearbyPrompt.isNotEmpty()) {
            textPaint.color = Color.rgb(125, 240, 255)
            textPaint.textSize = u * 0.034f
            textPaint.textAlign = Paint.Align.CENTER
            canvas.drawText(state.nearbyPrompt, w * 0.5f, h * 0.78f, textPaint)
        }

        if (state.dead) {
            fillPaint.color = Color.argb(175, 30, 10, 4)
            canvas.drawRect(0f, 0f, w, h, fillPaint)
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.color = Color.rgb(255, 195, 120)
            textPaint.textSize = u * 0.072f
            canvas.drawText(state.deathReason, w * 0.5f, h * 0.38f, textPaint)

            textPaint.color = Color.rgb(245, 228, 195)
            textPaint.textSize = u * 0.038f
            canvas.drawText("SPICE HARVESTED: ${state.spice}    BEST: ${state.bestSpice}", w * 0.5f, h * 0.52f, textPaint)

            textPaint.color = Color.rgb(125, 230, 255)
            textPaint.textSize = u * 0.042f
            canvas.drawText("[ TAP ANYWHERE TO RESPAWN ON HAGGA BASIN ]", w * 0.5f, h * 0.66f, textPaint)
        }

        postInvalidateOnAnimation()
    }

    private fun drawTitleOverlay(canvas: Canvas, w: Float, h: Float, u: Float) {
        fillPaint.color = Color.argb(120, 26, 13, 6)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = Color.rgb(255, 215, 145)
        textPaint.textSize = u * 0.095f
        canvas.drawText("ARRAKIS : AWAKENING", w * 0.5f, h * 0.30f, textPaint)

        textPaint.color = Color.rgb(238, 218, 188)
        textPaint.textSize = u * 0.033f
        canvas.drawText("1.7 KM OPEN DESERT  •  MESAS, ARCHES & WINDTRAP RUINS", w * 0.5f, h * 0.44f, textPaint)
        canvas.drawText("LEFT THUMB: MOVE  |  RIGHT DRAG: CAMERA  |  HOLD GLIDE: SUSPENSOR BELT", w * 0.5f, h * 0.53f, textPaint)
        canvas.drawText("CROSS OPEN SAND FOR SPICE BLOWS  •  SCAVENGE WRECKS TO BUILD STILLTENTS", w * 0.5f, h * 0.61f, textPaint)

        textPaint.color = Color.rgb(120, 235, 255)
        textPaint.textSize = u * 0.048f
        canvas.drawText("[ TAP TO ENTER ARRAKIS ]", w * 0.5f, h * 0.78f, textPaint)
    }

    private fun drawVitalsPanel(canvas: Canvas, u: Float, state: DuneRenderer.HudState) {
        val x0 = u * 0.038f
        var y = u * 0.056f
        val barW = u * 0.34f
        val barH = u * 0.021f

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = u * 0.024f

        // Water
        textPaint.color = Color.rgb(135, 228, 255)
        canvas.drawText("WATER ${state.water.toInt()}%", x0, y, textPaint)
        y += u * 0.008f
        drawBar(canvas, x0, y, barW, barH, state.water / 100f, if (state.water < 25f) Color.rgb(255, 85, 70) else Color.rgb(55, 195, 245))
        y += barH + u * 0.032f

        // Heat / Shade
        textPaint.color = if (state.inShade) Color.rgb(145, 245, 175) else Color.rgb(255, 195, 105)
        canvas.drawText(if (state.inShade) "SHADED" else "SUN HEAT ${state.heat.toInt()}%", x0, y, textPaint)
        y += u * 0.008f
        drawBar(canvas, x0, y, barW, barH, state.heat / 100f, Color.rgb(255, 145, 45))
        y += barH + u * 0.032f

        // Suspensor Belt Energy
        textPaint.color = Color.rgb(155, 225, 255)
        canvas.drawText("SUSPENSOR ${state.suspensor.toInt()}%", x0, y, textPaint)
        y += u * 0.008f
        drawBar(canvas, x0, y, barW, barH * 0.85f, state.suspensor / 100f, Color.rgb(110, 215, 255))
        y += barH + u * 0.038f

        // Resources
        textPaint.textSize = u * 0.028f
        textPaint.color = Color.rgb(228, 145, 255)
        canvas.drawText("SPICE ${state.spice}", x0, y, textPaint)
        textPaint.color = Color.rgb(255, 215, 130)
        canvas.drawText("SALVAGE ${state.salvage}/3", x0 + u * 0.21f, y, textPaint)
    }

    private fun drawBar(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, frac: Float, color: Int) {
        fillPaint.color = Color.argb(125, 16, 14, 14)
        rectF.set(x, y, x + w, y + h)
        canvas.drawRoundRect(rectF, 5f, 5f, fillPaint)
        fillPaint.color = color
        rectF.set(x, y, x + w * frac.coerceIn(0f, 1f), y + h)
        canvas.drawRoundRect(rectF, 5f, 5f, fillPaint)
    }

    private fun drawCompassAndWormSign(canvas: Canvas, w: Float, u: Float, state: DuneRenderer.HudState) {
        val cx = w * 0.5f

        // 1. Sleek Top Compass Tape
        val compY = u * 0.044f
        val compHalfW = u * 0.34f
        strokePaint.strokeWidth = 2f
        strokePaint.color = Color.argb(120, 240, 200, 140)
        canvas.drawLine(cx - compHalfW, compY + u * 0.012f, cx + compHalfW, compY + u * 0.012f, strokePaint)

        val dirs = arrayOf("N" to 0f, "NE" to 0.785f, "E" to 1.571f, "SE" to 2.356f, "S" to 3.142f, "SW" to -2.356f, "W" to -1.571f, "NW" to -0.785f)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = u * 0.024f
        for ((label, ang) in dirs) {
            val diff = wrapPi(ang - state.camYaw)
            if (abs(diff) < 1.15f) {
                val px = cx + (diff / 1.15f) * compHalfW
                textPaint.color = if (label == "N") Color.rgb(255, 200, 110) else Color.argb(200, 235, 215, 185)
                canvas.drawText(label, px, compY, textPaint)
            }
        }

        // Compass pip for nearest active Spice Blow
        var bestSpiceDist = Float.MAX_VALUE
        var bestSpiceAng = 0f
        for (n in renderer.nodesSnapshot) {
            if (!n.active || n.type != WorldGen.NodeType.SPICE) continue
            val dx = n.x - state.playerX
            val dz = n.z - state.playerZ
            val d = hypot(dx, dz)
            if (d < bestSpiceDist) {
                bestSpiceDist = d
                bestSpiceAng = atan2(dx, -dz)
            }
        }
        if (bestSpiceDist < 500f) {
            val diff = wrapPi(bestSpiceAng - state.camYaw)
            if (abs(diff) < 1.15f) {
                val px = cx + (diff / 1.15f) * compHalfW
                fillPaint.color = Color.rgb(228, 110, 255)
                canvas.drawCircle(px, compY + u * 0.012f, 5.5f, fillPaint)
            }
        }

        // 2. Seismic Worm-Sign Box
        val topY = u * 0.070f
        val boxW = u * 0.52f
        val boxH = u * 0.062f

        fillPaint.color = Color.argb(115, 24, 12, 6)
        rectF.set(cx - boxW * 0.5f, topY, cx + boxW * 0.5f, topY + boxH)
        canvas.drawRoundRect(rectF, 10f, 10f, fillPaint)

        val isDanger = state.wormThreat > 0.55f || state.wormActive
        strokePaint.strokeWidth = 2.2f
        strokePaint.color = when {
            state.wormActive -> Color.rgb(255, 50, 40)
            !state.onRock -> Color.rgb(255, 175, 75)
            else -> Color.argb(150, 175, 160, 125)
        }
        canvas.drawRoundRect(rectF, 10f, 10f, strokePaint)

        val midY = topY + boxH * 0.52f
        val amp = if (state.onRock && !state.wormActive) 1.8f else (3.5f + state.wormThreat * boxH * 0.42f)
        wavePath.reset()
        val steps = 34
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val px = (cx - boxW * 0.44f) + t * (boxW * 0.88f)
            val env = sin(t * PI).toFloat()
            val freq = 18f + state.wormThreat * 26f
            val py = midY + sin(t * freq + uiTime * (3f + state.wormThreat * 9f)) * amp * env
            if (i == 0) wavePath.moveTo(px, py) else wavePath.lineTo(px, py)
        }
        strokePaint.strokeWidth = if (isDanger) 3.8f else 2.4f
        strokePaint.color = when {
            state.wormActive -> Color.rgb(255, 45, 35)
            state.wormThreat > 0.5f -> Color.rgb(255, 110, 45)
            !state.onRock -> Color.rgb(255, 200, 95)
            else -> Color.rgb(145, 225, 165)
        }
        canvas.drawPath(wavePath, strokePaint)

        // Region + zone status line
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = u * 0.023f
        val status = when {
            state.wormActive -> "!! SHAI-HULUD HUNTING - REACH ROCK !!"
            state.wormThreat > 0.55f -> "${state.regionName} • WORM SIGN RISING"
            state.onRock -> "${state.regionName} • SAFE ROCK"
            else -> "${state.regionName} • OPEN SAND"
        }
        textPaint.color = strokePaint.color
        canvas.drawText(status, cx, topY + boxH + u * 0.028f, textPaint)
    }

    private fun wrapPi(a: Float): Float {
        var r = a
        while (r > PI) r -= (2.0 * PI).toFloat()
        while (r < -PI) r += (2.0 * PI).toFloat()
        return r
    }

    private fun drawRadar(canvas: Canvas, w: Float, u: Float, state: DuneRenderer.HudState) {
        val r = u * 0.138f
        val cx = w - u * 0.038f - r
        val cy = u * 0.038f + r
        val range = 260f

        fillPaint.color = Color.argb(145, 24, 14, 8)
        canvas.drawCircle(cx, cy, r, fillPaint)
        strokePaint.strokeWidth = 2.2f
        strokePaint.color = Color.argb(170, 235, 185, 115)
        canvas.drawCircle(cx, cy, r, strokePaint)

        val cosY = cos(-state.camYaw)
        val sinY = sin(-state.camYaw)

        fun toRadar(wx: Float, wz: Float): Pair<Float, Float>? {
            val dx = wx - state.playerX
            val dz = wz - state.playerZ
            val rx = dx * cosY - dz * sinY
            val rz = dx * sinY + dz * cosY
            val dist = hypot(rx, rz)
            if (dist > range) return null
            return (cx + (rx / range) * r) to (cy + (rz / range) * r)
        }

        // Rock safe islands
        fillPaint.color = Color.argb(135, 172, 145, 112)
        for (isl in WorldGen.islands) {
            val pt = toRadar(isl.x, isl.z) ?: continue
            val rr = (isl.radius / range) * r
            canvas.drawCircle(pt.first, pt.second, rr.coerceAtLeast(3.2f), fillPaint)
        }

        // Nodes
        for (n in renderer.nodesSnapshot) {
            if (!n.active) continue
            val pt = toRadar(n.x, n.z) ?: continue
            fillPaint.color = when (n.type) {
                WorldGen.NodeType.SPICE -> Color.rgb(230, 105, 255)
                WorldGen.NodeType.DEW -> Color.rgb(65, 215, 255)
                WorldGen.NodeType.SALVAGE -> Color.rgb(255, 205, 85)
                WorldGen.NodeType.SHELTER -> Color.rgb(95, 255, 145)
            }
            val dotR = if (n.type == WorldGen.NodeType.SPICE) 4.6f else 3.2f
            canvas.drawCircle(pt.first, pt.second, dotR, fillPaint)
        }

        // Worm dot
        if (state.wormActive) {
            val pt = toRadar(state.wormX, state.wormZ)
            if (pt != null) {
                fillPaint.color = Color.rgb(255, 45, 35)
                canvas.drawCircle(pt.first, pt.second, 6.5f, fillPaint)
            }
        }

        // Player dot
        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 4f, fillPaint)

        // Coordinates beneath radar
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = u * 0.020f
        textPaint.color = Color.argb(190, 235, 205, 165)
        canvas.drawText("${state.playerX.toInt()}E  ${(-state.playerZ).toInt()}N", cx, cy + r + u * 0.026f, textPaint)
    }

    private fun drawJoystick(canvas: Canvas, u: Float) {
        val baseR = u * 0.14f
        val knobR = u * 0.055f
        val cx = if (joyPointerId != -1) joyOriginX else u * 0.20f
        val cy = if (joyPointerId != -1) joyOriginY else height - u * 0.21f
        val kx = if (joyPointerId != -1) joyKnobX else cx
        val ky = if (joyPointerId != -1) joyKnobY else cy

        fillPaint.color = Color.argb(if (joyPointerId != -1) 70 else 35, 255, 225, 175)
        canvas.drawCircle(cx, cy, baseR, fillPaint)
        strokePaint.strokeWidth = 2.4f
        strokePaint.color = Color.argb(135, 255, 220, 165)
        canvas.drawCircle(cx, cy, baseR, strokePaint)

        fillPaint.color = Color.argb(if (joyPointerId != -1) 185 else 95, 255, 220, 155)
        canvas.drawCircle(kx, ky, knobR, fillPaint)
    }

    private fun drawActionButtons(canvas: Canvas, u: Float, state: DuneRenderer.HudState) {
        drawButton(canvas, btnGlide, "GLIDE", u, active = glidePointerId != -1, accent = Color.rgb(75, 210, 255))
        drawButton(canvas, btnSprint, "SPRINT", u, active = sprintToggle, accent = Color.rgb(255, 175, 65))
        drawButton(canvas, btnHarvest, "USE", u, active = state.nearbyPrompt.isNotEmpty(), accent = Color.rgb(215, 125, 255))
        drawButton(canvas, btnTent, "TENT", u, active = state.salvage >= 3, accent = Color.rgb(100, 245, 150))
    }

    private fun drawButton(
        canvas: Canvas, btn: TouchBtn, label: String, u: Float, active: Boolean, accent: Int
    ) {
        fillPaint.color = if (active) {
            Color.argb(155, Color.red(accent), Color.green(accent), Color.blue(accent))
        } else {
            Color.argb(105, 32, 18, 10)
        }
        canvas.drawCircle(btn.cx, btn.cy, btn.r, fillPaint)

        strokePaint.strokeWidth = if (active) 3.8f else 2.4f
        strokePaint.color = if (active) accent else Color.argb(165, 240, 200, 145)
        canvas.drawCircle(btn.cx, btn.cy, btn.r, strokePaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = u * 0.027f
        textPaint.color = Color.WHITE
        canvas.drawText(label, btn.cx, btn.cy + u * 0.01f, textPaint)
    }
}
EOF

echo "v3 upgrade complete!"

