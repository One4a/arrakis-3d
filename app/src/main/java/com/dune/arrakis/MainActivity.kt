package com.dune.arrakis

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.abs

class MainActivity : Activity() {

    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: DuneRenderer
    private lateinit var hudText: TextView
    private lateinit var centerBanner: TextView

    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var lastX = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val prefs = getSharedPreferences("arrakis_dune_prefs", MODE_PRIVATE)
        val savedBest = prefs.getInt("best_spice", 0)

        val root = FrameLayout(this)

        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        }

        renderer = DuneRenderer(
            initialBest = savedBest,
            onHudUpdate = { spice, best, speed, wormAlert, gameOver ->
                if (best > prefs.getInt("best_spice", 0)) {
                    prefs.edit().putInt("best_spice", best).apply()
                }
                runOnUiThread {
                    val alertLine = if (wormAlert) "\n!! SHAI-HULUD DETECTED !!" else ""
                    hudText.text = "SPICE  $spice    BEST  $best\nSPEED  ${speed.toInt()} km/h$alertLine"
                    if (gameOver) {
                        centerBanner.text =
                            "CLAIMED BY THE DESERT\n\nSPICE HARVESTED: $spice\n\nTAP TO FLY AGAIN"
                        centerBanner.visibility = View.VISIBLE
                    }
                }
            }
        )

        glView.setRenderer(renderer)
        glView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        root.addView(glView)

        hudText = TextView(this).apply {
            text = "SPICE  0    BEST  $savedBest\nSPEED  90 km/h"
            setTextColor(Color.rgb(255, 234, 190))
            textSize = 15f
            typeface = Typeface.MONOSPACE
            setShadowLayer(6f, 2f, 2f, Color.BLACK)
            setPadding(42, 72, 42, 20)
        }
        root.addView(
            hudText,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        )

        centerBanner = TextView(this).apply {
            text = "ARRAKIS 3D\n\nDRAG TO STEER ORNITHOPTER\nTAP / SWIPE UP TO BOOST\n\nTAP TO LAUNCH"
            setTextColor(Color.rgb(255, 224, 155))
            textSize = 19f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(155, 36, 16, 6))
            setPadding(48, 48, 48, 48)
            setShadowLayer(8f, 2f, 2f, Color.BLACK)
        }
        root.addView(
            centerBanner,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        glView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    lastX = event.x
                    downTime = System.currentTimeMillis()
                    if (!renderer.isRunning) {
                        renderer.startOrRestart()
                        centerBanner.visibility = View.GONE
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - lastX
                    lastX = event.x
                    val w = glView.width.coerceAtLeast(1).toFloat()
                    renderer.steerDelta(dx / w)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dt = System.currentTimeMillis() - downTime
                    val dist = abs(event.x - downX) + abs(event.y - downY)
                    val swipeUp = (downY - event.y) > 75f
                    if ((dt < 240L && dist < 45f) || swipeUp) {
                        renderer.triggerBoost()
                    }
                    true
                }
                else -> false
            }
        }

        setContentView(root)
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
