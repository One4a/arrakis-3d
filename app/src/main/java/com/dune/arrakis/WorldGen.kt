package com.dune.arrakis

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object WorldGen {

    data class RockIsland(val x: Float, val z: Float, val radius: Float, val height: Float, val seed: Float)
    data class Crag(val x: Float, val z: Float, val radius: Float, val height: Float, val rotY: Float)

    enum class NodeType { SPICE, DEW, SALVAGE, SHELTER }
    data class WorldNode(
        val type: NodeType,
        val x: Float,
        val z: Float,
        var active: Boolean = true,
        var respawnTimer: Float = 0f
    )

    // Deterministic rock safe-zone islands across the Hagga-style desert basin
    val islands = listOf(
        RockIsland(0f, 0f, 16f, 2.6f, 1.1f),          // Spawn plateau
        RockIsland(-54f, -46f, 20f, 4.8f, 2.3f),
        RockIsland(58f, -52f, 18f, 4.2f, 3.7f),
        RockIsland(8f, -108f, 24f, 6.0f, 4.9f),
        RockIsland(-92f, 22f, 22f, 5.2f, 6.1f),
        RockIsland(95f, 30f, 19f, 4.5f, 7.4f),
        RockIsland(-42f, 84f, 21f, 5.0f, 8.2f),
        RockIsland(50f, 92f, 17f, 3.9f, 9.5f),
        RockIsland(-118f, -110f, 26f, 6.5f, 10.7f),
        RockIsland(115f, -118f, 23f, 5.8f, 11.9f),
        RockIsland(0f, 152f, 24f, 5.6f, 13.1f),
        RockIsland(-150f, -20f, 25f, 6.2f, 14.3f),
        RockIsland(155f, -18f, 22f, 5.4f, 15.6f)
    )

    val crags: List<Crag> = buildList {
        for (isl in islands) {
            val count = 4
            for (i in 0 until count) {
                val ang = isl.seed * 2.1f + i * (2f * PI.toFloat() / count)
                val dist = isl.radius * (0.38f + (i % 2) * 0.25f)
                val cx = isl.x + cos(ang) * dist
                val cz = isl.z + sin(ang) * dist
                // Keep spawn point (0,0) clear
                if (cx * cx + cz * cz < 36f) continue
                val h = 5.5f + ((isl.seed * 7f + i * 3.1f) % 9.5f)
                val r = 2.0f + ((isl.seed * 3f + i * 1.7f) % 2.8f)
                add(Crag(cx, cz, r, h, ang * 57.3f))
            }
        }
    }

    fun createInitialNodes(): MutableList<WorldNode> {
        val list = ArrayList<WorldNode>()
        // Dew plants tucked along rock edges
        for (isl in islands) {
            for (i in 0 until 2) {
                val a = isl.seed * 3.7f + i * 2.9f
                val d = isl.radius * 0.72f
                list.add(WorldNode(NodeType.DEW, isl.x + cos(a) * d, isl.z + sin(a) * d))
            }
            // Salvage near outer rim
            val sa = isl.seed * 1.9f + 1.1f
            val sd = isl.radius * 0.92f
            list.add(WorldNode(NodeType.SALVAGE, isl.x + cos(sa) * sd, isl.z + sin(sa) * sd))
        }

        // High-risk Spice Blows out in deep open sand
        val spiceCoords = listOf(
            -6f to -54f, 34f to -28f, -38f to -14f, 24f to -82f,
            -64f to -86f, 68f to -90f, -26f to 42f, 44f to 44f,
            -84f to -34f, 88f to -24f, 12f to 68f, -86f to 74f,
            96f to 78f, -18f to -145f, 62f to -148f
        )
        for ((sx, sz) in spiceCoords) {
            list.add(WorldNode(NodeType.SPICE, sx, sz))
        }
        return list
    }

    fun rockFactor(x: Float, z: Float): Float {
        var best = 0f
        for (isl in islands) {
            val dx = x - isl.x
            val dz = z - isl.z
            val dSq = dx * dx + dz * dz
            val maxR = isl.radius * 1.45f
            if (dSq > maxR * maxR) continue

            val dist = sqrt(dSq)
            val ang = atan2(dz, dx)
            // Organic jagged coastline rather than a circle
            val edgeNoise =
                sin(ang * 3f + isl.seed) * 0.16f +
                cos(ang * 5f - isl.seed * 1.7f) * 0.09f
            val effRadius = isl.radius * (1f + edgeNoise)
            val f = smoothstep(effRadius * 1.18f, effRadius * 0.76f, dist)
            if (f > best) best = f
        }
        return best
    }

    fun duneHeight(x: Float, z: Float): Float {
        // Large wind-swept sweeping erg dunes
        val ridge1 = sin(x * 0.042f + z * 0.028f) * 3.4f
        val ridge2 = cos(x * 0.024f - z * 0.052f) * 2.5f
        val crest = sin(x * 0.085f + z * 0.065f + sin(z * 0.03f) * 1.5f) * 1.15f
        return ridge1 + ridge2 + crest
    }

    fun getHeight(x: Float, z: Float): Float {
        val dune = duneHeight(x, z)
        var rockElev = dune
        var maxBlend = 0f
        for (isl in islands) {
            val dx = x - isl.x
            val dz = z - isl.z
            val dSq = dx * dx + dz * dz
            val maxR = isl.radius * 1.45f
            if (dSq > maxR * maxR) continue

            val dist = sqrt(dSq)
            val ang = atan2(dz, dx)
            val edgeNoise =
                sin(ang * 3f + isl.seed) * 0.16f +
                cos(ang * 5f - isl.seed * 1.7f) * 0.09f
            val effRadius = isl.radius * (1f + edgeNoise)
            val f = smoothstep(effRadius * 1.2f, effRadius * 0.72f, dist)
            if (f > maxBlend) {
                maxBlend = f
                val rockyBumps = sin(x * 0.25f) * cos(z * 0.23f) * 0.65f
                val mesa = isl.height + rockyBumps
                rockElev = dune * (1f - f) + mesa * f
            }
        }
        return rockElev
    }

    fun getNormal(x: Float, z: Float, out: FloatArray) {
        val eps = 0.75f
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
