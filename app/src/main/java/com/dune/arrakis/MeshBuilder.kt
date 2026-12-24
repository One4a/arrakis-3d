package com.dune.arrakis

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

object MeshBuilder {

    private class Buf(cap: Int = 4096) {
        private var a = FloatArray(cap)
        var size = 0

        fun ensure(extra: Int) {
            if (size + extra > a.size) {
                a = a.copyOf(max(a.size * 2, size + extra))
            }
        }

        fun v(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, r: Float, g: Float, b: Float, m: Float) {
            ensure(10)
            a[size++] = x; a[size++] = y; a[size++] = z
            a[size++] = nx; a[size++] = ny; a[size++] = nz
            a[size++] = r; a[size++] = g; a[size++] = b; a[size++] = m
        }

        fun tri(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            r: Float, g: Float, b: Float, m: Float
        ) {
            val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
            val vx = x2 - x0; val vy = y2 - y0; val vz = z2 - z0
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
            nx /= len; ny /= len; nz /= len
            v(x0, y0, z0, nx, ny, nz, r, g, b, m)
            v(x1, y1, z1, nx, ny, nz, r, g, b, m)
            v(x2, y2, z2, nx, ny, nz, r, g, b, m)
        }

        fun quad(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float,
            r: Float, g: Float, b: Float, m: Float
        ) {
            tri(x0, y0, z0, x1, y1, z1, x2, y2, z2, r, g, b, m)
            tri(x0, y0, z0, x2, y2, z2, x3, y3, z3, r, g, b, m)
        }

