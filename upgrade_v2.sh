#!/data/data/com.termux/files/usr/bin/bash
set -e

cd ~/arrakis-3d
PKG_DIR="app/src/main/java/com/dune/arrakis"

# 1. Switch to Landscape orientation in AndroidManifest.xml
cat << 'EOF' > app/src/main/AndroidManifest.xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-feature android:glEsVersion="0x00030000" android:required="true" />

    <application
        android:label="Arrakis: Awakening"
        android:allowBackup="false"
        android:theme="@android:style/Theme.Black.NoTitleBar.Fullscreen">

        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:screenOrientation="sensorLandscape"
            android:configChanges="orientation|screenSize|keyboardHidden">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>

    </application>
</manifest>
EOF

# 2. WorldGen.kt (Open-world terrain, rock safe islands, smooth normals, resource nodes)
cat << 'EOF' > "$PKG_DIR/WorldGen.kt"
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
EOF

# 3. HudOverlayView.kt (Dual-thumb controls, Seismic Worm-Sign bar, Survival HUD, Radar)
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
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

class HudOverlayView(
    context: Context,
    private val renderer: DuneRenderer
) : View(context) {

    // Multi-touch state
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

    // Tactical button circles (computed in onSizeChanged)
    private data class TouchBtn(var cx: Float = 0f, var cy: Float = 0f, var r: Float = 60f)
    private val btnGlide = TouchBtn()
    private val btnSprint = TouchBtn()
    private val btnHarvest = TouchBtn()
    private val btnTent = TouchBtn()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        setShadowLayer(5f, 1.5f, 1.5f, Color.argb(210, 0, 0, 0))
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
                    hit(btnHarvest, x, y) -> {
                        renderer.requestHarvest()
                    }
                    hit(btnTent, x, y) -> {
                        renderer.requestBuildShelter()
                    }
                    x < width * 0.44f && joyPointerId == -1 -> {
                        joyPointerId = pid
                        joyOriginX = x
                        joyOriginY = y
                        joyKnobX = x
                        joyKnobY = y
                        syncMove()
                    }
                    lookPointerId == -1 -> {
                        lookPointerId = pid
                        lookLastX = x
                        lookLastY = y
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
                        lookLastX = x
                        lookLastY = y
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

        // 1. Top-Left Survival Vitals (Water, Sun Heat, Spice, Salvage)
        drawVitalsPanel(canvas, u, state)

        // 2. Top-Center Seismic Worm-Sign Oscilloscope & Zone Status
        drawWormSignBar(canvas, w, u, state)

        // 3. Top-Right Desert Radar
        drawRadar(canvas, w, u, state)

        // 4. Left Virtual Joystick
        drawJoystick(canvas, u)

        // 5. Right Tactical Action Buttons
        drawActionButtons(canvas, u, state)

        // 6. Contextual prompt or status toast
        if (state.toastText.isNotEmpty()) {
            textPaint.color = Color.rgb(255, 232, 175)
            textPaint.textSize = u * 0.036f
            textPaint.textAlign = Paint.Align.CENTER
            canvas.drawText(state.toastText, w * 0.5f, h * 0.78f, textPaint)
        } else if (state.nearbyPrompt.isNotEmpty()) {
            textPaint.color = Color.rgb(125, 240, 255)
            textPaint.textSize = u * 0.036f
            textPaint.textAlign = Paint.Align.CENTER
            canvas.drawText(state.nearbyPrompt, w * 0.5f, h * 0.78f, textPaint)
        }

        // 7. Death Overlay
        if (state.dead) {
            fillPaint.color = Color.argb(170, 32, 10, 4)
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
            canvas.drawText("[ TAP ANYWHERE TO RESPAWN ON BASIN ROCK ]", w * 0.5f, h * 0.66f, textPaint)
        }

        postInvalidateOnAnimation()
    }

    private fun drawTitleOverlay(canvas: Canvas, w: Float, h: Float, u: Float) {
        fillPaint.color = Color.argb(125, 28, 14, 6)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = Color.rgb(255, 215, 145)
        textPaint.textSize = u * 0.095f
        canvas.drawText("ARRAKIS : AWAKENING", w * 0.5f, h * 0.30f, textPaint)

        textPaint.color = Color.rgb(235, 215, 185)
        textPaint.textSize = u * 0.034f
        canvas.drawText("LEFT THUMB: MOVE   |   RIGHT DRAG: 360 CAMERA", w * 0.5f, h * 0.46f, textPaint)
        canvas.drawText("STAY ON ROCKS TO AVOID SHAI-HULUD  •  HARVEST DEW & SPICE BLOWS", w * 0.5f, h * 0.54f, textPaint)
        canvas.drawText("USE SUSPENSOR BELT TO GLIDE  •  COLLECT 3 SALVAGE TO BUILD STILLTENT", w * 0.5f, h * 0.62f, textPaint)

        textPaint.color = Color.rgb(120, 235, 255)
        textPaint.textSize = u * 0.048f
        canvas.drawText("[ TAP TO ENTER THE DESERT ]", w * 0.5f, h * 0.78f, textPaint)
    }

    private fun drawVitalsPanel(canvas: Canvas, u: Float, state: DuneRenderer.HudState) {
        val x0 = u * 0.04f
        val y0 = u * 0.04f
        val barW = u * 0.36f
        val barH = u * 0.024f

        // Water Bar
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = u * 0.026f
        textPaint.color = Color.rgb(135, 228, 255)
        canvas.drawText("WATER ${state.water.toInt()}%", x0, y0 + u * 0.022f, textPaint)

        val wy = y0 + u * 0.032f
        fillPaint.color = Color.argb(130, 10, 20, 28)
        rectF.set(x0, wy, x0 + barW, wy + barH)
        canvas.drawRoundRect(rectF, 6f, 6f, fillPaint)
        fillPaint.color = if (state.water < 25f) Color.rgb(255, 90, 75) else Color.rgb(55, 195, 245)
        rectF.set(x0, wy, x0 + barW * (state.water / 100f).coerceIn(0f, 1f), wy + barH)
        canvas.drawRoundRect(rectF, 6f, 6f, fillPaint)

        // Sun Heat / Shade Bar
        val hyLabel = wy + barH + u * 0.036f
        textPaint.color = if (state.inShade) Color.rgb(145, 245, 175) else Color.rgb(255, 195, 105)
        val shadeStr = if (state.inShade) "SHADED" else "SUN HEAT ${state.heat.toInt()}%"
        canvas.drawText(shadeStr, x0, hyLabel, textPaint)

        val hy = hyLabel + u * 0.01f
        fillPaint.color = Color.argb(130, 28, 16, 8)
        rectF.set(x0, hy, x0 + barW, hy + barH)
        canvas.drawRoundRect(rectF, 6f, 6f, fillPaint)
        fillPaint.color = Color.rgb(255, 145, 45)
        rectF.set(x0, hy, x0 + barW * (state.heat / 100f).coerceIn(0f, 1f), hy + barH)
        canvas.drawRoundRect(rectF, 6f, 6f, fillPaint)

        // Inventory counters
        val invY = hy + barH + u * 0.044f
        textPaint.textSize = u * 0.03f
        textPaint.color = Color.rgb(228, 145, 255)
        canvas.drawText("SPICE ${state.spice}", x0, invY, textPaint)
        textPaint.color = Color.rgb(255, 215, 130)
        canvas.drawText("SALVAGE ${state.salvage}/3", x0 + u * 0.22f, invY, textPaint)
    }

    private fun drawWormSignBar(canvas: Canvas, w: Float, u: Float, state: DuneRenderer.HudState) {
        val cx = w * 0.5f
        val topY = u * 0.032f
        val boxW = u * 0.56f
        val boxH = u * 0.075f

        fillPaint.color = Color.argb(120, 24, 12, 6)
        rectF.set(cx - boxW * 0.5f, topY, cx + boxW * 0.5f, topY + boxH)
        canvas.drawRoundRect(rectF, 12f, 12f, fillPaint)

        val isDanger = state.wormThreat > 0.55f || state.wormActive
        strokePaint.strokeWidth = 2.5f
        strokePaint.color = when {
            state.wormActive -> Color.rgb(255, 55, 45)
            !state.onRock -> Color.rgb(255, 175, 75)
            else -> Color.argb(160, 180, 160, 125)
        }
        canvas.drawRoundRect(rectF, 12f, 12f, strokePaint)

        // Seismic waveform (signature Dune: Awakening indicator!)
        val midY = topY + boxH * 0.52f
        val amp = if (state.onRock && !state.wormActive) 2f else (4f + state.wormThreat * boxH * 0.42f)
        wavePath.reset()
        val steps = 36
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val px = (cx - boxW * 0.44f) + t * (boxW * 0.88f)
            val env = sin(t * PI).toFloat()
            val freq = 18f + state.wormThreat * 26f
            val py = midY + sin(t * freq + uiTime * (3f + state.wormThreat * 9f)) * amp * env
            if (i == 0) wavePath.moveTo(px, py) else wavePath.lineTo(px, py)
        }
        strokePaint.strokeWidth = if (isDanger) 4f else 2.6f
        strokePaint.color = when {
            state.wormActive -> Color.rgb(255, 45, 35)
            state.wormThreat > 0.5f -> Color.rgb(255, 110, 45)
            !state.onRock -> Color.rgb(255, 200, 95)
            else -> Color.rgb(145, 225, 165)
        }
        canvas.drawPath(wavePath, strokePaint)

        // Zone label below box
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = u * 0.025f
        val label = when {
            state.wormActive -> "!! SHAI-HULUD BREACH - GET TO ROCK !!"
            state.wormThreat > 0.55f -> "WORM SIGN RISING"
            state.onRock -> "SAFE : BEDROCK OUTCROP"
            else -> "OPEN SAND : WORM TERRITORY"
        }
        textPaint.color = strokePaint.color
        canvas.drawText(label, cx, topY + boxH + u * 0.032f, textPaint)
    }

    private fun drawRadar(canvas: Canvas, w: Float, u: Float, state: DuneRenderer.HudState) {
        val r = u * 0.135f
        val cx = w - u * 0.04f - r
        val cy = u * 0.04f + r
        val range = 135f

        fillPaint.color = Color.argb(145, 24, 14, 8)
        canvas.drawCircle(cx, cy, r, fillPaint)
        strokePaint.strokeWidth = 2.5f
        strokePaint.color = Color.argb(175, 235, 185, 115)
        canvas.drawCircle(cx, cy, r, strokePaint)

        // Rotate radar to camera heading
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
        fillPaint.color = Color.argb(125, 170, 145, 115)
        for (isl in WorldGen.islands) {
            val pt = toRadar(isl.x, isl.z) ?: continue
            val rr = (isl.radius / range) * r
            canvas.drawCircle(pt.first, pt.second, rr.coerceAtLeast(3f), fillPaint)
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
            val dotR = if (n.type == WorldGen.NodeType.SPICE) 4.8f else 3.4f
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

        // Player arrow at center
        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 4f, fillPaint)
    }

    private fun drawJoystick(canvas: Canvas, u: Float) {
        val baseR = u * 0.14f
        val knobR = u * 0.056f
        val cx = if (joyPointerId != -1) joyOriginX else u * 0.21f
        val cy = if (joyPointerId != -1) joyOriginY else height - u * 0.22f
        val kx = if (joyPointerId != -1) joyKnobX else cx
        val ky = if (joyPointerId != -1) joyKnobY else cy

        fillPaint.color = Color.argb(if (joyPointerId != -1) 70 else 35, 255, 225, 175)
        canvas.drawCircle(cx, cy, baseR, fillPaint)
        strokePaint.strokeWidth = 2.5f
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

        strokePaint.strokeWidth = if (active) 4f else 2.5f
        strokePaint.color = if (active) accent else Color.argb(165, 240, 200, 145)
        canvas.drawCircle(btn.cx, btn.cy, btn.r, strokePaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = u * 0.028f
        textPaint.color = Color.WHITE
        canvas.drawText(label, btn.cx, btn.cy + u * 0.01f, textPaint)
    }
}
EOF

