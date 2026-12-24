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
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        color = Color.argb(190, 0, 0, 0)
    }
    private val wavePath = Path()
    private val rectF = RectF()
    private var uiTime = 0f

    private fun drawTextCrisp(canvas: Canvas, text: String, x: Float, y: Float) {
        shadowPaint.textSize = textPaint.textSize
        shadowPaint.textAlign = textPaint.textAlign
        canvas.drawText(text, x + 2f, y + 2f, shadowPaint)
        canvas.drawText(text, x, y, textPaint)
    }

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
                invalidate()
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
                invalidate()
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
        uiTime += 0.10f
        val state = renderer.hudState
        val w = width.toFloat()
        val h = height.toFloat()
        val u = min(w, h)

        if (!state.started) {
            drawTitleOverlay(canvas, w, h, u)
            postInvalidateDelayed(50L)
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
            drawTextCrisp(canvas, state.toastText, w * 0.5f, h * 0.78f)
        } else if (state.nearbyPrompt.isNotEmpty()) {
            textPaint.color = Color.rgb(125, 240, 255)
            textPaint.textSize = u * 0.034f
            textPaint.textAlign = Paint.Align.CENTER
            drawTextCrisp(canvas, state.nearbyPrompt, w * 0.5f, h * 0.78f)
        }

        if (state.dead) {
            fillPaint.color = Color.argb(175, 30, 10, 4)
            canvas.drawRect(0f, 0f, w, h, fillPaint)
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.color = Color.rgb(255, 195, 120)
            textPaint.textSize = u * 0.072f
            drawTextCrisp(canvas, state.deathReason, w * 0.5f, h * 0.38f)

            textPaint.color = Color.rgb(245, 228, 195)
            textPaint.textSize = u * 0.038f
            drawTextCrisp(canvas, "SPICE HARVESTED: ${state.spice}    BEST: ${state.bestSpice}", w * 0.5f, h * 0.52f)

            textPaint.color = Color.rgb(125, 230, 255)
            textPaint.textSize = u * 0.042f
            drawTextCrisp(canvas, "[ TAP ANYWHERE TO RESPAWN ON HAGGA BASIN ]", w * 0.5f, h * 0.66f)
        }

        // 30Hz HUD refresh keeps Skia/HWUI light while OpenGL runs unlocked at 60 FPS
        postInvalidateDelayed(33L)
    }

    private fun drawTitleOverlay(canvas: Canvas, w: Float, h: Float, u: Float) {
        fillPaint.color = Color.argb(120, 26, 13, 6)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = Color.rgb(255, 215, 145)
        textPaint.textSize = u * 0.095f
        drawTextCrisp(canvas, "ARRAKIS : AWAKENING", w * 0.5f, h * 0.30f)

        textPaint.color = Color.rgb(238, 218, 188)
        textPaint.textSize = u * 0.033f
        drawTextCrisp(canvas, "1.7 KM OPEN DESERT  •  MESAS, ARCHES & WINDTRAP RUINS", w * 0.5f, h * 0.44f)
        drawTextCrisp(canvas, "LEFT THUMB: MOVE  |  RIGHT DRAG: CAMERA  |  HOLD GLIDE: SUSPENSOR BELT", w * 0.5f, h * 0.53f)
        drawTextCrisp(canvas, "CROSS OPEN SAND FOR SPICE BLOWS  •  SCAVENGE WRECKS TO BUILD STILLTENTS", w * 0.5f, h * 0.61f)

        textPaint.color = Color.rgb(120, 235, 255)
        textPaint.textSize = u * 0.048f
        drawTextCrisp(canvas, "[ TAP TO ENTER ARRAKIS ]", w * 0.5f, h * 0.78f)
    }

    private fun drawVitalsPanel(canvas: Canvas, u: Float, state: DuneRenderer.HudState) {
        val x0 = u * 0.038f
        var y = u * 0.056f
        val barW = u * 0.34f
        val barH = u * 0.021f

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = u * 0.024f

        textPaint.color = Color.rgb(135, 228, 255)
        drawTextCrisp(canvas, "WATER ${state.water.toInt()}%", x0, y)
        y += u * 0.008f
        drawBar(canvas, x0, y, barW, barH, state.water / 100f, if (state.water < 25f) Color.rgb(255, 85, 70) else Color.rgb(55, 195, 245))
        y += barH + u * 0.032f

        textPaint.color = if (state.inShade) Color.rgb(145, 245, 175) else Color.rgb(255, 195, 105)
        drawTextCrisp(canvas, if (state.inShade) "SHADED" else "SUN HEAT ${state.heat.toInt()}%", x0, y)
        y += u * 0.008f
        drawBar(canvas, x0, y, barW, barH, state.heat / 100f, Color.rgb(255, 145, 45))
        y += barH + u * 0.032f

        textPaint.color = Color.rgb(155, 225, 255)
        drawTextCrisp(canvas, "SUSPENSOR ${state.suspensor.toInt()}%", x0, y)
        y += u * 0.008f
        drawBar(canvas, x0, y, barW, barH * 0.85f, state.suspensor / 100f, Color.rgb(110, 215, 255))
        y += barH + u * 0.038f

        textPaint.textSize = u * 0.028f
        textPaint.color = Color.rgb(228, 145, 255)
        drawTextCrisp(canvas, "SPICE ${state.spice}", x0, y)
        textPaint.color = Color.rgb(255, 215, 130)
        drawTextCrisp(canvas, "SALVAGE ${state.salvage}/3", x0 + u * 0.21f, y)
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
                textPaint.color = if (label == "N") Color.rgb(255, 200, 110) else Color.argb(210, 235, 215, 185)
                drawTextCrisp(canvas, label, px, compY)
            }
        }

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
        val steps = 28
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

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = u * 0.023f
        val status = when {
            state.wormActive -> "!! SHAI-HULUD HUNTING - REACH ROCK !!"
            state.wormThreat > 0.55f -> "${state.regionName} • WORM SIGN RISING"
            state.onRock -> "${state.regionName} • SAFE ROCK"
            else -> "${state.regionName} • OPEN SAND"
        }
        textPaint.color = strokePaint.color
        drawTextCrisp(canvas, status, cx, topY + boxH + u * 0.028f)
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

        fillPaint.color = Color.argb(135, 172, 145, 112)
        for (isl in WorldGen.islands) {
            val pt = toRadar(isl.x, isl.z) ?: continue
            val rr = (isl.radius / range) * r
            canvas.drawCircle(pt.first, pt.second, rr.coerceAtLeast(3.2f), fillPaint)
        }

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

        if (state.wormActive) {
            val pt = toRadar(state.wormX, state.wormZ)
            if (pt != null) {
                fillPaint.color = Color.rgb(255, 45, 35)
                canvas.drawCircle(pt.first, pt.second, 6.5f, fillPaint)
            }
        }

        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 4f, fillPaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = u * 0.020f
        textPaint.color = Color.argb(210, 235, 205, 165)
        drawTextCrisp(canvas, "${state.playerX.toInt()}E  ${(-state.playerZ).toInt()}N  •  ${state.fps} FPS", cx, cy + r + u * 0.026f)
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
        drawTextCrisp(canvas, label, btn.cx, btn.cy + u * 0.01f)
    }
}
