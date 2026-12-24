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