# 4. MainActivity.kt (Immersive Landscape GLSurfaceView + HudOverlayView)
cat << 'EOF' > "$PKG_DIR/MainActivity.kt"
package com.dune.arrakis

import android.app.Activity
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout

class MainActivity : Activity() {

    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: DuneRenderer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersiveMode()

        val prefs = getSharedPreferences("arrakis_awakening_prefs", MODE_PRIVATE)
        val savedBest = prefs.getInt("best_spice", 0)

        val root = FrameLayout(this)

        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        }

        renderer = DuneRenderer(
            initialBest = savedBest,
            onSaveBest = { newBest ->
                prefs.edit().putInt("best_spice", newBest).apply()
            }
        )

        glView.setRenderer(renderer)
        glView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        root.addView(glView)

        val hud = HudOverlayView(this, renderer)
        root.addView(hud)

        setContentView(root)
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveMode() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    override fun onResume() {
        super.onResume()
        glView.onResume()
    }

    override fun onPause() {
        super.onPause()
        glView.onPause()
    }
}
EOF

# 5. DuneRenderer.kt (Sky Dome Shader, Smooth Rippled Dunes, Stillsuit Character, Survival & Shai-Hulud)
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
import kotlin.math.min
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
        val heat: Float = 12f,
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
        val nearbyPrompt: String = "",
        val toastText: String = ""
    )

    @Volatile var hudState = HudState(bestSpice = initialBest)
        private set

    @Volatile var nodesSnapshot: List<WorldGen.WorldNode> = emptyList()
        private set

    // Input latches from HudOverlayView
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

    // Player physics & survival state
    private var started = false
    private var dead = false
    private var deathReason = ""
    private var playerX = 0f
    private var playerY = 0f
    private var playerZ = 0f
    private var velY = 0f
    private var grounded = true
    private var charYawDeg = 0f
    private var moveSpeedNorm = 0f
    private var walkCycle = 0f

    private var camYaw = 0f       // radians; 0 looks along -Z
    private var camPitch = 0.24f  // radians
    private var aspect = 1.77f
    private val fovDeg = 60f

    private var water = 100f
    private var heat = 10f
    private var spice = 0
    private var bestSpice = initialBest
    private var salvage = 0
    private var wormThreat = 0f
    private var toastText = ""
    private var toastTimer = 0f
    private var shakeTime = 0f
    private var elapsed = 0f
    private var lastFrameNs = 0L

    // Shai-Hulud active hunter state
    private var wormActive = false
    private var wormX = 0f
    private var wormZ = 0f
    private var wormDirX = 0f
    private var wormDirZ = -1f
    private var wormTimer = 0f

    private val nodes = WorldGen.createInitialNodes()

    // Wind-blown sand dust motes
    private val dustCount = 55
    private val dustPos = FloatArray(dustCount * 3)

    // Matrices
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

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
    private var uTime = 0

    // Indexed smooth terrain grid centered on player
    private val gridN = 56
    private val cellSize = 2.6f
    private val terrainVertCount = gridN * gridN
    private val terrainIndexCount = (gridN - 1) * (gridN - 1) * 6
    private val terrainFloats = FloatArray(terrainVertCount * 10)
    private lateinit var terrainVBuf: FloatBuffer
    private var terrainVbo = 0
    private var terrainIbo = 0
    private var lastSnapX = Int.MIN_VALUE
    private var lastSnapZ = Int.MIN_VALUE

    // Procedural meshes (10 floats/vert: pos3, norm3, col3, mat1)
    private class Mesh(val vbo: Int, val count: Int)
    private lateinit var boxCharDark: Mesh
    private lateinit var boxCharTan: Mesh
    private lateinit var capeMesh: Mesh
    private lateinit var headMesh: Mesh
    private lateinit var packMesh: Mesh
    private lateinit var suspensorGlowMesh: Mesh
    private lateinit var shadowMesh: Mesh
    private lateinit var cragMesh: Mesh
    private lateinit var spiceMoundMesh: Mesh
    private lateinit var spicePlumeMesh: Mesh
    private lateinit var dewLeafMesh: Mesh
    private lateinit var dewBulbMesh: Mesh
    private lateinit var salvageMesh: Mesh
    private lateinit var shelterMesh: Mesh
    private lateinit var wormSegMesh: Mesh
    private lateinit var wormHeadMesh: Mesh
    private lateinit var dustMoteMesh: Mesh

    // Sun direction (high golden late-afternoon Arrakis sun)
    private val sunX = 0.48f
    private val sunY = 0.42f
    private val sunZ = -0.77f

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

        // Build sky program & fullscreen quad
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

        // Build world shader
        worldProg = buildProgram(WORLD_VS, WORLD_FS)
        uMvp = GLES30.glGetUniformLocation(worldProg, "uMVP")
        uModel = GLES30.glGetUniformLocation(worldProg, "uModel")
        uSunDir = GLES30.glGetUniformLocation(worldProg, "uSunDir")
        uCamPos = GLES30.glGetUniformLocation(worldProg, "uCamPos")
        uTime = GLES30.glGetUniformLocation(worldProg, "uTime")

        // Terrain VBO + IBO
        terrainVBuf = ByteBuffer.allocateDirect(terrainFloats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val ids = IntArray(2)
        GLES30.glGenBuffers(2, ids, 0)
        terrainVbo = ids[0]
        terrainIbo = ids[1]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, terrainVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, terrainFloats.size * 4, null, GLES30.GL_DYNAMIC_DRAW)

        val indices = ShortArray(terrainIndexCount)
        var ii = 0
        for (z in 0 until gridN - 1) {
            for (x in 0 until gridN - 1) {
                val i00 = (z * gridN + x).toShort()
                val i10 = (z * gridN + x + 1).toShort()
                val i01 = ((z + 1) * gridN + x).toShort()
                val i11 = ((z + 1) * gridN + x + 1).toShort()
                indices[ii++] = i00; indices[ii++] = i10; indices[ii++] = i01
                indices[ii++] = i10; indices[ii++] = i11; indices[ii++] = i01
            }
        }
        val iBuf: ShortBuffer = ByteBuffer.allocateDirect(indices.size * 2)
            .order(ByteOrder.nativeOrder()).asShortBuffer().put(indices)
        iBuf.position(0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, terrainIbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, iBuf, GLES30.GL_STATIC_DRAW)

        // Build procedural 3D meshes
        boxCharDark = createMesh(buildBox(1f, 1f, 1f, 0.16f, 0.17f, 0.19f, 2f))
        boxCharTan = createMesh(buildBox(1f, 1f, 1f, 0.44f, 0.36f, 0.25f, 2f))
        capeMesh = createMesh(buildCape())
        headMesh = createMesh(buildStillsuitHead())
        packMesh = createMesh(buildBox(0.42f, 0.56f, 0.24f, 0.24f, 0.22f, 0.20f, 2f))
        suspensorGlowMesh = createMesh(buildOctahedron(0.32f, 0.32f, 0.30f, 0.85f, 1.0f, 3f))
        shadowMesh = createMesh(buildDisc(0.95f, 14, 0.14f, 0.08f, 0.04f, 2f))
        cragMesh = createMesh(buildBasaltCrag())
        spiceMoundMesh = createMesh(buildDisc(3.2f, 16, 0.58f, 0.20f, 0.42f, 2f))
        spicePlumeMesh = createMesh(buildOctahedron(0.85f, 2.2f, 0.88f, 0.35f, 1.0f, 3f))
        dewLeafMesh = createMesh(buildDewPlant())
        dewBulbMesh = createMesh(buildOctahedron(0.28f, 0.38f, 0.25f, 0.88f, 1.0f, 3f))
        salvageMesh = createMesh(buildSalvageWreck())
        shelterMesh = createMesh(buildStilltent())
        wormSegMesh = createMesh(buildWormSegment())
        wormHeadMesh = createMesh(buildWormMaw())
        dustMoteMesh = createMesh(buildOctahedron(0.06f, 0.06f, 0.96f, 0.78f, 0.52f, 3f))

        resetPlayer(startGame = false)
        initDust()
        lastFrameNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, fovDeg, aspect, 0.35f, 240f)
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
        playerZ = 3f
        playerY = WorldGen.getHeight(playerX, playerZ)
        velY = 0f
        grounded = true
        camYaw = 0f
        camPitch = 0.22f
        charYawDeg = 0f
        water = 100f
        heat = 10f
        wormThreat = 0f
        wormActive = false
        shakeTime = 0f
        toastText = if (startGame) "HARVEST DEW & SPICE • WATCH WORM SIGN ON OPEN SAND" else ""
        toastTimer = 4.5f
        lastSnapX = Int.MIN_VALUE
        nodesSnapshot = nodes.toList()
        publishHud("")
    }

    private fun initDust() {
        for (i in 0 until dustCount) {
            dustPos[i * 3] = playerX + (Random.nextFloat() - 0.5f) * 32f
            dustPos[i * 3 + 1] = playerY + Random.nextFloat() * 7f
            dustPos[i * 3 + 2] = playerZ + (Random.nextFloat() - 0.5f) * 32f
        }
    }

    private fun showToast(msg: String, duration: Float = 2.6f) {
        toastText = msg
        toastTimer = duration
    }

    private fun updateGame(dt: Float) {
        elapsed += dt

        // Update drifting desert dust around player
        for (i in 0 until dustCount) {
            val base = i * 3
            dustPos[base] += 4.2f * dt
            dustPos[base + 2] += 1.4f * dt
            if (absDist(dustPos[base] - playerX, dustPos[base + 2] - playerZ) > 20f) {
                dustPos[base] = playerX + (Random.nextFloat() - 0.5f) * 34f
                dustPos[base + 2] = playerZ + (Random.nextFloat() - 0.5f) * 34f
                dustPos[base + 1] = WorldGen.getHeight(dustPos[base], dustPos[base + 2]) + 0.5f + Random.nextFloat() * 5.5f
            }
        }

        if (!started) {
            // Scenic slow pan over Arrakis basin before tap
            camYaw += dt * 0.14f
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

        // Camera orbit from right thumb
        val dyaw = pendingYawDelta
        val dpitch = pendingPitchDelta
        pendingYawDelta = 0f
        pendingPitchDelta = 0f
        camYaw += dyaw
        camPitch = (camPitch + dpitch).coerceIn(-0.18f, 0.92f)

        // Character movement relative to camera yaw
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
            val baseSpeed = if (sprinting) 12.6f else 7.2f
            val speed = baseSpeed * mag
            moveX = ux * speed
            moveZ = uz * speed

            // Smoothly rotate character toward movement direction
            val targetDeg = atan2(-ux, -uz) * (180f / PI.toFloat())
            var diff = targetDeg - charYawDeg
            while (diff > 180f) diff -= 360f
            while (diff < -180f) diff += 360f
            charYawDeg += diff * (dt * 11f).coerceAtMost(1f)
            moveSpeedNorm = (speed / 12.6f).coerceIn(0f, 1f)
            walkCycle += dt * (if (sprinting) 13f else 8.5f)
        } else {
            moveSpeedNorm *= (1f - dt * 10f).coerceAtLeast(0f)
        }

        var nextX = (playerX + moveX * dt).coerceIn(-210f, 210f)
        var nextZ = (playerZ + moveZ * dt).coerceIn(-210f, 210f)

        // Solid collision against basalt crags
        for (c in WorldGen.crags) {
            val dx = nextX - c.x
            val dz = nextZ - c.z
            val minD = c.radius * 0.95f + 0.65f
            val dSq = dx * dx + dz * dz
            if (dSq < minD * minD && dSq > 1e-5f) {
                val d = sqrt(dSq)
                nextX = c.x + (dx / d) * minD
                nextZ = c.z + (dz / d) * minD
            }
        }
        playerX = nextX
        playerZ = nextZ

        // Jump & Holtzman Suspensor Belt Glide
        if (pendingJump) {
            pendingJump = false
            if (grounded) {
                velY = 9.2f
                grounded = false
            }
        }
        val gliding = !grounded && inGlideHeld && velY < 0.8f
        val gravity = if (gliding) 4.2f else 22.5f
        velY -= gravity * dt
        if (gliding && velY < -2.4f) velY = -2.4f
        playerY += velY * dt

        val groundY = WorldGen.getHeight(playerX, playerZ)
        if (playerY <= groundY) {
            playerY = groundY
            velY = 0f
            grounded = true
        }

        // Terrain patch update
        updateTerrainIfNeeded()

        // Biome & Shelter shade checks
        val onRock = WorldGen.rockFactor(playerX, playerZ) > 0.36f
        var inShade = false
        for (c in WorldGen.crags) {
            if (absDist(playerX - c.x, playerZ - c.z) < c.radius + 3.4f) {
                inShade = true
                break
            }
        }
        for (n in nodes) {
            if (n.type == WorldGen.NodeType.SHELTER && absDist(playerX - n.x, playerZ - n.z) < 5.2f) {
                inShade = true
                water = (water + dt * 11f).coerceAtMost(100f)
            }
        }

        // Hydration & Sun Heat
        if (inShade) {
            heat = (heat - dt * 16f).coerceAtLeast(0f)
            water = (water - dt * 0.35f).coerceAtLeast(0f)
        } else {
            val heatGain = if (sprinting) 3.4f else 1.4f
            heat = (heat + dt * heatGain).coerceAtMost(100f)
            val waterDrain = 0.85f + (if (sprinting) 1.35f else 0f) + (heat / 100f) * 1.4f
            water = (water - dt * waterDrain).coerceAtLeast(0f)
        }

        if (water <= 0f) {
            triggerDeath("CLAIMED BY DEHYDRATION")
            return
        }

        // Node respawn & proximity prompt
        var nearby: WorldGen.WorldNode? = null
        var bestDist = 4.6f
        for (n in nodes) {
            if (!n.active) {
                n.respawnTimer -= dt
                if (n.respawnTimer <= 0f) n.active = true
                continue
            }
            if (n.type == WorldGen.NodeType.SHELTER) continue
            val d = absDist(playerX - n.x, playerZ - n.z)
            if (d < bestDist) {
                bestDist = d
                nearby = n
            }
        }

        val prompt = when (nearby?.type) {
            WorldGen.NodeType.SPICE -> "TAP [USE] TO HARVEST MELANGE SPICE (+25)"
            WorldGen.NodeType.DEW -> "TAP [USE] TO COLLECT DEW (+45% WATER)"
            WorldGen.NodeType.SALVAGE -> "TAP [USE] TO SCAVENGE SALVAGE (+1)"
            else -> ""
        }

        if (pendingHarvest) {
            pendingHarvest = false
            if (nearby != null) {
                nearby.active = false
                nearby.respawnTimer = 45f
                when (nearby.type) {
                    WorldGen.NodeType.SPICE -> {
                        spice += 25
                        if (spice > bestSpice) {
                            bestSpice = spice
                            onSaveBest(bestSpice)
                        }
                        wormThreat = (wormThreat + 0.22f).coerceAtMost(1f)
                        showToast("HARVESTED +25 SPICE MELANGE!")
                    }
                    WorldGen.NodeType.DEW -> {
                        water = (water + 45f).coerceAtMost(100f)
                        heat = (heat - 20f).coerceAtLeast(0f)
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
                nodes.add(WorldNodeShelter(playerX, playerZ))
                nodesSnapshot = nodes.toList()
                showToast("DESERT STILLTENT DEPLOYED (SAFE SHADE & WATER)")
            } else {
                showToast("NEED 3 SALVAGE TO BUILD STILLTENT ($salvage/3)")
            }
        }

        // Shai-Hulud Sandworm Vibration & Hunt Logic
        if (!wormActive) {
            if (onRock) {
                wormThreat = (wormThreat - dt * 0.24f).coerceAtLeast(0f)
            } else {
                val vibration = when {
                    !grounded -> 0.02f // Suspensor gliding makes less rhythmic footstep noise
                    sprinting -> 0.165f
                    moveSpeedNorm > 0.15f -> 0.072f
                    else -> -0.04f
                }
                wormThreat = (wormThreat + vibration * dt).coerceIn(0f, 1f)
                if (wormThreat >= 0.99f) {
                    spawnWorm()
                }
            }
        } else {
            wormTimer -= dt
            val toPX = playerX - wormX
            val toPZ = playerZ - wormZ
            val dist = hypot(toPX, toPZ).coerceAtLeast(0.01f)
            // Worm turns smoothly toward player unless player escaped to rock
            val desiredX = toPX / dist
            val desiredZ = toPZ / dist
            val turnRate = if (onRock) 0.15f else 1.8f
            wormDirX += (desiredX - wormDirX) * (dt * turnRate).coerceAtMost(1f)
            wormDirZ += (desiredZ - wormDirZ) * (dt * turnRate).coerceAtMost(1f)
            val dLen = hypot(wormDirX, wormDirZ).coerceAtLeast(1e-4f)
            wormDirX /= dLen
            wormDirZ /= dLen

            val wormSpeed = 14.2f
            wormX += wormDirX * wormSpeed * dt
            wormZ += wormDirZ * wormSpeed * dt

            // Stop worm from entering deep bedrock
            if (WorldGen.rockFactor(wormX, wormZ) > 0.65f || wormTimer <= 0f) {
                wormActive = false
                wormThreat = 0.25f
                showToast("SHAI-HULUD SUBMERGED INTO THE DEEP DESERT")
            } else if (!onRock && dist < 3.6f && (playerY - groundY) < 4.5f) {
                triggerDeath("DEVOURING BY SHAI-HULUD")
                return
            }
            if (dist < 28f) shakeTime = max(shakeTime, 0.25f)
        }

        if (shakeTime > 0f) shakeTime = max(0f, shakeTime - dt)
        publishHud(prompt, onRock, inShade)
    }

    private fun WorldNodeShelter(x: Float, z: Float) =
        WorldGen.WorldNode(WorldGen.NodeType.SHELTER, x, z, true, 0f)

    private fun spawnWorm() {
        wormActive = true
        wormTimer = 14f
        val angle = camYaw + (Random.nextFloat() - 0.5f) * 1.6f
        wormX = playerX + sin(angle) * 44f
        wormZ = playerZ - cos(angle) * 44f
        val dx = playerX - wormX
        val dz = playerZ - wormZ
        val len = hypot(dx, dz).coerceAtLeast(1f)
        wormDirX = dx / len
        wormDirZ = dz / len
        shakeTime = 1.6f
        showToast("!! SHAI-HULUD BREACHING — REACH ROCK !!", 3.5f)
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
            nearbyPrompt = prompt,
            toastText = toastText
        )
    }

    private fun updateTerrainIfNeeded() {
        val sx = floor(playerX / cellSize).toInt()
        val sz = floor(playerZ / cellSize).toInt()
        if (sx == lastSnapX && sz == lastSnapZ) return
        lastSnapX = sx
        lastSnapZ = sz

        val originX = (sx - gridN / 2) * cellSize
        val originZ = (sz - gridN / 2) * cellSize
        val norm = FloatArray(3)
        var idx = 0

        for (iz in 0 until gridN) {
            val wz = originZ + iz * cellSize
            for (ix in 0 until gridN) {
                val wx = originX + ix * cellSize
                val wy = WorldGen.getHeight(wx, wz)
                val rock = WorldGen.rockFactor(wx, wz)
                WorldGen.getNormal(wx, wz, norm)

                // Golden Arrakis sand blending cleanly into dark weathered desert sandstone
                val elevT = ((wy + 4f) / 10f).coerceIn(0f, 1f)
                val sr = 0.78f + elevT * 0.16f
                val sg = 0.51f + elevT * 0.18f
                val sb = 0.25f + elevT * 0.12f

                val rr = 0.36f + elevT * 0.08f
                val rg = 0.27f + elevT * 0.07f
                val rb = 0.19f + elevT * 0.05f

                val r = sr * (1f - rock) + rr * rock
                val g = sg * (1f - rock) + rg * rock
                val b = sb * (1f - rock) + rb * rock

                terrainFloats[idx++] = wx
                terrainFloats[idx++] = wy
                terrainFloats[idx++] = wz
                terrainFloats[idx++] = norm[0]
                terrainFloats[idx++] = norm[1]
                terrainFloats[idx++] = norm[2]
                terrainFloats[idx++] = r
                terrainFloats[idx++] = g
                terrainFloats[idx++] = b
                terrainFloats[idx++] = rock // 0 = sand (ripples), 1 = rock (strata)
            }
        }

        terrainVBuf.position(0)
        terrainVBuf.put(terrainFloats)
        terrainVBuf.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, terrainVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, terrainFloats.size * 4, terrainVBuf)
    }

    private fun renderScene() {
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)

        // Third-person over-the-shoulder orbit camera
        val fwdX = sin(camYaw)
        val fwdZ = -cos(camYaw)
        val rightX = cos(camYaw)
        val rightZ = sin(camYaw)

        val shakeX = if (shakeTime > 0f) (Random.nextFloat() - 0.5f) * 0.35f * shakeTime else 0f
        val shakeY = if (shakeTime > 0f) (Random.nextFloat() - 0.5f) * 0.35f * shakeTime else 0f

        val camDist = 6.6f
        val shoulder = 0.75f
        val camX = playerX - fwdX * camDist * cos(camPitch) + rightX * shoulder + shakeX
        val camZ = playerZ - fwdZ * camDist * cos(camPitch) + rightZ * shoulder
        val desiredCamY = playerY + 2.0f + sin(camPitch) * camDist + shakeY
        val terrainUnderCam = WorldGen.getHeight(camX, camZ) + 1.0f
        val camY = max(desiredCamY, terrainUnderCam)

        val lookX = playerX + fwdX * 8f + rightX * 0.5f
        val lookY = playerY + 1.6f - sin(camPitch) * 2.2f
        val lookZ = playerZ + fwdZ * 8f + rightZ * 0.5f

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Compute exact camera basis for true-3D procedural sky dome
        var fx = lookX - camX; var fy = lookY - camY; var fz = lookZ - camZ
        val fLen = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-5f)
        fx /= fLen; fy /= fLen; fz /= fLen
        var rx = -fz; var ry = 0f; var rz = fx
        val rLen = sqrt(rx * rx + rz * rz).coerceAtLeast(1e-5f)
        rx /= rLen; rz /= rLen
        val ux = ry * fz - rz * fy
        val uy = rz * fx - rx * fz
        val uz = rx * fy - ry * fx

        // 1. Render Procedural Arrakis Sky Dome (Sun + Corona + Desert Haze)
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
        GLES30.glUniform1f(uTime, elapsed)

        // 2a. Smooth Rippled Desert Terrain
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
        bindVertexAttribs(terrainVbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, terrainIbo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, terrainIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        // 2b. Basalt Rock Crags & Landmarks on Rock Islands
        for (c in WorldGen.crags) {
            if (absDist(c.x - playerX, c.z - playerZ) > 135f) continue
            val cy = WorldGen.getHeight(c.x, c.z) - 1.2f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, c.x, cy, c.z)
            Matrix.rotateM(modelMatrix, 0, c.rotY, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, c.radius, c.height, c.radius)
            drawMesh(cragMesh)
        }

        // 2c. World Nodes (Spice Blows, Dew Plants, Salvage, Deployed Stilltents)
        for (n in nodes) {
            if (!n.active) continue
            if (absDist(n.x - playerX, n.z - playerZ) > 125f) continue
            val ny = WorldGen.getHeight(n.x, n.z)
            when (n.type) {
                WorldGen.NodeType.SPICE -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny + 0.15f, n.z)
                    drawMesh(spiceMoundMesh)

                    val pulse = 0.9f + sin(elapsed * 3.5f + n.x) * 0.22f
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny + 1.8f + sin(elapsed * 2.5f) * 0.35f, n.z)
                    Matrix.rotateM(modelMatrix, 0, elapsed * 55f, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, pulse, 1.35f * pulse, pulse)
                    drawMesh(spicePlumeMesh)
                }
                WorldGen.NodeType.DEW -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny, n.z)
                    drawMesh(dewLeafMesh)
                    Matrix.translateM(modelMatrix, 0, 0f, 0.72f, 0f)
                    Matrix.rotateM(modelMatrix, 0, elapsed * 45f, 0f, 1f, 0f)
                    drawMesh(dewBulbMesh)
                }
                WorldGen.NodeType.SALVAGE -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny + 0.45f, n.z)
                    Matrix.rotateM(modelMatrix, 0, n.x * 7f, 0f, 1f, 0f)
                    Matrix.rotateM(modelMatrix, 0, 14f, 0f, 0f, 1f)
                    drawMesh(salvageMesh)
                }
                WorldGen.NodeType.SHELTER -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny - 0.1f, n.z)
                    drawMesh(shelterMesh)
                }
            }
        }

        // 2d. Playable Stillsuit Survivor Character
        renderCharacter()

        // 2e. Shai-Hulud Sandworm (16 undulating segments + gaping toothed maw)
        if (wormActive) {
            val wormYaw = atan2(-wormDirX, -wormDirZ) * (180f / PI.toFloat())
            for (seg in 0 until 16) {
                val distBack = seg * 2.3f
                val sway = sin(elapsed * 5.2f - seg * 0.55f) * 1.4f
                val perpX = -wormDirZ
                val perpZ = wormDirX
                val sx = wormX - wormDirX * distBack + perpX * sway
                val sz = wormZ - wormDirZ * distBack + perpZ * sway
                val arch = sin((seg / 15f) * PI.toFloat()) * 4.4f - 0.6f
                val sy = WorldGen.getHeight(sx, sz) + arch + 1.8f

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, sx, sy, sz)
                Matrix.rotateM(modelMatrix, 0, wormYaw, 0f, 1f, 0f)
                val taper = 1.15f - (seg / 20f) * 0.45f
                Matrix.scaleM(modelMatrix, 0, taper, taper, taper)
                drawMesh(if (seg == 0) wormHeadMesh else wormSegMesh)
            }
        }

        // 2f. Wind-swept desert dust motes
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

        // Ground shadow
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, playerX, groundY + 0.08f, playerZ)
        val shScale = (1f - heightAbove * 0.08f).coerceIn(0.35f, 1f)
        Matrix.scaleM(modelMatrix, 0, shScale, 1f, shScale)
        drawMesh(shadowMesh)

        val bob = if (grounded) sin(walkCycle * 2f) * 0.06f * moveSpeedNorm else 0f
        val swing = if (grounded) sin(walkCycle) * 34f * moveSpeedNorm else 18f
        val lean = moveSpeedNorm * 10f

        fun beginPart(ox: Float, oy: Float, oz: Float, rx: Float = 0f, sx: Float = 1f, sy: Float = 1f, sz: Float = 1f) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, playerX, playerY + bob, playerZ)
            Matrix.rotateM(modelMatrix, 0, charYawDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, -lean, 1f, 0f, 0f)
            Matrix.translateM(modelMatrix, 0, ox, oy, oz)
            if (rx != 0f) Matrix.rotateM(modelMatrix, 0, rx, 1f, 0f, 0f)
            Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        }

        // Torso (Stillsuit chestplate)
        beginPart(0f, 1.24f, 0f, 0f, 0.52f, 0.68f, 0.30f)
        drawMesh(boxCharDark)

        // Head + Desert Hood + Fremen Blue Eyes
        beginPart(0f, 1.76f, 0f)
        drawMesh(headMesh)

        // Stillsuit Water Reclaimer Backpack
        beginPart(0f, 1.28f, 0.24f)
        drawMesh(packMesh)

        // Flowing Fremen Desert Scarf / Cloak
        val capeFlutter = 14f + moveSpeedNorm * 28f + sin(elapsed * 7f) * 7f
        beginPart(0f, 1.54f, 0.18f, capeFlutter)
        drawMesh(capeMesh)

        // Arms
        beginPart(-0.34f, 1.38f, 0f, swing, 0.16f, 0.62f, 0.16f)
        drawMesh(boxCharTan)
        beginPart(0.34f, 1.38f, 0f, -swing, 0.16f, 0.62f, 0.16f)
        drawMesh(boxCharTan)

        // Legs
        beginPart(-0.14f, 0.48f, 0f, -swing, 0.19f, 0.88f, 0.21f)
        drawMesh(boxCharDark)
        beginPart(0.14f, 0.48f, 0f, swing, 0.19f, 0.88f, 0.21f)
        drawMesh(boxCharDark)

        // Holtzman Suspensor Belt blue energy flare while gliding/jumping
        if (!grounded && inGlideHeld) {
            beginPart(0f, 0.95f, 0.26f)
            Matrix.rotateM(modelMatrix, 0, elapsed * 360f, 0f, 1f, 0f)
            drawMesh(suspensorGlowMesh)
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

    private fun absDist(dx: Float, dz: Float) = hypot(dx, dz)

    // ---- Procedural 3D Geometry Builders (10 floats per vertex) ----

    private fun createMesh(data: FloatArray): Mesh {
        val buf = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(data)
        buf.position(0)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buf, GLES30.GL_STATIC_DRAW)
        return Mesh(ids[0], data.size / 10)
    }

    private fun buildBox(w: Float, h: Float, d: Float, r: Float, g: Float, b: Float, mat: Float): FloatArray {
        val out = ArrayList<Float>()
        val x = w * 0.5f; val y = h * 0.5f; val z = d * 0.5f
        addQuad(out, -x, -y, z, x, -y, z, x, y, z, -x, y, z, r, g, b, mat)
        addQuad(out, x, -y, -z, -x, -y, -z, -x, y, -z, x, y, -z, r, g, b, mat)
        addQuad(out, -x, -y, -z, -x, -y, z, -x, y, z, -x, y, -z, r * 0.9f, g * 0.9f, b * 0.9f, mat)
        addQuad(out, x, -y, z, x, -y, -z, x, y, -z, x, y, z, r * 0.9f, g * 0.9f, b * 0.9f, mat)
        addQuad(out, -x, y, z, x, y, z, x, y, -z, -x, y, -z, r * 1.1f, g * 1.1f, b * 1.1f, mat)
        addQuad(out, -x, -y, -z, x, -y, -z, x, -y, z, -x, -y, z, r * 0.7f, g * 0.7f, b * 0.7f, mat)
        return out.toFloatArray()
    }

    private fun buildStillsuitHead(): FloatArray {
        val out = ArrayList<Float>()
        // Hooded head block
        for (f in buildBox(0.36f, 0.38f, 0.38f, 0.42f, 0.34f, 0.24f, 2f)) out.add(f)
        // Glowing blue Fremen eyes / desert goggles facing -Z
        addQuad(out, -0.11f, -0.02f, -0.20f, 0.11f, -0.02f, -0.20f, 0.11f, 0.05f, -0.20f, -0.11f, 0.05f, -0.20f, 0.25f, 0.85f, 1.0f, 3f)
        return out.toFloatArray()
    }

    private fun buildCape(): FloatArray {
        val out = ArrayList<Float>()
        addQuad(out, -0.26f, 0f, 0f, 0.26f, 0f, 0f, 0.36f, -1.05f, 0.22f, -0.36f, -1.05f, 0.22f, 0.56f, 0.44f, 0.30f, 2f)
        return out.toFloatArray()
    }

    private fun buildBasaltCrag(): FloatArray {
        val out = ArrayList<Float>()
        val sides = 7
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / sides) * 2f * PI.toFloat()
            val r0 = 1.0f + (i % 2) * 0.18f
            val r1 = 1.0f + ((i + 1) % 2) * 0.18f
            val x0 = cos(a0) * r0; val z0 = sin(a0) * r0
            val x1 = cos(a1) * r1; val z1 = sin(a1) * r1
            val tx0 = cos(a0 + 0.18f) * 0.48f; val tz0 = sin(a0 + 0.18f) * 0.48f
            val tx1 = cos(a1 + 0.18f) * 0.48f; val tz1 = sin(a1 + 0.18f) * 0.48f
            addQuad(out, x0, 0f, z0, x1, 0f, z1, tx1, 0.85f, tz1, tx0, 0.85f, tz0, 0.38f, 0.27f, 0.18f, 1f)
            addTri(out, 0f, 1.05f, 0f, tx0, 0.85f, tz0, tx1, 0.85f, tz1, 0.44f, 0.32f, 0.22f, 1f)
        }
        return out.toFloatArray()
    }

    private fun buildDewPlant(): FloatArray {
        val out = ArrayList<Float>()
        for (i in 0 until 5) {
            val a = i * (2f * PI.toFloat() / 5f)
            val dx = cos(a); val dz = sin(a)
            val px = -dz * 0.18f; val pz = dx * 0.18f
            addTri(out, px, 0.1f, pz, -px, 0.1f, -pz, dx * 0.95f, 0.9f, dz * 0.95f, 0.22f, 0.42f, 0.25f, 2f)
        }
        return out.toFloatArray()
    }

    private fun buildSalvageWreck(): FloatArray {
        val out = ArrayList<Float>()
        for (f in buildBox(1.7f, 0.85f, 1.2f, 0.48f, 0.42f, 0.34f, 2f)) out.add(f)
        // Amber beacon strip on top
        addQuad(out, -0.3f, 0.45f, -0.3f, 0.3f, 0.45f, -0.3f, 0.3f, 0.45f, 0.3f, -0.3f, 0.45f, 0.3f, 1.0f, 0.78f, 0.22f, 3f)
        return out.toFloatArray()
    }

    private fun buildStilltent(): FloatArray {
        val out = ArrayList<Float>()
        val sides = 6
        val rad = 2.6f
        val h = 2.3f
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / sides) * 2f * PI.toFloat()
            val x0 = cos(a0) * rad; val z0 = sin(a0) * rad
            val x1 = cos(a1) * rad; val z1 = sin(a1) * rad
            val shade = if (i % 2 == 0) 1f else 0.88f
            addTri(out, 0f, h, 0f, x0, 0f, z0, x1, 0f, z1, 0.74f * shade, 0.62f * shade, 0.44f * shade, 2f)
        }
        // Green safe-zone beacon crystal at apex
        for (f in buildOctahedronOffset(0f, h + 0.35f, 0f, 0.26f, 0.36f, 0.32f, 1.0f, 0.58f, 3f)) out.add(f)
        return out.toFloatArray()
    }

    private fun buildWormSegment(): FloatArray {
        val out = ArrayList<Float>()
        val sides = 12
        val r = 2.6f
        val half = 1.45f
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / sides) * 2f * PI.toFloat()
            val x0 = cos(a0) * r; val y0 = sin(a0) * r
            val x1 = cos(a1) * r; val y1 = sin(a1) * r
            val rib = if (i % 2 == 0) 1f else 0.82f
            addQuad(out, x0, y0, -half, x1, y1, -half, x1, y1, half, x0, y0, half, 0.42f * rib, 0.29f * rib, 0.19f * rib, 1f)
        }
        return out.toFloatArray()
    }

    private fun buildWormMaw(): FloatArray {
        val out = ArrayList<Float>()
        for (f in buildWormSegment()) out.add(f)
        val sides = 12
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / sides) * 2f * PI.toFloat()
            val am = (a0 + a1) * 0.5f
            val x0 = cos(a0) * 2.5f; val y0 = sin(a0) * 2.5f
            val x1 = cos(a1) * 2.5f; val y1 = sin(a1) * 2.5f
            // Dark throat facing -Z (direction of travel)
            addTri(out, 0f, 0f, -0.4f, x0, y0, -1.5f, x1, y1, -1.5f, 0.08f, 0.03f, 0.02f, 2f)
            // Pale crysknife teeth
            addTri(out, x0, y0, -1.52f, x1, y1, -1.52f, cos(am) * 1.1f, sin(am) * 1.1f, -1.72f, 0.95f, 0.90f, 0.78f, 2f)
        }
        return out.toFloatArray()
    }

    private fun buildOctahedron(rad: Float, h: Float, r: Float, g: Float, b: Float, mat: Float): FloatArray =
        buildOctahedronOffset(0f, 0f, 0f, rad, h, r, g, b, mat)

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

    private fun buildDisc(rad: Float, sides: Int, r: Float, g: Float, b: Float, mat: Float): FloatArray {
        val out = ArrayList<Float>()
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / sides) * 2f * PI.toFloat()
            addTri(out, 0f, 0f, 0f, cos(a0) * rad, 0f, sin(a0) * rad, cos(a1) * rad, 0f, sin(a1) * rad, r, g, b, mat)
        }
        return out.toFloatArray()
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

    // Arrakis atmospheric gradient: dusty golden horizon -> burnt amber -> deep arid blue zenith
    vec3 horizonCol = vec3(0.92, 0.65, 0.39);
    vec3 midCol     = vec3(0.76, 0.48, 0.29);
    vec3 zenithCol  = vec3(0.26, 0.30, 0.42);

    vec3 sky = mix(horizonCol, midCol, smoothstep(0.0, 0.28, h));
    sky = mix(sky, zenithCol, smoothstep(0.20, 0.85, h));

    // Blazing Arrakis Sun + Atmospheric Corona
    vec3 L = normalize(uSunDir);
    float sunDot = max(dot(dir, L), 0.0);
    float sunDisc = smoothstep(0.9965, 0.9985, sunDot);
    float sunHalo = pow(sunDot, 16.0) * 0.45 + pow(sunDot, 140.0) * 0.85;
    sky += vec3(1.0, 0.86, 0.56) * sunHalo + vec3(1.0, 0.96, 0.82) * sunDisc;

    // Warm dust band hugging the horizon
    float dustBand = exp(-abs(dir.y) * 9.0) * 0.25;
    sky = mix(sky, vec3(0.94, 0.68, 0.42), dustBand);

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
uniform float uTime;

