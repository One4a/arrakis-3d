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
    private var craftMenuOpen = false

    private data class TouchBtn(var cx: Float = 0f, var cy: Float = 0f, var r: Float = 60f)
    private val btnPrimary = TouchBtn() // GLIDE on foot | THRUST in Ornithopter
    private val btnUse = TouchBtn()     // USE / BOARD on foot | EXIT in Ornithopter
    private val btnAttack = TouchBtn()  // ATK on foot | VULTURE in Ornithopter
    private val btnShield = TouchBtn()  // SHLD toggle on foot
    private val btnSprint = TouchBtn()  // SPRINT toggle on foot
    private val btnCraftRect = RectF()
    private val craftItemRects = Array(5) { RectF() }
    private val craftCloseRect = RectF()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        color = Color.argb(195, 0, 0, 0)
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
        val u = min(w, h).toFloat()
        val rMain = u * 0.105f
        val rMed = u * 0.080f
        val rSmall = u * 0.068f
        val pad = u * 0.048f

        btnPrimary.apply { r = rMain; cx = w - pad - rMain; cy = h - pad - rMain }
        btnUse.apply { r = rMed; cx = btnPrimary.cx - rMain * 2.05f; cy = h - pad - rMed * 1.05f }
        btnAttack.apply { r = rMed; cx = btnPrimary.cx - rMain * 1.65f; cy = btnPrimary.cy - rMain * 1.65f }
        btnShield.apply { r = rSmall; cx = w - pad - rSmall * 1.05f; cy = btnPrimary.cy - rMain * 2.15f }
        btnSprint.apply { r = rSmall; cx = btnUse.cx - rMed * 1.85f; cy = btnUse.cy - rMed * 0.95f }

        btnCraftRect.set(u * 0.036f, u * 0.305f, u * 0.30f, u * 0.378f)

        // Craft panel layout
        val panelW = u * 1.08f
        val panelH = u * 0.78f
        val px0 = (w - panelW) * 0.5f
        val py0 = (h - panelH) * 0.5f
        val itemH = u * 0.108f
        val gap = u * 0.018f
        for (i in 0 until 5) {
            val iy = py0 + u * 0.125f + i * (itemH + gap)
            craftItemRects[i].set(px0 + u * 0.04f, iy, px0 + panelW - u * 0.04f, iy + itemH)
        }
        craftCloseRect.set(px0 + panelW - u * 0.22f, py0 + u * 0.025f, px0 + panelW - u * 0.035f, py0 + u * 0.095f)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val state = renderer.hudState

        if (!state.started || state.dead) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                sprintToggle = false
                craftMenuOpen = false
                renderer.setInput(0f, 0f, false, false)
                renderer.startOrRespawn()
                invalidate()
            }
            return true
        }

        val action = event.actionMasked
        val idx = event.actionIndex
        val pid = event.getPointerId(idx)

        if (craftMenuOpen) {
            if (action == MotionEvent.ACTION_DOWN) {
                val x = event.getX(idx)
                val y = event.getY(idx)
                if (craftCloseRect.contains(x, y)) {
                    craftMenuOpen = false
                    invalidate()
                    return true
                }
                var hitItem = false
                for (i in 0 until 5) {
                    if (craftItemRects[i].contains(x, y)) {
                        renderer.requestCraft(i)
                        craftMenuOpen = false
                        hitItem = true
                        break
                    }
                }
                if (!hitItem) craftMenuOpen = false
                invalidate()
            }
            return true
        }

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = event.getX(idx)
                val y = event.getY(idx)
                when {
                    btnCraftRect.contains(x, y) -> {
                        craftMenuOpen = true
                        joyPointerId = -1
                        lookPointerId = -1
                        glidePointerId = -1
                        renderer.setInput(0f, 0f, sprintToggle, false)
                    }
                    hit(btnPrimary, x, y) -> {
                        glidePointerId = pid
                        renderer.triggerJumpOrGlide(true)
                    }
                    hit(btnUse, x, y) -> renderer.requestHarvestOrBoard()
                    hit(btnAttack, x, y) -> {
                        if (state.inOrni) renderer.requestVultureToggle() else renderer.requestAttack()
                    }
                    !state.inOrni && hit(btnShield, x, y) -> renderer.requestShieldToggle()
                    !state.inOrni && hit(btnSprint, x, y) -> {
                        sprintToggle = !sprintToggle
                        syncMove()
                    }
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

        if (state.inOrni) {
            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.textSize = u * 0.028f
            textPaint.color = Color.rgb(120, 235, 255)
            val mode = if (state.orniVulture) "VULTURE GLIDE" else "WING THRUST"
            drawTextCrisp(canvas, "ALT ${state.orniAlt.toInt()}m  •  ${state.orniSpeedKmh} KM/H  •  $mode", w - u * 0.04f, h * 0.44f)
        }

        if (state.stormWarning) {
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.textSize = u * 0.032f
            textPaint.color = Color.rgb(255, 165, 65)
            drawTextCrisp(canvas, "!! CORIOLIS SANDSTORM APPROACHING — SEEK SHELTER !!", w * 0.5f, h * 0.25f)
        }

        if (state.toastText.isNotEmpty()) {
            textPaint.color = Color.rgb(255, 232, 175)
            textPaint.textSize = u * 0.032f
            textPaint.textAlign = Paint.Align.CENTER
            drawTextCrisp(canvas, state.toastText, w * 0.5f, h * 0.77f)
        } else if (state.nearbyPrompt.isNotEmpty()) {
            textPaint.color = Color.rgb(125, 240, 255)
            textPaint.textSize = u * 0.033f
            textPaint.textAlign = Paint.Align.CENTER
            drawTextCrisp(canvas, state.nearbyPrompt, w * 0.5f, h * 0.77f)
        }

        if (craftMenuOpen) {
            drawCraftModal(canvas, w, h, u, state)
        }

        if (state.dead) {
            fillPaint.color = Color.argb(180, 30, 10, 4)
            canvas.drawRect(0f, 0f, w, h, fillPaint)
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.color = Color.rgb(255, 195, 120)
            textPaint.textSize = u * 0.068f
            drawTextCrisp(canvas, state.deathReason, w * 0.5f, h * 0.38f)

            textPaint.color = Color.rgb(245, 228, 195)
            textPaint.textSize = u * 0.036f
            drawTextCrisp(canvas, "SPICE HARVESTED: ${state.spice}    BEST: ${state.bestSpice}", w * 0.5f, h * 0.52f)

            textPaint.color = Color.rgb(125, 230, 255)
            textPaint.textSize = u * 0.042f
            drawTextCrisp(canvas, "[ TAP ANYWHERE TO RESPAWN ON HAGGA BASIN ]", w * 0.5f, h * 0.66f)
        }

        postInvalidateDelayed(33L)
    }

    private fun drawTitleOverlay(canvas: Canvas, w: Float, h: Float, u: Float) {
        fillPaint.color = Color.argb(128, 24, 12, 6)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = Color.rgb(255, 215, 145)
        textPaint.textSize = u * 0.092f
        drawTextCrisp(canvas, "ARRAKIS : AWAKENING", w * 0.5f, h * 0.28f)

        textPaint.color = Color.rgb(240, 220, 190)
        textPaint.textSize = u * 0.031f
        drawTextCrisp(canvas, "BUILD & FLY ORNITHOPTERS • HOLTZMAN SHIELD • THUMPERS • CORIOLIS STORMS", w * 0.5f, h * 0.42f)
        drawTextCrisp(canvas, "SALVAGE 4 WRECKS -> OPEN [CRAFT] -> LAUNCH MK1 SCOUT ORNITHOPTER", w * 0.5f, h * 0.51f)
        drawTextCrisp(canvas, "FIGHT RAIDERS WITH CRYSKNIFE & MAULA DARTS • OUTSMART SHAI-HULUD", w * 0.5f, h * 0.60f)

        textPaint.color = Color.rgb(120, 235, 255)
        textPaint.textSize = u * 0.048f
        drawTextCrisp(canvas, "[ TAP TO ENTER ARRAKIS ]", w * 0.5f, h * 0.78f)
    }

    private fun drawVitalsPanel(canvas: Canvas, u: Float, state: DuneRenderer.HudState) {
        val x0 = u * 0.036f
        var y = u * 0.048f
        val barW = u * 0.32f
        val barH = u * 0.018f

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = u * 0.022f

        // HP
        textPaint.color = Color.rgb(160, 245, 175)
        drawTextCrisp(canvas, "HP ${state.hp.toInt()}%  •  SUIT MK${state.stillsuitTier}", x0, y)
        y += u * 0.007f
        drawBar(canvas, x0, y, barW, barH, state.hp / 100f, if (state.hp < 30f) Color.rgb(255, 70, 60) else Color.rgb(90, 225, 125))
        y += barH + u * 0.026f

        // WATER
        textPaint.color = Color.rgb(135, 228, 255)
        drawTextCrisp(canvas, "WATER ${state.water.toInt()}%", x0, y)
        y += u * 0.007f
        drawBar(canvas, x0, y, barW, barH, state.water / 100f, if (state.water < 25f) Color.rgb(255, 85, 70) else Color.rgb(55, 195, 245))
        y += barH + u * 0.026f

        // HEAT
        textPaint.color = if (state.inShade) Color.rgb(145, 245, 175) else Color.rgb(255, 195, 105)
        drawTextCrisp(canvas, if (state.inShade) "SHADED / PROTECTED" else "SUN HEAT ${state.heat.toInt()}%", x0, y)
        y += u * 0.007f
        drawBar(canvas, x0, y, barW, barH, state.heat / 100f, Color.rgb(255, 145, 45))
        y += barH + u * 0.026f

        // SUSPENSOR / SHIELD POWER
        textPaint.color = if (state.shieldOn) Color.rgb(95, 245, 255) else Color.rgb(165, 215, 255)
        drawTextCrisp(canvas, if (state.shieldOn) "HOLTZMAN POWER ${state.suspensor.toInt()}%" else "SUSPENSOR ${state.suspensor.toInt()}%", x0, y)
        y += u * 0.007f
        drawBar(canvas, x0, y, barW, barH * 0.85f, state.suspensor / 100f, Color.rgb(110, 215, 255))
        y += barH + u * 0.032f

        // Resources
        textPaint.textSize = u * 0.025f
        textPaint.color = Color.rgb(228, 145, 255)
        drawTextCrisp(canvas, "SPICE ${state.spice}", x0, y)
        textPaint.color = Color.rgb(255, 215, 130)
        drawTextCrisp(canvas, "SALVAGE ${state.salvage}", x0 + u * 0.185f, y)

        // CRAFT button pill
        val craftReady = (!state.hasOrni && state.salvage >= 4)
        fillPaint.color = if (craftReady) Color.argb(190, 210, 140, 40) else Color.argb(145, 36, 22, 12)
        canvas.drawRoundRect(btnCraftRect, 12f, 12f, fillPaint)
        strokePaint.strokeWidth = 2.4f
        strokePaint.color = if (craftReady) Color.rgb(255, 235, 150) else Color.rgb(235, 185, 110)
        canvas.drawRoundRect(btnCraftRect, 12f, 12f, strokePaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = u * 0.026f
        textPaint.color = Color.WHITE
        val craftLbl = if (craftReady) "[ CRAFT ORNI! ]" else "[ CRAFT / GEAR ]"
        drawTextCrisp(canvas, craftLbl, btnCraftRect.centerX(), btnCraftRect.centerY() + u * 0.009f)
    }

    private fun drawCraftModal(canvas: Canvas, w: Float, h: Float, u: Float, state: DuneRenderer.HudState) {
        fillPaint.color = Color.argb(175, 10, 8, 6)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val panelW = u * 1.08f
        val panelH = u * 0.78f
        val px0 = (w - panelW) * 0.5f
        val py0 = (h - panelH) * 0.5f
        rectF.set(px0, py0, px0 + panelW, py0 + panelH)
        fillPaint.color = Color.argb(235, 30, 19, 12)
        canvas.drawRoundRect(rectF, 18f, 18f, fillPaint)
        strokePaint.strokeWidth = 3f
        strokePaint.color = Color.rgb(238, 188, 112)
        canvas.drawRoundRect(rectF, 18f, 18f, strokePaint)

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = u * 0.036f
        textPaint.color = Color.rgb(255, 215, 140)
        drawTextCrisp(canvas, "FABRICATOR  •  SALVAGE: ${state.salvage}  •  SPICE: ${state.spice}", px0 + u * 0.045f, py0 + u * 0.075f)

        fillPaint.color = Color.argb(180, 145, 48, 36)
        canvas.drawRoundRect(craftCloseRect, 10f, 10f, fillPaint)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = u * 0.026f
        textPaint.color = Color.WHITE
        drawTextCrisp(canvas, "CLOSE X", craftCloseRect.centerX(), craftCloseRect.centerY() + u * 0.009f)

        val items = arrayOf(
            Triple(
                if (state.hasOrni) "SUMMON MK1 ORNITHOPTER" else "BUILD MK1 SCOUT ORNITHOPTER",
                if (state.hasOrni) "FREE RECALL — DEPLOY FLYABLE ORNITHOPTER IN FRONT OF YOU" else "COST: 4 SALVAGE — FULL FLIGHT, FLAPPING WINGS & VULTURE GLIDE",
                state.hasOrni || state.salvage >= 4
            ),
            Triple(
                "DEPLOY STILLTENT SHELTER",
                "COST: 2 SALVAGE — CORIOLIS STORM SHELTER, SHADE & WATER REFILL",
                state.salvage >= 2
            ),
            Triple(
                "PLANT SANDWORM THUMPER",
                "COST: 1 SALVAGE — DRAWS SHAI-HULUD AWAY FOR 26 SECONDS",
                state.salvage >= 1
            ),
            Triple(
                "UPGRADE STILLSUIT (MK${state.stillsuitTier} -> MK${min(3, state.stillsuitTier + 1)})",
                if (state.stillsuitTier >= 3) "MAX FREMEN GRADE REACHED" else "COST: 50 SPICE — REDUCES WATER DRAIN & SUN HEAT",
                state.stillsuitTier < 3 && state.spice >= 50
            ),
            Triple(
                "MED-INJECTOR & LITERJON REFILL",
                "COST: 25 SPICE — INSTANT +55% HP & +55% WATER RESTORE",
                state.spice >= 25
            )
        )

        for (i in 0 until 5) {
            val r = craftItemRects[i]
            val (title, desc, canAfford) = items[i]
            fillPaint.color = if (canAfford) Color.argb(190, 58, 42, 24) else Color.argb(135, 36, 26, 20)
            canvas.drawRoundRect(r, 12f, 12f, fillPaint)
            strokePaint.strokeWidth = 2.2f
            strokePaint.color = if (canAfford) Color.rgb(120, 235, 255) else Color.argb(120, 175, 145, 110)
            canvas.drawRoundRect(r, 12f, 12f, strokePaint)

            textPaint.textAlign = Paint.Align.LEFT
            textPaint.textSize = u * 0.029f
            textPaint.color = if (canAfford) Color.rgb(255, 232, 168) else Color.rgb(175, 155, 135)
            drawTextCrisp(canvas, title, r.left + u * 0.03f, r.top + u * 0.045f)

            textPaint.textSize = u * 0.021f
            textPaint.color = if (canAfford) Color.rgb(170, 235, 245) else Color.rgb(155, 135, 120)
            drawTextCrisp(canvas, desc, r.left + u * 0.03f, r.top + u * 0.085f)
        }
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

        // Compass dot for nearest Spice Blow (purple) & parked Ornithopter (cyan)
        if (state.hasOrni && !state.inOrni) {
            val ang = atan2(state.orniX - state.playerX, -(state.orniZ - state.playerZ))
            val diff = wrapPi(ang - state.camYaw)
            if (abs(diff) < 1.15f) {
                fillPaint.color = Color.rgb(80, 240, 255)
                canvas.drawCircle(cx + (diff / 1.15f) * compHalfW, compY + u * 0.012f, 6.2f, fillPaint)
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
        if (bestSpiceDist < 550f) {
            val diff = wrapPi(bestSpiceAng - state.camYaw)
            if (abs(diff) < 1.15f) {
                fillPaint.color = Color.rgb(228, 110, 255)
                canvas.drawCircle(cx + (diff / 1.15f) * compHalfW, compY + u * 0.012f, 5.2f, fillPaint)
            }
        }

        val topY = u * 0.070f
        val boxW = u * 0.52f
        val boxH = u * 0.060f

        fillPaint.color = Color.argb(115, 24, 12, 6)
        rectF.set(cx - boxW * 0.5f, topY, cx + boxW * 0.5f, topY + boxH)
        canvas.drawRoundRect(rectF, 10f, 10f, fillPaint)

        val isDanger = state.wormThreat > 0.55f || state.wormActive
        strokePaint.strokeWidth = 2.2f
        strokePaint.color = when {
            state.wormActive -> Color.rgb(255, 50, 40)
            state.inOrni && state.orniAlt > 4f -> Color.rgb(105, 230, 255)
            !state.onRock -> Color.rgb(255, 175, 75)
            else -> Color.argb(150, 175, 160, 125)
        }
        canvas.drawRoundRect(rectF, 10f, 10f, strokePaint)

        val midY = topY + boxH * 0.52f
        val amp = if ((state.onRock || (state.inOrni && state.orniAlt > 4f)) && !state.wormActive) 1.6f else (3.5f + state.wormThreat * boxH * 0.42f)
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
            state.inOrni && state.orniAlt > 4f -> Color.rgb(105, 235, 255)
            !state.onRock -> Color.rgb(255, 200, 95)
            else -> Color.rgb(145, 225, 165)
        }
        canvas.drawPath(wavePath, strokePaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = u * 0.022f
        val status = when {
            state.wormActive -> "!! SHAI-HULUD BREACHING !!"
            state.stormFactor > 0.35f -> "${state.regionName} • CORIOLIS STORM"
            state.inOrni && state.orniAlt > 4f -> "${state.regionName} • AIRBORNE SAFE"
            state.wormThreat > 0.55f -> "${state.regionName} • WORM SIGN RISING"
            state.onRock -> "${state.regionName} • SAFE ROCK"
            else -> "${state.regionName} • OPEN SAND"
        }
        textPaint.color = strokePaint.color
        drawTextCrisp(canvas, status, cx, topY + boxH + u * 0.027f)
    }

    private fun wrapPi(a: Float): Float {
        var r = a
        while (r > PI) r -= (2.0 * PI).toFloat()
        while (r < -PI) r += (2.0 * PI).toFloat()
        return r
    }

    private fun drawRadar(canvas: Canvas, w: Float, u: Float, state: DuneRenderer.HudState) {
        val r = u * 0.135f
        val cx = w - u * 0.036f - r
        val cy = u * 0.036f + r
        val range = if (state.inOrni) 420f else 260f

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
            canvas.drawCircle(pt.first, pt.second, rr.coerceAtLeast(3.0f), fillPaint)
        }

        for (n in renderer.nodesSnapshot) {
            if (!n.active) continue
            val pt = toRadar(n.x, n.z) ?: continue
            fillPaint.color = when (n.type) {
                WorldGen.NodeType.SPICE -> Color.rgb(230, 105, 255)
                WorldGen.NodeType.DEW -> Color.rgb(65, 215, 255)
                WorldGen.NodeType.SALVAGE -> Color.rgb(255, 205, 85)
                WorldGen.NodeType.SHELTER -> Color.rgb(95, 255, 145)
                WorldGen.NodeType.THUMPER -> Color.rgb(255, 145, 50)
            }
            val dotR = if (n.type == WorldGen.NodeType.SPICE || n.type == WorldGen.NodeType.THUMPER) 4.6f else 3.2f
            canvas.drawCircle(pt.first, pt.second, dotR, fillPaint)
        }

        // Raiders (red dots)
        fillPaint.color = Color.rgb(255, 65, 55)
        for ((rx, rz) in renderer.raidersSnapshot) {
            val pt = toRadar(rx, rz) ?: continue
            canvas.drawCircle(pt.first, pt.second, 3.6f, fillPaint)
        }

        // Parked Ornithopter marker (bright cyan square)
        if (state.hasOrni && !state.inOrni) {
            val pt = toRadar(state.orniX, state.orniZ)
            if (pt != null) {
                fillPaint.color = Color.rgb(75, 245, 255)
                canvas.drawRect(pt.first - 5f, pt.second - 5f, pt.first + 5f, pt.second + 5f, fillPaint)
            }
        }

        if (state.wormActive) {
            val pt = toRadar(state.wormX, state.wormZ)
            if (pt != null) {
                fillPaint.color = Color.rgb(255, 40, 30)
                canvas.drawCircle(pt.first, pt.second, 6.5f, fillPaint)
            }
        }

        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 4f, fillPaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = u * 0.020f
        textPaint.color = Color.argb(215, 235, 205, 165)
        drawTextCrisp(canvas, "${state.playerX.toInt()}E ${(-state.playerZ).toInt()}N • ${state.fps} FPS", cx, cy + r + u * 0.026f)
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
        if (state.inOrni) {
            drawButton(canvas, btnPrimary, "THRUST", u, active = glidePointerId != -1, accent = Color.rgb(75, 220, 255))
            drawButton(canvas, btnAttack, "VULTURE", u, active = state.orniVulture, accent = Color.rgb(255, 185, 65))
            drawButton(canvas, btnUse, "EXIT", u, active = state.orniAlt < 3.5f, accent = Color.rgb(110, 245, 150))
        } else {
            drawButton(canvas, btnPrimary, "GLIDE", u, active = glidePointerId != -1, accent = Color.rgb(75, 210, 255))
            drawButton(canvas, btnUse, "USE", u, active = state.nearbyPrompt.isNotEmpty(), accent = Color.rgb(215, 125, 255))
            drawButton(canvas, btnAttack, "ATK", u, active = false, accent = Color.rgb(255, 105, 75))
            drawButton(canvas, btnShield, "SHLD", u, active = state.shieldOn, accent = Color.rgb(70, 245, 255))
            drawButton(canvas, btnSprint, "SPRINT", u, active = sprintToggle, accent = Color.rgb(255, 175, 65))
        }
    }

    private fun drawButton(canvas: Canvas, btn: TouchBtn, label: String, u: Float, active: Boolean, accent: Int) {
        fillPaint.color = if (active) {
            Color.argb(165, Color.red(accent), Color.green(accent), Color.blue(accent))
        } else {
            Color.argb(110, 32, 18, 10)
        }
        canvas.drawCircle(btn.cx, btn.cy, btn.r, fillPaint)

        strokePaint.strokeWidth = if (active) 3.8f else 2.4f
        strokePaint.color = if (active) accent else Color.argb(170, 240, 200, 145)
        canvas.drawCircle(btn.cx, btn.cy, btn.r, strokePaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = u * 0.025f
        textPaint.color = Color.WHITE
        drawTextCrisp(canvas, label, btn.cx, btn.cy + u * 0.009f)
    }
}
