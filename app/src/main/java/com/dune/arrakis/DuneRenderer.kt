package com.dune.arrakis

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class DuneRenderer(
    initialBest: Int,
    private val onHudUpdate: (spice: Int, best: Int, speedKmh: Float, wormAlert: Boolean, gameOver: Boolean) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile var isRunning = false
        private set
    @Volatile private var gameOver = false
    @Volatile private var pendingSteer = 0f
    @Volatile private var pendingBoost = false
    @Volatile private var pendingRestart = false

    private var bestSpice = initialBest
    private var spiceCount = 0
    private var worldZ = 0f
    private var speed = 25f
    private var playerX = 0f
    private var targetX = 0f
    private var bankAngle = 0f
    private var jumpOffset = 0f
    private var jumpVel = 0f
    private var elapsed = 0f
    private var hudTimer = 0f
    private var shakeTime = 0f
    private var lastFrameNs = 0L

    // Shaders & uniforms
    private var program = 0
    private var uMvpLoc = 0
    private var uModelLoc = 0
    private var uLightDirLoc = 0
    private var uCamPosLoc = 0
    private var uFogColorLoc = 0
    private var uEmissiveLoc = 0

    // Matrices
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    // Terrain dynamic buffer
    private val gridX = 34
    private val gridZ = 44
    private val cellX = 2.1f
    private val cellZ = 2.5f
    private val terrainVertCount = gridX * gridZ * 6
    private val terrainFloats = FloatArray(terrainVertCount * 9)
    private lateinit var terrainBuffer: FloatBuffer
    private var terrainVbo = 0

    // Static procedural meshes
    private class Mesh(val vbo: Int, val count: Int)
    private lateinit var bodyMesh: Mesh
    private lateinit var wingMesh: Mesh
    private lateinit var shadowMesh: Mesh
    private lateinit var spiceMesh: Mesh
    private lateinit var rockMesh: Mesh
    private lateinit var wormSegMesh: Mesh
    private lateinit var wormHeadMesh: Mesh
    private lateinit var sunMesh: Mesh

    // World entities
    private data class Entity(var x: Float, var z: Float, var scale: Float, var active: Boolean = true)
    private val spices = MutableList(14) { Entity(0f, 0f, 1f) }
    private val rocks = MutableList(12) { Entity(0f, 0f, 1f) }

    // Shai-Hulud sandworm state
    private var wormActive = false
    private var wormX = 0f
    private var wormZ = 0f
    private var wormPhase = 0f
    private var wormCooldown = 7f
    private var wormCrossDir = 1f

    fun startOrRestart() {
        pendingRestart = true
    }

    fun steerDelta(normalizedDx: Float) {
        if (isRunning) {
            pendingSteer += normalizedDx * 28f
        }
    }

    fun triggerBoost() {
        if (isRunning) {
            pendingBoost = true
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glClearColor(0.90f, 0.54f, 0.25f, 1f)

        program = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        uMvpLoc = GLES30.glGetUniformLocation(program, "uMVP")
        uModelLoc = GLES30.glGetUniformLocation(program, "uModel")
        uLightDirLoc = GLES30.glGetUniformLocation(program, "uLightDir")
        uCamPosLoc = GLES30.glGetUniformLocation(program, "uCamPos")
        uFogColorLoc = GLES30.glGetUniformLocation(program, "uFogColor")
        uEmissiveLoc = GLES30.glGetUniformLocation(program, "uEmissive")

        terrainBuffer = ByteBuffer.allocateDirect(terrainFloats.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        terrainVbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, terrainVbo)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            terrainFloats.size * 4,
            null,
            GLES30.GL_DYNAMIC_DRAW
        )

        bodyMesh = createMesh(buildOrnithopterBody())
        wingMesh = createMesh(buildWing())
        shadowMesh = createMesh(buildDisc(1.5f, 12, 0.12f, 0.06f, 0.03f))
        spiceMesh = createMesh(buildOctahedron(0.85f, 1.35f, 0.22f, 0.85f, 1.0f))
        rockMesh = createMesh(buildRockSpire())
        wormSegMesh = createMesh(buildCylinder(2.1f, 2.5f, 10, 0.44f, 0.30f, 0.19f))
        wormHeadMesh = createMesh(buildWormMaw())
        sunMesh = createMesh(buildDisc(13f, 24, 1.0f, 0.90f, 0.62f))

        resetWorld(startImmediately = false)
        lastFrameNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 62f, aspect, 0.5f, 165f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameNs = now

        if (pendingRestart) {
            pendingRestart = false
            resetWorld(startImmediately = true)
        }

        updateGame(dt)
        renderScene()
    }

    private fun resetWorld(startImmediately: Boolean) {
        worldZ = 0f
        speed = 25f
        playerX = 0f
        targetX = 0f
        bankAngle = 0f
        jumpOffset = 0f
        jumpVel = 0f
        spiceCount = 0
        shakeTime = 0f
        pendingSteer = 0f
        pendingBoost = false
        wormActive = false
        wormCooldown = 6.5f
        gameOver = false
        isRunning = startImmediately

        for (i in spices.indices) {
            spices[i].x = Random.nextFloat() * 20f - 10f
            spices[i].z = 26f + i * 11f
            spices[i].scale = 1f
            spices[i].active = true
        }
        for (i in rocks.indices) {
            rocks[i].x = Random.nextFloat() * 26f - 13f
            rocks[i].z = 42f + i * 13.5f
            rocks[i].scale = 0.85f + Random.nextFloat() * 0.95f
            rocks[i].active = true
        }

        onHudUpdate(spiceCount, bestSpice, speed * 3.6f, false, false)
    }

    private fun updateGame(dt: Float) {
        elapsed += dt

        if (!isRunning) {
            // Idle scenic flight over Arrakis before tap
            worldZ += 12f * dt
            playerX = sin(elapsed * 0.6f) * 4f
            bankAngle = -cos(elapsed * 0.6f) * 18f
            return
        }

        // Speed ramps gently over time
        speed = (speed + dt * 0.42f).coerceAtMost(54f)
        worldZ += speed * dt

        // Steering
        val steer = pendingSteer
        pendingSteer = 0f
        targetX = (targetX + steer).coerceIn(-13.5f, 13.5f)
        val prevX = playerX
        playerX += (targetX - playerX) * (dt * 11f).coerceAtMost(1f)
        val vx = (playerX - prevX) / dt
        val desiredBank = (-vx * 2.4f).coerceIn(-40f, 40f)
        bankAngle += (desiredBank - bankAngle) * (dt * 10f).coerceAtMost(1f)

        // Jet-boost hop
        if (pendingBoost) {
            pendingBoost = false
            if (jumpOffset < 0.8f) {
                jumpVel = 14.5f
            }
        }
        if (jumpOffset > 0f || jumpVel > 0f) {
            jumpOffset += jumpVel * dt
            jumpVel -= 29f * dt
            if (jumpOffset < 0f) {
                jumpOffset = 0f
                jumpVel = 0f
            }
        }

        val groundY = duneHeight(playerX, worldZ)
        val playerY = groundY + 1.45f + jumpOffset

        // Spice crystals
        for (s in spices) {
            if (s.z < worldZ - 6f) {
                s.z = worldZ + 105f + Random.nextFloat() * 35f
                s.x = Random.nextFloat() * 22f - 11f
                s.active = true
            }
            if (s.active) {
                val dz = abs(s.z - worldZ)
                val dx = abs(s.x - playerX)
                val sy = duneHeight(s.x, s.z) + 1.6f
                if (dz < 2.2f && dx < 2.1f && abs(playerY - sy) < 2.6f) {
                    s.active = false
                    spiceCount += 10
                    if (spiceCount > bestSpice) bestSpice = spiceCount
                    onHudUpdate(spiceCount, bestSpice, speed * 3.6f, wormActive, false)
                }
            }
        }

        // Rock spires
        for (r in rocks) {
            if (r.z < worldZ - 8f) {
                r.z = worldZ + 112f + Random.nextFloat() * 40f
                r.x = Random.nextFloat() * 26f - 13f
                r.scale = 0.85f + Random.nextFloat() * 1.0f
            }
            val dz = abs(r.z - worldZ)
            val dx = abs(r.x - playerX)
            val rockTop = duneHeight(r.x, r.z) + 4.2f * r.scale
            if (dz < 1.55f * r.scale && dx < 1.5f * r.scale && playerY < rockTop) {
                triggerCrash()
                return
            }
        }

        // Shai-Hulud Sandworm spawning & arching attack
        if (!wormActive) {
            wormCooldown -= dt
            if (wormCooldown <= 0f) {
                wormActive = true
                wormZ = worldZ + 86f
                wormX = (playerX + Random.nextFloat() * 8f - 4f).coerceIn(-10f, 10f)
                wormCrossDir = if (Random.nextBoolean()) 1f else -1f
                wormPhase = 0f
                shakeTime = 1.4f
                onHudUpdate(spiceCount, bestSpice, speed * 3.6f, true, false)
            }
        } else {
            wormPhase += dt * 1.15f
            if (wormZ < worldZ - 14f) {
                wormActive = false
                wormCooldown = 6.5f + Random.nextFloat() * 4.5f
            } else {
                // Collision against worm's arching body segments
                for (seg in 0 until 10) {
                    val t = seg / 9f
                    val sx = wormX + (t - 0.5f) * 10f * wormCrossDir
                    val sz = wormZ - t * 11f
                    val arch = sin((t * PI).toFloat()) * 6.8f - 1.2f
                    val sy = duneHeight(sx, sz) + arch
                    val dx = playerX - sx
                    val dy = playerY - sy
                    val dz = worldZ - sz
                    if (dx * dx + dy * dy + dz * dz < 4.6f) {
                        triggerCrash()
                        return
                    }
                }
            }
        }

        if (shakeTime > 0f) shakeTime = max(0f, shakeTime - dt)

        hudTimer += dt
        if (hudTimer >= 0.12f) {
            hudTimer = 0f
            onHudUpdate(spiceCount, bestSpice, speed * 3.6f, wormActive, false)
        }
    }

    private fun triggerCrash() {
        isRunning = false
        gameOver = true
        shakeTime = 0.5f
        onHudUpdate(spiceCount, bestSpice, speed * 3.6f, false, true)
    }

    private fun renderScene() {
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glUseProgram(program)

        val groundY = duneHeight(playerX, worldZ)
        val playerY = groundY + 1.45f + jumpOffset

        val shakeX = if (shakeTime > 0f) (Random.nextFloat() - 0.5f) * 0.45f * shakeTime else 0f
        val shakeY = if (shakeTime > 0f) (Random.nextFloat() - 0.5f) * 0.45f * shakeTime else 0f

        val camX = playerX * 0.72f + shakeX
        val camY = max(groundY + 5.2f, playerY + 3.4f) + shakeY
        val camZ = 9.5f

        Matrix.setLookAtM(
            viewMatrix, 0,
            camX, camY, camZ,
            playerX * 0.85f, playerY + 0.6f, -18f,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES30.glUniform3f(uLightDirLoc, 0.35f, 0.68f, -0.64f)
        GLES30.glUniform3f(uCamPosLoc, camX, camY, camZ)
        GLES30.glUniform3f(uFogColorLoc, 0.90f, 0.54f, 0.25f)

        // 1. Giant Arrakis Sun on horizon
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, camX + 16f, camY + 22f, -125f)
        Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
        drawMesh(sunMesh, emissive = 1.0f)

        // 2. Infinite procedural 3D sand dunes
        updateTerrainVertices()
        Matrix.setIdentityM(modelMatrix, 0)
        drawVbo(terrainVbo, terrainVertCount, emissive = 0.0f)

        // 3. Ornithopter shadow on sand
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, playerX, groundY + 0.14f, 0f)
        val shadowScale = (1f - jumpOffset * 0.08f).coerceIn(0.35f, 1f)
        Matrix.scaleM(modelMatrix, 0, shadowScale, 1f, shadowScale)
        drawMesh(shadowMesh, emissive = 0.0f)

        // 4. Player Ornithopter (fuselage + 4 rapid-flapping dragonfly wings)
        val slope = duneHeight(playerX, worldZ + 2f) - groundY
        val pitch = (slope * 6f + jumpVel * 1.4f).coerceIn(-22f, 28f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, playerX, playerY, 0f)
        Matrix.rotateM(modelMatrix, 0, pitch, 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, bankAngle, 0f, 0f, 1f)
        drawMesh(bodyMesh, emissive = 0.05f)

        val flapA = sin(elapsed * 32f) * 22f
        val flapB = sin(elapsed * 32f + 1.4f) * 22f
        drawWing(playerX, playerY, pitch, bankAngle, zOff = -0.15f, side = 1f, flap = flapA)
        drawWing(playerX, playerY, pitch, bankAngle, zOff = -0.15f, side = -1f, flap = flapA)
        drawWing(playerX, playerY, pitch, bankAngle, zOff = 0.45f, side = 1f, flap = flapB)
        drawWing(playerX, playerY, pitch, bankAngle, zOff = 0.45f, side = -1f, flap = flapB)

        // 5. Glowing Melange Spice Crystals
        for (s in spices) {
            if (!s.active) continue
            val rz = -(s.z - worldZ)
            if (rz > 8f || rz < -112f) continue
            val sy = duneHeight(s.x, s.z) + 1.6f + sin(elapsed * 4f + s.z) * 0.35f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, s.x, sy, rz)
            Matrix.rotateM(modelMatrix, 0, elapsed * 130f + s.z * 10f, 0f, 1f, 0f)
            drawMesh(spiceMesh, emissive = 0.78f)
        }

        // 6. Desert Rock Spires
        for (r in rocks) {
            val rz = -(r.z - worldZ)
            if (rz > 10f || rz < -115f) continue
            val ry = duneHeight(r.x, r.z) - 0.8f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, r.x, ry, rz)
            Matrix.scaleM(modelMatrix, 0, r.scale, r.scale, r.scale)
            drawMesh(rockMesh, emissive = 0.0f)
        }

        // 7. Shai-Hulud Sandworm (arching segmented body + toothed maw)
        if (wormActive) {
            for (seg in 0 until 10) {
                val t = seg / 9f
                val sx = wormX + (t - 0.5f) * 10f * wormCrossDir
                val sz = wormZ - t * 11f
                val rz = -(sz - worldZ)
                if (rz > 14f || rz < -120f) continue
                val arch = sin((t * PI).toFloat()) * 6.8f - 1.2f
                val sy = duneHeight(sx, sz) + arch
                val pulse = 1f + sin(elapsed * 8f + seg * 0.9f) * 0.08f

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, sx, sy, rz)
                val segPitch = cos((t * PI).toFloat()) * 48f
                Matrix.rotateM(modelMatrix, 0, segPitch, 1f, 0f, 0f)
                Matrix.rotateM(modelMatrix, 0, wormCrossDir * 22f, 0f, 1f, 0f)
                Matrix.scaleM(modelMatrix, 0, pulse, pulse, pulse)
                if (seg == 0) {
                    drawMesh(wormHeadMesh, emissive = 0.05f)
                } else {
                    drawMesh(wormSegMesh, emissive = 0.0f)
                }
            }
        }
    }

    private fun drawWing(
        px: Float, py: Float, pitch: Float, bank: Float,
        zOff: Float, side: Float, flap: Float
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, px, py, 0f)
        Matrix.rotateM(modelMatrix, 0, pitch, 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, bank, 0f, 0f, 1f)
        Matrix.translateM(modelMatrix, 0, side * 0.35f, 0.15f, zOff)
        Matrix.rotateM(modelMatrix, 0, side * flap, 0f, 0f, 1f)
        Matrix.scaleM(modelMatrix, 0, side, 1f, 1f)
        drawMesh(wingMesh, emissive = 0.0f)
    }

    private fun duneHeight(wx: Float, wz: Float): Float {
        val h1 = sin(wx * 0.11f + wz * 0.052f) * 2.3f
        val h2 = cos(wx * 0.065f - wz * 0.085f) * 1.65f
        val h3 = sin((wx + wz) * 0.21f) * 0.42f
        return h1 + h2 + h3
    }

    private fun updateTerrainVertices() {
        val baseWz = floor(worldZ / cellZ) * cellZ
        val startX = -gridX * cellX * 0.5f
        var idx = 0

        for (iz in 0 until gridZ) {
            val wz0 = baseWz + (iz - 4) * cellZ
            val wz1 = wz0 + cellZ
            val rz0 = -(wz0 - worldZ)
            val rz1 = -(wz1 - worldZ)

            for (ix in 0 until gridX) {
                val x0 = startX + ix * cellX
                val x1 = x0 + cellX

                val y00 = duneHeight(x0, wz0)
                val y10 = duneHeight(x1, wz0)
                val y01 = duneHeight(x0, wz1)
                val y11 = duneHeight(x1, wz1)

                // Golden sunlit crests, deeper burnt ochre troughs
                val avgY = (y00 + y10 + y01 + y11) * 0.25f
                val t = ((avgY + 3.5f) / 7.0f).coerceIn(0f, 1f)
                val r = 0.72f + t * 0.22f
                val g = 0.42f + t * 0.23f
                val b = 0.17f + t * 0.13f

                idx = putTri(
                    terrainFloats, idx,
                    x0, y00, rz0,
                    x1, y10, rz0,
                    x0, y01, rz1,
                    r, g, b
                )
                idx = putTri(
                    terrainFloats, idx,
                    x1, y10, rz0,
                    x1, y11, rz1,
                    x0, y01, rz1,
                    r * 0.96f, g * 0.96f, b * 0.96f
                )
            }
        }

        terrainBuffer.position(0)
        terrainBuffer.put(terrainFloats)
        terrainBuffer.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, terrainVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, terrainFloats.size * 4, terrainBuffer)
    }

    private fun drawMesh(mesh: Mesh, emissive: Float) {
        drawVbo(mesh.vbo, mesh.count, emissive)
    }

    private fun drawVbo(vbo: Int, count: Int, emissive: Float) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform1f(uEmissiveLoc, emissive)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 36, 0)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 36, 12)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, 36, 24)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, count)
    }

    // ---- Procedural 3D Geometry Builders ----

    private fun createMesh(data: FloatArray): Mesh {
        val buf = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(data)
        buf.position(0)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buf, GLES30.GL_STATIC_DRAW)
        return Mesh(ids[0], data.size / 9)
    }

    private fun buildOrnithopterBody(): FloatArray {
        val out = ArrayList<Float>()
        // Sleek insectoid fuselage nose + tail
        addPyramid(out, 0f, 0f, -1.75f, 0.55f, 0.42f, 0.35f, 0.25f, 0.28f, 0.30f)
        addPyramid(out, 0f, 0.05f, 2.0f, 0.55f, 0.42f, 0.35f, 0.20f, 0.22f, 0.24f)
        // Amber glass canopy
        addPyramid(out, 0f, 0.48f, -0.35f, 0.36f, 0.22f, 0.1f, 0.95f, 0.68f, 0.25f)
        return out.toFloatArray()
    }

    private fun buildWing(): FloatArray {
        val out = ArrayList<Float>()
        // Long narrow dragonfly blade extending in +X
        addTri(out, 0f, 0f, -0.22f, 2.65f, 0.04f, -0.05f, 0f, 0f, 0.22f, 0.36f, 0.38f, 0.40f)
        addTri(out, 2.65f, 0.04f, -0.05f, 2.45f, 0.02f, 0.14f, 0f, 0f, 0.22f, 0.30f, 0.32f, 0.34f)
        return out.toFloatArray()
    }

    private fun buildOctahedron(radius: Float, height: Float, r: Float, g: Float, b: Float): FloatArray {
        val out = ArrayList<Float>()
        val pts = arrayOf(
            floatArrayOf(radius, 0f, 0f),
            floatArrayOf(0f, 0f, radius),
            floatArrayOf(-radius, 0f, 0f),
            floatArrayOf(0f, 0f, -radius)
        )
        for (i in 0 until 4) {
            val a = pts[i]
            val c = pts[(i + 1) % 4]
            addTri(out, 0f, height, 0f, a[0], a[1], a[2], c[0], c[1], c[2], r, g, b)
            addTri(out, 0f, -height, 0f, c[0], c[1], c[2], a[0], a[1], a[2], r * 0.7f, g * 0.7f, b * 0.9f)
        }
        return out.toFloatArray()
    }

    private fun buildRockSpire(): FloatArray {
        val out = ArrayList<Float>()
        val sides = 6
        val baseR = 2.1f
        val topR = 0.45f
        val h = 5.4f
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * (2f * PI.toFloat())
            val a1 = ((i + 1).toFloat() / sides) * (2f * PI.toFloat())
            val x0 = cos(a0) * baseR; val z0 = sin(a0) * baseR
            val x1 = cos(a1) * baseR; val z1 = sin(a1) * baseR
            val tx0 = cos(a0 + 0.2f) * topR; val tz0 = sin(a0 + 0.2f) * topR
            val tx1 = cos(a1 + 0.2f) * topR; val tz1 = sin(a1 + 0.2f) * topR
            val shade = 0.85f + (i % 2) * 0.15f
            val r = 0.42f * shade; val g = 0.25f * shade; val b = 0.14f * shade
            addTri(out, x0, 0f, z0, x1, 0f, z1, tx0, h, tz0, r, g, b)
            addTri(out, x1, 0f, z1, tx1, h, tz1, tx0, h, tz0, r, g, b)
            addTri(out, 0f, h + 0.8f, 0f, tx0, h, tz0, tx1, h, tz1, r * 1.1f, g * 1.1f, b * 1.1f)
        }
        return out.toFloatArray()
    }

    private fun buildCylinder(
        radius: Float, length: Float, sides: Int, r: Float, g: Float, b: Float
    ): FloatArray {
        val out = ArrayList<Float>()
        val half = length * 0.5f
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * (2f * PI.toFloat())
            val a1 = ((i + 1).toFloat() / sides) * (2f * PI.toFloat())
            val x0 = cos(a0) * radius; val y0 = sin(a0) * radius
            val x1 = cos(a1) * radius; val y1 = sin(a1) * radius
            val rib = if (i % 2 == 0) 1.0f else 0.84f
            addTri(out, x0, y0, -half, x1, y1, -half, x0, y0, half, r * rib, g * rib, b * rib)
            addTri(out, x1, y1, -half, x1, y1, half, x0, y0, half, r * rib, g * rib, b * rib)
        }
        return out.toFloatArray()
    }

    private fun buildWormMaw(): FloatArray {
        val out = ArrayList<Float>()
        val outer = buildCylinder(2.35f, 2.6f, 12, 0.36f, 0.23f, 0.15f)
        for (f in outer) out.add(f)
        // Dark throat + pale ring of crysknife teeth facing player (+Z)
        val sides = 12
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * (2f * PI.toFloat())
            val a1 = ((i + 1).toFloat() / sides) * (2f * PI.toFloat())
            val am = (a0 + a1) * 0.5f
            val x0 = cos(a0) * 2.15f; val y0 = sin(a0) * 2.15f
            val x1 = cos(a1) * 2.15f; val y1 = sin(a1) * 2.15f
            // Dark mouth interior
            addTri(out, 0f, 0f, 0.5f, x0, y0, 1.3f, x1, y1, 1.3f, 0.08f, 0.03f, 0.02f)
            // Pale inward-pointing tooth
            val tx = cos(am) * 0.95f; val ty = sin(am) * 0.95f
            addTri(out, x0, y0, 1.32f, x1, y1, 1.32f, tx, ty, 1.48f, 0.94f, 0.89f, 0.78f)
        }
        return out.toFloatArray()
    }

    private fun buildDisc(radius: Float, sides: Int, r: Float, g: Float, b: Float): FloatArray {
        val out = ArrayList<Float>()
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * (2f * PI.toFloat())
            val a1 = ((i + 1).toFloat() / sides) * (2f * PI.toFloat())
            addTri(
                out,
                0f, 0f, 0f,
                cos(a0) * radius, 0f, sin(a0) * radius,
                cos(a1) * radius, 0f, sin(a1) * radius,
                r, g, b
            )
        }
        return out.toFloatArray()
    }

    private fun addPyramid(
        out: ArrayList<Float>,
        tipX: Float, tipY: Float, tipZ: Float,
        halfW: Float, halfH: Float, baseZ: Float,
        r: Float, g: Float, b: Float
    ) {
        addTri(out, tipX, tipY, tipZ, -halfW, halfH, baseZ, halfW, halfH, baseZ, r * 1.1f, g * 1.1f, b * 1.1f)
        addTri(out, tipX, tipY, tipZ, halfW, halfH, baseZ, halfW, -halfH, baseZ, r, g, b)
        addTri(out, tipX, tipY, tipZ, halfW, -halfH, baseZ, -halfW, -halfH, baseZ, r * 0.75f, g * 0.75f, b * 0.75f)
        addTri(out, tipX, tipY, tipZ, -halfW, -halfH, baseZ, -halfW, halfH, baseZ, r * 0.9f, g * 0.9f, b * 0.9f)
    }

    private fun addTri(
        out: ArrayList<Float>,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        r: Float, g: Float, b: Float
    ) {
        val tmp = FloatArray(27)
        putTri(tmp, 0, x0, y0, z0, x1, y1, z1, x2, y2, z2, r, g, b)
        for (v in tmp) out.add(v)
    }

    private fun putTri(
        arr: FloatArray, start: Int,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        r: Float, g: Float, b: Float
    ): Int {
        val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
        val vx = x2 - x0; val vy = y2 - y0; val vz = z2 - z0
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= len; ny /= len; nz /= len

        var i = start
        arr[i++] = x0; arr[i++] = y0; arr[i++] = z0; arr[i++] = nx; arr[i++] = ny; arr[i++] = nz; arr[i++] = r; arr[i++] = g; arr[i++] = b
        arr[i++] = x1; arr[i++] = y1; arr[i++] = z1; arr[i++] = nx; arr[i++] = ny; arr[i++] = nz; arr[i++] = r; arr[i++] = g; arr[i++] = b
        arr[i++] = x2; arr[i++] = y2; arr[i++] = z2; arr[i++] = nx; arr[i++] = ny; arr[i++] = nz; arr[i++] = r; arr[i++] = g; arr[i++] = b
        return i
    }

    private fun buildProgram(vs: String, fs: String): Int {
        val vShader = compileShader(GLES30.GL_VERTEX_SHADER, vs)
        val fShader = compileShader(GLES30.GL_FRAGMENT_SHADER, fs)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vShader)
        GLES30.glAttachShader(prog, fShader)
        GLES30.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        return s
    }

    companion object {
        private const val VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec3 aColor;

uniform mat4 uMVP;
uniform mat4 uModel;

out vec3 vNormal;
out vec3 vColor;
out vec3 vWorldPos;

void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    vWorldPos = wp.xyz;
    vNormal = normalize(mat3(uModel) * aNormal);
    vColor = aColor;
    gl_Position = uMVP * vec4(aPos, 1.0);
}
"""

        private const val FRAGMENT_SHADER = """#version 300 es
precision highp float;

in vec3 vNormal;
in vec3 vColor;
in vec3 vWorldPos;

uniform vec3 uLightDir;
uniform vec3 uCamPos;
uniform vec3 uFogColor;
uniform float uEmissive;

out vec4 fragColor;

void main() {
    vec3 N = normalize(vNormal);
    vec3 L = normalize(uLightDir);
    vec3 V = normalize(uCamPos - vWorldPos);

    float diff = max(dot(N, L), 0.0);
    float fill = max(dot(N, vec3(0.0, -1.0, 0.2)), 0.0) * 0.20;
    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), 22.0) * 0.24;

    vec3 lit = vColor * (0.36 + diff * 0.78 + fill) + vec3(1.0, 0.86, 0.58) * spec;
    vec3 finalCol = mix(lit, vColor * 1.25, uEmissive);

    float dist = length(uCamPos - vWorldPos);
    float fog = clamp((dist - 38.0) / 74.0, 0.0, 1.0);
    fog = fog * fog;
    vec3 col = mix(finalCol, uFogColor, fog * (1.0 - uEmissive * 0.65));

    fragColor = vec4(col, 1.0);
}
"""
    }
}
