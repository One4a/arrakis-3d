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