        fun box(
            cx: Float, cy: Float, cz: Float,
            sx: Float, sy: Float, sz: Float,
            r: Float, g: Float, b: Float, m: Float
        ) {
            val x0 = cx - sx * 0.5f; val x1 = cx + sx * 0.5f
            val y0 = cy - sy * 0.5f; val y1 = cy + sy * 0.5f
            val z0 = cz - sz * 0.5f; val z1 = cz + sz * 0.5f
            quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, m)
            quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b, m)
            quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r * 0.92f, g * 0.92f, b * 0.92f, m)
            quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r * 0.92f, g * 0.92f, b * 0.92f, m)
            quad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, r * 1.06f, g * 1.06f, b * 1.06f, m)
            quad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r * 0.78f, g * 0.78f, b * 0.78f, m)
        }

        fun lathe(
            profile: Array<FloatArray>,
            segs: Int,
            r: Float, g: Float, b: Float, m: Float,
            cx: Float = 0f, cy: Float = 0f, cz: Float = 0f,
            scaleZ: Float = 1f,
            wobbleAmp: Float = 0f,
            wobbleFreq: Float = 3f,
            seed: Float = 0f
        ) {
            val twoPi = (2.0 * PI).toFloat()
            for (p in 0 until profile.size - 1) {
                val y0 = profile[p][0]; val rad0 = profile[p][1]
                val y1 = profile[p + 1][0]; val rad1 = profile[p + 1][1]
                for (s in 0 until segs) {
                    val a0 = (s.toFloat() / segs) * twoPi
                    val a1 = ((s + 1).toFloat() / segs) * twoPi
                    val w0 = 1f + wobbleAmp * sin(a0 * wobbleFreq + seed + y0 * 1.4f)
                    val w1 = 1f + wobbleAmp * sin(a1 * wobbleFreq + seed + y0 * 1.4f)
                    val w2 = 1f + wobbleAmp * sin(a1 * wobbleFreq + seed + y1 * 1.4f)
                    val w3 = 1f + wobbleAmp * sin(a0 * wobbleFreq + seed + y1 * 1.4f)

                    val x00 = cx + cos(a0) * rad0 * w0; val z00 = cz + sin(a0) * rad0 * scaleZ * w0
                    val x10 = cx + cos(a1) * rad0 * w1; val z10 = cz + sin(a1) * rad0 * scaleZ * w1
                    val x11 = cx + cos(a1) * rad1 * w2; val z11 = cz + sin(a1) * rad1 * scaleZ * w2
                    val x01 = cx + cos(a0) * rad1 * w3; val z01 = cz + sin(a0) * rad1 * scaleZ * w3

                    val shade = 0.90f + 0.14f * ((p + 1).toFloat() / profile.size)
                    if (rad0 > 0.0005f) {
                        tri(x00, cy + y0, z00, x10, cy + y0, z10, x11, cy + y1, z11, r * shade, g * shade, b * shade, m)
                    }
                    if (rad1 > 0.0005f) {
                        tri(x00, cy + y0, z00, x11, cy + y1, z11, x01, cy + y1, z01, r * shade, g * shade, b * shade, m)
                    }
                }
            }
        }

        fun toArray(): FloatArray = a.copyOf(size)
    }

    // =========================================================================
    // UPGRADED FREMEN STILLSUIT SURVIVOR
    // =========================================================================

    fun buildTorso(): FloatArray {
        val b = Buf()
        // Tapered dark charcoal stillsuit body
        b.lathe(
            profile = arrayOf(
                floatArrayOf(0.00f, 0.02f),
                floatArrayOf(0.04f, 0.22f),
                floatArrayOf(0.20f, 0.20f),
                floatArrayOf(0.44f, 0.28f),
                floatArrayOf(0.60f, 0.27f),
                floatArrayOf(0.67f, 0.13f),
                floatArrayOf(0.70f, 0.01f)
            ),
            segs = 12, r = 0.17f, g = 0.18f, b = 0.21f, m = 1.6f, scaleZ = 0.68f
        )
        // Armored chest cuirass plates (weathered desert metal)
        b.box(0f, 0.44f, -0.145f, 0.36f, 0.26f, 0.09f, 0.26f, 0.27f, 0.30f, 1.6f)
        // Ribbed catchpocket pipes on chest
        for (i in -1..1) {
            b.box(0f, 0.37f + i * 0.055f, -0.195f, 0.26f, 0.026f, 0.03f, 0.56f, 0.44f, 0.28f, 1.6f)
        }
        // Diagonal bandolier strap across chest
        for (k in 0..3) {
            val t = k / 3f
            b.box(-0.14f + t * 0.28f, 0.22f + t * 0.34f, -0.175f, 0.08f, 0.07f, 0.05f, 0.44f, 0.31f, 0.18f, 2f)
        }
        // Utility belt & brass pouches + water tubes
        b.box(0f, 0.12f, 0f, 0.46f, 0.09f, 0.33f, 0.36f, 0.25f, 0.14f, 1.6f)
        b.box(-0.18f, 0.12f, -0.14f, 0.09f, 0.10f, 0.08f, 0.50f, 0.37f, 0.22f, 1.6f)
        b.box(0.18f, 0.12f, -0.14f, 0.09f, 0.10f, 0.08f, 0.50f, 0.37f, 0.22f, 1.6f)
        // Subtle cyan Holtzman belt emitter core
        b.box(0f, 0.12f, -0.175f, 0.08f, 0.055f, 0.04f, 0.35f, 0.85f, 1.0f, 3f)
        // Desert wrap scarf at collar
        b.lathe(
            profile = arrayOf(
                floatArrayOf(0.55f, 0.23f),
                floatArrayOf(0.62f, 0.25f),
                floatArrayOf(0.68f, 0.19f)
            ),
            segs = 10, r = 0.62f, g = 0.49f, b = 0.32f, m = 2f, scaleZ = 0.88f
        )
        return b.toArray()
    }

    fun buildHeadHood(): FloatArray {
        val b = Buf()
        // Draped Fremen desert hood
        b.lathe(
            profile = arrayOf(
                floatArrayOf(-0.04f, 0.21f),
                floatArrayOf(0.08f, 0.23f),
                floatArrayOf(0.22f, 0.22f),
                floatArrayOf(0.32f, 0.16f),
                floatArrayOf(0.37f, 0.02f)
            ),
            segs = 12, r = 0.58f, g = 0.45f, b = 0.29f, m = 2f, scaleZ = 1.08f
        )
        // Deep shadow face opening
        b.box(0f, 0.14f, -0.14f, 0.21f, 0.20f, 0.13f, 0.10f, 0.11f, 0.13f, 2f)
        // Sculpted Fremen respirator mask & catchplug
        b.box(0f, 0.08f, -0.205f, 0.16f, 0.10f, 0.08f, 0.24f, 0.26f, 0.29f, 1.6f)
        b.box(0f, 0.05f, -0.245f, 0.07f, 0.06f, 0.05f, 0.48f, 0.39f, 0.25f, 1.6f)
        // Glowing Blue-within-Blue Eyes of Ibad!
        b.box(-0.048f, 0.185f, -0.21f, 0.045f, 0.022f, 0.02f, 0.35f, 0.82f, 1.0f, 3f)
        b.box(0.048f, 0.185f, -0.21f, 0.045f, 0.022f, 0.02f, 0.35f, 0.82f, 1.0f, 3f)
        // Hood peak brow overhang
        b.box(0f, 0.25f, -0.17f, 0.25f, 0.055f, 0.16f, 0.54f, 0.41f, 0.26f, 2f)
        return b.toArray()
    }

    fun buildShoulderPad(): FloatArray {
        val b = Buf()
        b.lathe(
            profile = arrayOf(
                floatArrayOf(-0.06f, 0.135f),
                floatArrayOf(0.02f, 0.145f),
                floatArrayOf(0.09f, 0.10f),
                floatArrayOf(0.12f, 0.02f)
            ),
            segs = 10, r = 0.48f, g = 0.38f, b = 0.26f, m = 1.6f, scaleZ = 1.15f
        )
        b.box(0f, 0.02f, 0f, 0.22f, 0.04f, 0.20f, 0.24f, 0.25f, 0.28f, 1.6f)
        return b.toArray()
    }

    fun buildLimb(len: Float, rTop: Float, rBot: Float, r: Float, g: Float, bCol: Float, mat: Float = 1.6f): FloatArray {
        val b = Buf()
        b.lathe(
            profile = arrayOf(
                floatArrayOf(0f, rTop * 0.7f),
                floatArrayOf(-len * 0.12f, rTop),
                floatArrayOf(-len * 0.55f, (rTop + rBot) * 0.5f),
                floatArrayOf(-len * 0.90f, rBot),
                floatArrayOf(-len, rBot * 0.6f)
            ),
            segs = 8, r = r, g = g, b = bCol, m = mat
        )
        return b.toArray()
    }

    fun buildBootShin(len: Float): FloatArray {
        val b = Buf()
        b.lathe(
            profile = arrayOf(
                floatArrayOf(0f, 0.095f),
                floatArrayOf(-len * 0.45f, 0.088f),
                floatArrayOf(-len * 0.86f, 0.096f),
                floatArrayOf(-len, 0.085f)
            ),
            segs = 8, r = 0.26f, g = 0.21f, b = 0.16f, m = 1.6f
        )
        // Armored knee guard
        b.box(0f, -0.05f, -0.085f, 0.12f, 0.11f, 0.06f, 0.42f, 0.34f, 0.24f, 1.6f)
        // Desert boot foot + treaded sole
        b.box(0f, -len + 0.05f, -0.08f, 0.145f, 0.10f, 0.29f, 0.24f, 0.18f, 0.13f, 1.6f)
        b.box(0f, -len + 0.015f, -0.08f, 0.155f, 0.035f, 0.30f, 0.14f, 0.12f, 0.10f, 2f)
        return b.toArray()
    }

    fun buildBackpack(): FloatArray {
        val b = Buf()
        b.box(0f, 0f, 0f, 0.33f, 0.44f, 0.21f, 0.30f, 0.24f, 0.18f, 1.6f)
        // Twin cylindrical literjon water canisters
        for (s in floatArrayOf(-0.11f, 0.11f)) {
            b.lathe(
                profile = arrayOf(
                    floatArrayOf(-0.20f, 0.01f),
                    floatArrayOf(-0.18f, 0.062f),
                    floatArrayOf(0.18f, 0.062f),
                    floatArrayOf(0.21f, 0.01f)
                ),
                segs = 8, r = 0.44f, g = 0.46f, b = 0.50f, m = 1.6f, cx = s, cz = 0.09f
            )
        }
        // Suspensor belt turbine ring + glowing cyan core
        b.box(0f, -0.15f, 0.12f, 0.14f, 0.12f, 0.07f, 0.30f, 0.85f, 1.0f, 3f)
        return b.toArray()
    }

    fun buildCapeUpper(): FloatArray {
        val b = Buf()
        b.quad(-0.25f, 0f, 0f, 0.25f, 0f, 0f, 0.32f, -0.56f, 0.06f, -0.32f, -0.56f, 0.06f, 0.62f, 0.48f, 0.31f, 2f)
        b.quad(0.25f, 0f, 0.015f, -0.25f, 0f, 0.015f, -0.32f, -0.56f, 0.075f, 0.32f, -0.56f, 0.075f, 0.48f, 0.36f, 0.22f, 2f)
        return b.toArray()
    }

    fun buildCapeLower(): FloatArray {
        val b = Buf()
        b.quad(-0.32f, 0f, 0f, 0.32f, 0f, 0f, 0.39f, -0.50f, 0.05f, -0.39f, -0.50f, 0.05f, 0.55f, 0.42f, 0.26f, 2f)
        b.quad(0.32f, 0f, 0.015f, -0.32f, 0f, 0.015f, -0.39f, -0.50f, 0.065f, 0.39f, -0.50f, 0.065f, 0.42f, 0.31f, 0.19f, 2f)
        return b.toArray()
    }

    fun buildCrysknife(): FloatArray {
        val b = Buf()
        // Dark wrapped hilt
        b.box(0f, 0f, -0.05f, 0.036f, 0.036f, 0.14f, 0.18f, 0.14f, 0.10f, 1.6f)
        // Milky-white curved sandworm-tooth Crysknife blade
        b.tri(-0.015f, 0.018f, -0.12f, 0.015f, 0.018f, -0.12f, 0f, 0.004f, -0.52f, 0.92f, 0.94f, 0.96f, 3f)
        b.tri(0.015f, -0.018f, -0.12f, -0.015f, -0.018f, -0.12f, 0f, 0.004f, -0.52f, 0.85f, 0.88f, 0.92f, 1.6f)
        return b.toArray()
    }

    fun buildSuspensorFlare(): FloatArray {
        val b = Buf()
        b.lathe(
            profile = arrayOf(
                floatArrayOf(0f, 0.03f),
                floatArrayOf(-0.18f, 0.24f),
                floatArrayOf(-0.62f, 0.02f)
            ),
            segs = 10, r = 0.40f, g = 0.88f, b = 1.0f, m = 3f
        )
        return b.toArray()
    }

    // Translucent Holtzman Personal Shield Dome
    fun buildShieldDome(): FloatArray {
        val b = Buf()
        b.lathe(
            profile = arrayOf(
                floatArrayOf(0.00f, 0.45f),
                floatArrayOf(0.28f, 0.98f),
                floatArrayOf(0.95f, 1.12f),
                floatArrayOf(1.62f, 0.98f),
                floatArrayOf(1.98f, 0.56f),
                floatArrayOf(2.12f, 0.02f)
            ),
            segs = 14, r = 0.28f, g = 0.84f, b = 1.0f, m = 3f
        )
        return b.toArray()
    }

    // =========================================================================
    // FLYABLE MK1 SCOUT ORNITHOPTER (Articulated Fuselage, Canopy & 4 Wings!)
    // =========================================================================

    fun buildOrniBody(): FloatArray {
        val b = Buf()
        // Main armored dragonfly hull (dark metallic slate + desert sand trim)
        b.box(0f, 1.25f, 0.1f, 1.85f, 1.10f, 3.60f, 0.28f, 0.30f, 0.33f, 1.6f)
        // Tapered nose prow
        b.box(0f, 1.05f, -2.25f, 1.35f, 0.78f, 1.45f, 0.54f, 0.43f, 0.28f, 1.6f)
        b.box(0f, 0.96f, -3.15f, 0.82f, 0.52f, 0.72f, 0.48f, 0.38f, 0.24f, 1.6f)
        // Dorsal engine cowling & wing mounts
        b.box(0f, 1.92f, 0.35f, 1.28f, 0.45f, 2.55f, 0.20f, 0.22f, 0.25f, 1.6f)
        // Twin side intake pods
        b.box(-1.12f, 1.30f, 0.35f, 0.46f, 0.62f, 2.25f, 0.48f, 0.39f, 0.26f, 1.6f)
        b.box(1.12f, 1.30f, 0.35f, 0.46f, 0.62f, 2.25f, 0.48f, 0.39f, 0.26f, 1.6f)
        // Long tapered dragonfly tail boom
        b.box(0f, 1.48f, 3.35f, 0.78f, 0.56f, 3.20f, 0.32f, 0.33f, 0.36f, 1.6f)
        b.box(0f, 1.56f, 5.65f, 0.44f, 0.36f, 2.00f, 0.52f, 0.42f, 0.28f, 1.6f)
        // Tail V-stabilizer fins
        b.box(-0.75f, 1.78f, 6.35f, 1.55f, 0.10f, 0.75f, 0.22f, 0.24f, 0.27f, 1.6f)
        b.box(0.75f, 1.78f, 6.35f, 1.55f, 0.10f, 0.75f, 0.22f, 0.24f, 0.27f, 1.6f)
        b.box(0f, 2.18f, 6.35f, 0.12f, 0.95f, 0.85f, 0.58f, 0.46f, 0.30f, 1.6f)
        // Landing skids + struts
        for (s in floatArrayOf(-1.10f, 1.10f)) {
            b.box(s, 0.14f, -0.20f, 0.16f, 0.14f, 3.90f, 0.22f, 0.22f, 0.24f, 1.6f)
            b.box(s * 0.92f, 0.58f, -1.25f, 0.12f, 0.86f, 0.14f, 0.26f, 0.26f, 0.28f, 1.6f)
            b.box(s * 0.92f, 0.58f, 1.05f, 0.12f, 0.86f, 0.14f, 0.26f, 0.26f, 0.28f, 1.6f)
        }
        // Glowing cyan rear booster thruster & nose nav light
        b.box(0f, 1.38f, 1.98f, 0.72f, 0.38f, 0.22f, 0.35f, 0.85f, 1.0f, 3f)
        b.box(0f, 1.16f, -3.52f, 0.26f, 0.14f, 0.12f, 1.0f, 0.78f, 0.35f, 3f)
        return b.toArray()
    }

    fun buildOrniCanopy(): FloatArray {
        val b = Buf()
        // Faceted panoramic glass bubble cockpit (drawn with translucent alpha)
        b.box(0f, 1.68f, -1.55f, 1.48f, 0.78f, 2.05f, 0.45f, 0.78f, 0.92f, 1.6f)
        b.box(0f, 1.44f, -2.55f, 1.15f, 0.52f, 0.78f, 0.42f, 0.74f, 0.88f, 1.6f)
        return b.toArray()
    }

    // Single long mechanical ornithopter wing extending along +X from root (0,0,0)
    fun buildOrniWing(): FloatArray {
        val b = Buf()
        // Reinforced root hinge
        b.box(0.55f, 0f, 0f, 1.10f, 0.14f, 0.42f, 0.24f, 0.25f, 0.28f, 1.6f)
        // Main aerodynamic dragonfly blade (dark carbon + sand-gold leading edge)
        b.box(3.15f, 0f, 0.04f, 4.40f, 0.07f, 0.74f, 0.20f, 0.22f, 0.26f, 1.6f)
        b.box(3.15f, 0.02f, -0.32f, 4.40f, 0.08f, 0.14f, 0.62f, 0.49f, 0.30f, 1.6f)
        // Tapered outer wingtip feather
        b.box(6.05f, 0f, 0.06f, 1.65f, 0.05f, 0.46f, 0.30f, 0.31f, 0.35f, 1.6f)
        return b.toArray()
    }

    // =========================================================================
    // DESERT RAIDERS (Harkonnen / Scavenger Patrols) & THUMPER & BEAMS
    // =========================================================================

    fun buildRaiderTorso(): FloatArray {
        val b = Buf()
        b.lathe(
            profile = arrayOf(
                floatArrayOf(0.00f, 0.02f),
                floatArrayOf(0.05f, 0.23f),
                floatArrayOf(0.45f, 0.30f),
                floatArrayOf(0.65f, 0.26f),
                floatArrayOf(0.70f, 0.02f)
            ),
            segs = 10, r = 0.14f, g = 0.12f, b = 0.13f, m = 1.6f, scaleZ = 0.72f
        )
        // Crimson-iron chest emblem & pauldrons
        b.box(0f, 0.44f, -0.17f, 0.34f, 0.24f, 0.08f, 0.48f, 0.14f, 0.12f, 1.6f)
        b.box(0f, 0.14f, 0f, 0.46f, 0.10f, 0.32f, 0.22f, 0.10f, 0.10f, 1.6f)
        return b.toArray()
    }

    fun buildRaiderHead(): FloatArray {
        val b = Buf()
        b.lathe(
            profile = arrayOf(
                floatArrayOf(-0.02f, 0.18f),
                floatArrayOf(0.14f, 0.21f),
                floatArrayOf(0.28f, 0.18f),
                floatArrayOf(0.35f, 0.02f)
            ),
            segs = 10, r = 0.15f, g = 0.14f, b = 0.16f, m = 1.6f
        )
        // Glowing red Harkonnen visor slit
        b.box(0f, 0.17f, -0.195f, 0.19f, 0.045f, 0.04f, 1.0f, 0.22f, 0.18f, 3f)
        return b.toArray()
    }

    fun buildThumper(): FloatArray {
        val b = Buf()
        // Driven sand stake
        b.lathe(
            profile = arrayOf(
                floatArrayOf(0f, 0.26f),
                floatArrayOf(0.15f, 0.22f),
                floatArrayOf(1.35f, 0.14f),
                floatArrayOf(1.55f, 0.24f),
                floatArrayOf(1.75f, 0.06f)
            ),
            segs = 10, r = 0.36f, g = 0.34f, b = 0.32f, m = 1.6f
        )
        // Pulsing thumper striker head
        b.box(0f, 1.68f, 0f, 0.38f, 0.20f, 0.38f, 1.0f, 0.62f, 0.18f, 3f)
        return b.toArray()
    }

    // Unit beam from Z = 0 to Z = -1 (scaled to beam length in renderer)
    fun buildBeam(): FloatArray {
        val b = Buf()
        b.box(0f, 0f, -0.5f, 0.09f, 0.09f, 1.0f, 1.0f, 0.55f, 0.22f, 3f)
        return b.toArray()
    }

    // =========================================================================
    // ENVIRONMENT & LANDMARKS (Enhanced Mesas, Windtraps, Wrecks, Spice)
    // =========================================================================

    fun buildMesa(): FloatArray {
        val b = Buf()
        b.lathe(
            profile = arrayOf(
                floatArrayOf(0.00f, 1.18f),
                floatArrayOf(0.16f, 0.96f),
                floatArrayOf(0.34f, 0.88f),
                floatArrayOf(0.50f, 0.72f),
                floatArrayOf(0.70f, 0.77f),
                floatArrayOf(0.92f, 0.66f),
                floatArrayOf(1.00f, 0.58f),
                floatArrayOf(1.00f, 0.01f)
            ),
            segs = 13, r = 0.50f, g = 0.35f, b = 0.23f, m = 1f, wobbleAmp = 0.20f, wobbleFreq = 3f, seed = 1.3f
        )
        return b.toArray()
    }

    fun buildCrag(): FloatArray {
        val b = Buf()
        b.lathe(
            profile = arrayOf(
                floatArrayOf(0.00f, 1.08f),
                floatArrayOf(0.28f, 0.78f),
                floatArrayOf(0.60f, 0.45f),
                floatArrayOf(0.86f, 0.20f),
                floatArrayOf(1.00f, 0.02f)
            ),
            segs = 10, r = 0.42f, g = 0.29f, b = 0.20f, m = 1f, wobbleAmp = 0.28f, wobbleFreq = 4f, seed = 2.7f
        )
        return b.toArray()
    }

    fun buildRockArch(): FloatArray {
        val b = Buf()
        val segs = 12
        val spanR = 6.2f
        val archH = 5.6f
        for (i in 0 until segs) {
            val t0 = i.toFloat() / segs
            val t1 = (i + 1).toFloat() / segs
            val a0 = t0 * PI.toFloat()
            val a1 = t1 * PI.toFloat()
            val x0 = -cos(a0) * spanR; val y0 = sin(a0) * archH
            val x1 = -cos(a1) * spanR; val y1 = sin(a1) * archH
            val thick = 1.55f - sin(a0) * 0.42f
            val cx = (x0 + x1) * 0.5f
            val cy = (y0 + y1) * 0.5f
            b.box(cx, cy, 0f, abs(x1 - x0) + thick, abs(y1 - y0) + thick, thick * 1.15f, 0.48f, 0.33f, 0.22f, 1f)
        }
        return b.toArray()
    }

    fun buildWindtrapTower(): FloatArray {
        val b = Buf()
        // Stepped reinforced brutalist foundation
        b.box(0f, 0.12f, 0f, 1.55f, 0.24f, 1.55f, 0.34f, 0.32f, 0.29f, 1f)
        b.box(0f, 0.56f, 0f, 0.96f, 0.68f, 0.96f, 0.42f, 0.38f, 0.34f, 1.6f)
        // Cooling louver fins
        for (i in 0..3) {
            val fy = 0.30f + i * 0.14f
            b.box(0f, fy, 0f, 1.24f, 0.05f, 1.24f, 0.26f, 0.24f, 0.22f, 1.6f)
        }
        // Intake mast & beacon light
        b.box(0f, 0.94f, 0f, 0.48f, 0.22f, 0.48f, 0.28f, 0.30f, 0.34f, 1.6f)
        b.box(0f, 1.09f, 0f, 0.22f, 0.08f, 0.22f, 1.0f, 0.72f, 0.28f, 3f)
        return b.toArray()
    }

    fun buildWindtrapRotor(): FloatArray {
        val b = Buf()
        b.box(0f, 0f, 0f, 0.22f, 0.16f, 0.22f, 0.32f, 0.34f, 0.36f, 1.6f)
        b.box(0f, 0f, 0f, 2.20f, 0.08f, 0.28f, 0.62f, 0.56f, 0.44f, 1.6f)
        b.box(0f, 0f, 0f, 0.28f, 0.08f, 2.20f, 0.62f, 0.56f, 0.44f, 1.6f)
        return b.toArray()
    }

    fun buildSpiceCrater(): FloatArray {
        val b = Buf()
        b.lathe(
            profile = arrayOf(
                floatArrayOf(0.00f, 4.4f),
                floatArrayOf(0.32f, 3.3f),
                floatArrayOf(0.55f, 2.6f),
                floatArrayOf(0.18f, 1.8f),
                floatArrayOf(0.05f, 0.02f)
            ),
            segs = 14, r = 0.64f, g = 0.30f, b = 0.58f, m = 0.2f, wobbleAmp = 0.12f, wobbleFreq = 5f
        )
        return b.toArray()
    }

    fun buildSpiceCluster(): FloatArray {
        val b = Buf()
        val spires = arrayOf(
            floatArrayOf(0f, 0f, 0.70f, 2.2f),
            floatArrayOf(0.85f, 0.45f, 0.45f, 1.55f),
            floatArrayOf(-0.80f, 0.55f, 0.48f, 1.65f),
            floatArrayOf(0.35f, -0.85f, 0.42f, 1.35f),
            floatArrayOf(-0.65f, -0.60f, 0.38f, 1.25f)
        )
        for (sp in spires) {
            b.lathe(
                profile = arrayOf(
                    floatArrayOf(0f, sp[2]),
                    floatArrayOf(sp[3] * 0.45f, sp[2] * 0.65f),
                    floatArrayOf(sp[3], 0.02f)
                ),
                segs = 6, r = 0.90f, g = 0.40f, b = 0.98f, m = 3f, cx = sp[0], cz = sp[1]
            )
        }
        return b.toArray()
    }

    fun buildSpiceRing(): FloatArray {
        val b = Buf()
        val segs = 14
        val twoPi = (2.0 * PI).toFloat()
        val r0 = 1.15f; val r1 = 1.48f
        for (i in 0 until segs) {
            val a0 = (i.toFloat() / segs) * twoPi
            val a1 = ((i + 1).toFloat() / segs) * twoPi
            b.quad(
                cos(a0) * r0, 0f, sin(a0) * r0,
                cos(a1) * r0, 0f, sin(a1) * r0,
                cos(a1) * r1, 0.22f, sin(a1) * r1,
                cos(a0) * r1, 0.22f, sin(a0) * r1,
                0.94f, 0.50f, 1.0f, 3f
            )
        }
        return b.toArray()
    }

    fun buildDewPlant(): FloatArray {
        val b = Buf()
        val leaves = 7
        val twoPi = (2.0 * PI).toFloat()
        for (i in 0 until leaves) {
            val a = (i.toFloat() / leaves) * twoPi
            val ca = cos(a); val sa = sin(a)
            val px = -sa * 0.22f; val pz = ca * 0.22f
            b.tri(px, 0.1f, pz, -px, 0.1f, -pz, ca * 1.18f, 0.88f, sa * 1.18f, 0.18f, 0.52f, 0.36f, 2f)
            b.tri(-px, 0.1f, -pz, px, 0.1f, pz, ca * 1.18f, 0.88f, sa * 1.18f, 0.14f, 0.42f, 0.30f, 2f)
        }
        return b.toArray()
    }

    fun buildDewPods(): FloatArray {
        val b = Buf()
        for (i in 0 until 4) {
            val a = i * 1.57f + 0.4f
            b.lathe(
                profile = arrayOf(
                    floatArrayOf(0.25f, 0.02f),
                    floatArrayOf(0.45f, 0.19f),
                    floatArrayOf(0.68f, 0.02f)
                ),
                segs = 7, r = 0.32f, g = 0.88f, b = 1.0f, m = 3f,
                cx = cos(a) * 0.40f, cz = sin(a) * 0.40f
            )
        }
        return b.toArray()
    }

    fun buildCrashedOrnithopter(): FloatArray {
        val b = Buf()
        // Half-buried wrecked fuselage with sand-scorched armor
        b.box(0f, 0.58f, 0f, 1.65f, 1.05f, 3.25f, 0.34f, 0.30f, 0.25f, 1.6f)
        b.box(0f, 0.88f, -1.25f, 1.15f, 0.62f, 1.20f, 0.20f, 0.34f, 0.40f, 1.6f)
        // Broken dragonfly wings splayed in the sand
        b.box(2.15f, 0.68f, 0.32f, 3.10f, 0.10f, 0.68f, 0.42f, 0.35f, 0.26f, 1.6f)
        b.box(-1.80f, 0.46f, -0.35f, 2.35f, 0.10f, 0.62f, 0.36f, 0.30f, 0.22f, 1.6f)
        // Snapped tail boom
        b.box(0.20f, 0.68f, 2.55f, 0.60f, 0.44f, 2.35f, 0.32f, 0.28f, 0.24f, 1.6f)
        // Salvageable glowing power cell beacon!
        b.box(0f, 1.24f, -0.15f, 0.38f, 0.22f, 0.38f, 1.0f, 0.78f, 0.24f, 3f)
        return b.toArray()
    }

    fun buildStilltent(): FloatArray {
        val b = Buf()
        b.lathe(
            profile = arrayOf(
                floatArrayOf(0.00f, 2.55f),
                floatArrayOf(0.78f, 2.38f),
                floatArrayOf(1.62f, 1.75f),
                floatArrayOf(2.18f, 0.88f),
                floatArrayOf(2.40f, 0.02f)
            ),
            segs = 12, r = 0.68f, g = 0.55f, b = 0.35f, m = 2f
        )
        b.box(0f, 0.78f, -2.18f, 1.05f, 1.38f, 0.35f, 0.14f, 0.20f, 0.24f, 2f)
        b.box(0f, 1.54f, -2.20f, 0.62f, 0.13f, 0.14f, 0.38f, 0.96f, 0.66f, 3f)
        return b.toArray()
    }

    fun buildWormSegment(): FloatArray {
        val b = Buf()
        b.lathe(
            profile = arrayOf(
                floatArrayOf(-1.38f, 2.45f),
                floatArrayOf(-0.65f, 2.90f),
                floatArrayOf(0.00f, 3.05f),
                floatArrayOf(0.65f, 2.90f),
                floatArrayOf(1.38f, 2.45f)
            ),
            segs = 14, r = 0.42f, g = 0.31f, b = 0.22f, m = 1f, wobbleAmp = 0.04f, wobbleFreq = 7f
        )
        return b.toArray()
    }

    fun buildWormMaw(): FloatArray {
        val b = Buf()
        b.lathe(
            profile = arrayOf(
                floatArrayOf(-1.35f, 2.75f),
                floatArrayOf(0.00f, 3.25f),
                floatArrayOf(1.25f, 3.45f),
                floatArrayOf(1.55f, 2.85f),
                floatArrayOf(0.45f, 0.20f)
            ),
            segs = 16, r = 0.48f, g = 0.29f, b = 0.20f, m = 1f
        )
        val teeth = 14
        val twoPi = (2.0 * PI).toFloat()
        for (i in 0 until teeth) {
            val a = (i.toFloat() / teeth) * twoPi
            val cx = cos(a) * 2.55f; val cz = sin(a) * 2.55f
            val ix = cos(a) * 1.15f; val iz = sin(a) * 1.15f
            val px = -sin(a) * 0.24f; val pz = cos(a) * 0.24f
            b.tri(cx - px, 1.38f, cz - pz, cx + px, 1.38f, cz + pz, ix, 1.18f, iz, 0.96f, 0.88f, 0.72f, 3f)
        }
        return b.toArray()
    }

    fun buildDisc(radius: Float, segs: Int, r: Float, g: Float, bCol: Float, mat: Float): FloatArray {
        val b = Buf()
        val twoPi = (2.0 * PI).toFloat()
        for (i in 0 until segs) {
            val a0 = (i.toFloat() / segs) * twoPi
            val a1 = ((i + 1).toFloat() / segs) * twoPi
            b.tri(0f, 0f, 0f, cos(a0) * radius, 0f, sin(a0) * radius, cos(a1) * radius, 0f, sin(a1) * radius, r, g, bCol, mat)
        }
        return b.toArray()
    }
}