out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

void main() {
    vec3 N = normalize(vNormal);
    vec3 L = normalize(uSunDir);
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 baseCol = vColor;

    // Emissive material (Spice plumes, Dew bulbs, Fremen eyes, Suspensor flare)
    if (vMat > 2.5) {
        float distE = length(uCamPos - vWorldPos);
        float fogE = clamp((distE - 55.0) / 115.0, 0.0, 0.65);
        vec3 colE = mix(baseCol * 1.35, vec3(0.92, 0.65, 0.39), fogE);
        fragColor = vec4(colE, 1.0);
        return;
    }

    float specStrength = 0.16;
    float specPower = 24.0;

    if (vMat < 0.99) {
        // Procedural wind-blown desert sand ripples + fine sand sparkle
        float sandMask = 1.0 - clamp(vMat, 0.0, 1.0);
        float ripplePhase = vWorldPos.x * 2.8 + vWorldPos.z * 1.7 + sin(vWorldPos.z * 0.35) * 2.2;
        float ripple = sin(ripplePhase);
        float ripple2 = sin(vWorldPos.x * 6.5 - vWorldPos.z * 2.4) * 0.35;
        N = normalize(N + vec3(ripple * 0.085, 0.0, ripple2 * 0.06) * sandMask);

        // Subtle wind-swept tone variation
        baseCol *= (1.0 + ripple * 0.032 * sandMask);

        // Micro sand-grain glint under sunlight
        float grain = hash21(floor(vWorldPos.xz * 7.5));
        specStrength = mix(0.08, 0.28 + grain * 0.25, sandMask);
        specPower = 38.0;
    }

    if (vMat > 0.15 && vMat < 1.5) {
        // Weathered sandstone & basalt sedimentary strata
        float rockMask = clamp(vMat, 0.0, 1.0);
        float strata = sin(vWorldPos.y * 5.2 + sin(vWorldPos.x * 0.4 + vWorldPos.z * 0.4) * 1.4);
        float grit = hash21(floor(vWorldPos.xz * 3.0)) * 0.12 - 0.06;
        baseCol *= mix(1.0, 0.92 + strata * 0.10 + grit, rockMask);
    }

    // Lighting: Sun key + Warm desert sand bounce + Sky ambient + Rim light
    float ndl = max(dot(N, L), 0.0);
    float skyFill = max(N.y * 0.5 + 0.5, 0.0);
    float sandBounce = max(-N.y * 0.5 + 0.5, 0.0);

    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), specPower) * specStrength * ndl;
    float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0) * (vMat > 1.5 ? 0.32 : 0.10);

    vec3 ambient = vec3(0.32, 0.28, 0.34) * skyFill + vec3(0.42, 0.25, 0.13) * sandBounce;
    vec3 direct = vec3(1.05, 0.88, 0.66) * ndl;
    vec3 lit = baseCol * (ambient * 0.62 + direct * 0.88) + vec3(1.0, 0.88, 0.64) * (spec + rim);

    // Distance atmospheric perspective blending seamlessly into the Arrakis horizon
    float dist = length(uCamPos - vWorldPos);
    float fog = clamp((dist - 28.0) / 108.0, 0.0, 1.0);
    fog = fog * fog;
    vec3 fogColor = vec3(0.92, 0.65, 0.39);
    vec3 finalCol = mix(lit, fogColor, fog);

    fragColor = vec4(finalCol, 1.0);
}
"""
    }
}
EOF

echo "v2 Arrakis: Awakening upgrade complete!"
