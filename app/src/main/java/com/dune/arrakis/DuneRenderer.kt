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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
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
        val hp: Float = 100f,
        val water: Float = 100f,
        val heat: Float = 10f,
        val suspensor: Float = 100f,
        val shieldOn: Boolean = false,
        val stillsuitTier: Int = 1,
        val inShade: Boolean = false,
        val onRock: Boolean = true,
        val stormFactor: Float = 0f,
        val stormWarning: Boolean = false,
        val wormThreat: Float = 0f,
        val wormActive: Boolean = false,
        val wormX: Float = 0f,
        val wormZ: Float = 0f,
        val spice: Int = 0,
        val bestSpice: Int = 0,
        val salvage: Int = 0,
        val hasOrni: Boolean = false,
        val inOrni: Boolean = false,
        val orniVulture: Boolean = false,
        val orniX: Float = 0f,
        val orniZ: Float = 0f,
        val orniAlt: Float = 0f,
        val orniSpeedKmh: Int = 0,
        val playerX: Float = 0f,
        val playerZ: Float = 0f,
        val camYaw: Float = 0f,
        val regionName: String = "HAGGA SOUTH BASIN",
        val nearbyPrompt: String = "",
        val toastText: String = "",
        val fps: Int = 60
    )

    @Volatile var hudState = HudState(bestSpice = initialBest)
        private set

    @Volatile var nodesSnapshot: List<WorldGen.WorldNode> = emptyList()
        private set

    @Volatile var raidersSnapshot: List<Pair<Float, Float>> = emptyList()
        private set

    // Multi-touch inputs
    @Volatile private var inMoveX = 0f
    @Volatile private var inMoveY = 0f
    @Volatile private var inSprint = false
    @Volatile private var inGlideHeld = false
    @Volatile private var pendingJump = false
    @Volatile private var pendingHarvest = false
    @Volatile private var pendingAttack = false
    @Volatile private var pendingShieldToggle = false
    @Volatile private var pendingVultureToggle = false
    @Volatile private var pendingCraftIdx = -1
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
    private var swingAnim = 0f

    private var camYaw = 0f
    private var camPitch = 0.22f
    private var aspect = 1.77f
    private val fovDeg = 60f

    private var hp = 100f
    private var water = 100f
    private var heat = 10f
    private var suspensor = 100f
    private var shieldOn = false
    private var stillsuitTier = 1
    private var spice = 0
    private var bestSpice = initialBest
    private var salvage = 0
    private var wormThreat = 0f
    private var toastText = ""
    private var toastTimer = 0f
    private var shakeTime = 0f
    private var elapsed = 0f
    private var lastFrameNs = 0L

    // Dynamic Day/Night & Coriolis Sandstorm cycle
    private var dayClock = 0.16f // Starts at cinematic golden afternoon
    private var stormTimer = 95f
    private var stormActiveTimer = 0f
    private var stormFactor = 0f

    // Flyable Mk1 Scout Ornithopter state
    private var hasOrni = false
    private var inOrni = false
    private var orniVulture = false
    private var orniX = 0f
    private var orniY = 0f
    private var orniZ = 0f
    private var orniVx = 0f
    private var orniVy = 0f
    private var orniVz = 0f
    private var orniYaw = 0f
    private var orniPitch = 0f
    private var orniRoll = 0f
    private var orniWingPhase = 0f

    // Active combat/harvester laser beam FX
    private class BeamFx(
        val x0: Float, val y0: Float, val z0: Float,
        val x1: Float, val y1: Float, val z1: Float,
        var ttl: Float
    )
    private val beams = ArrayList<BeamFx>()

    // Live FPS tracker
    private var fpsAccum = 0f
    private var fpsFrames = 0
    private var currentFps = 60

    // Shai-Hulud state
    private var wormActive = false
    private var wormX = 0f
    private var wormZ = 0f
    private var wormDirX = 0f
    private var wormDirZ = -1f
    private var wormTimer = 0f

    private val nodes = WorldGen.createInitialNodes()
    private val raiders = WorldGen.createInitialRaiders()

    // Single-draw-call batched desert dust particles
    private val dustCount = 54
    private val dustPos = FloatArray(dustCount * 3)
    private val dustFloats = FloatArray(dustCount * 3 * 10)
    private lateinit var dustVBuf: FloatBuffer
    private var dustVbo = 0

    // Matrices
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val savedMatrix = FloatArray(16)

    // Sky shader uniforms
    private var skyProg = 0
    private var skyVbo = 0
    private var uSkyFwd = 0
    private var uSkyRight = 0
    private var uSkyUp = 0
    private var uSkyAspect = 0
    private var uSkyTanHalfFov = 0
    private var uSkySunDir = 0
    private var uSkyStorm = 0

    // World shader uniforms
    private var worldProg = 0
    private var uMvp = 0
    private var uModel = 0
    private var uSunDir = 0
    private var uCamPos = 0
    private var uFogColor = 0
    private var uFogStart = 0
    private var uFogRange = 0
    private var uSunColor = 0
    private var uAmbSky = 0
    private var uAlpha = 0

    // Dual-Tier LOD Terrain with ping-pong VBOs
    private val innerN = 40
    private val innerCell = 3.1f
    private val innerVertCount = innerN * innerN
    private val innerIndexCount = (innerN - 1) * (innerN - 1) * 6
    private val innerFloats = FloatArray(innerVertCount * 10)
    private lateinit var innerVBuf: FloatBuffer
    private val innerVbos = IntArray(2)
    private var innerVboIdx = 0
    private var innerIbo = 0
    private var lastInnerX = Int.MIN_VALUE
    private var lastInnerZ = Int.MIN_VALUE

    private val outerN = 34
    private val outerCell = 16.5f
    private val outerVertCount = outerN * outerN
    private val outerIndexCount = (outerN - 1) * (outerN - 1) * 6
    private val outerFloats = FloatArray(outerVertCount * 10)
    private lateinit var outerVBuf: FloatBuffer
    private val outerVbos = IntArray(2)
    private var outerVboIdx = 0
    private var outerIbo = 0
    private var lastOuterX = Int.MIN_VALUE
    private var lastOuterZ = Int.MIN_VALUE

    private val gridHeights = FloatArray(innerN * innerN)
    private val gridRocks = FloatArray(innerN * innerN)
    private val sampleOut = FloatArray(2)

    // Dynamic sun vector
    private var sunX = 0.50f
    private var sunY = 0.36f
    private var sunZ = -0.78f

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
    private lateinit var crysknifeMesh: Mesh
    private lateinit var suspensorFlareMesh: Mesh
    private lateinit var shieldDomeMesh: Mesh
    private lateinit var shadowMesh: Mesh

    private lateinit var orniBodyMesh: Mesh
    private lateinit var orniCanopyMesh: Mesh
    private lateinit var orniWingMesh: Mesh
    private lateinit var raiderTorsoMesh: Mesh
    private lateinit var raiderHeadMesh: Mesh
    private lateinit var thumperMesh: Mesh
    private lateinit var beamMesh: Mesh

    private lateinit var mesaMesh: Mesh
    private lateinit var cragMesh: Mesh
    private lateinit var archMesh: Mesh
    private lateinit var windtrapMesh: Mesh
    private lateinit var windtrapRotorMesh: Mesh
    private lateinit var spiceCraterMesh: Mesh
    private lateinit var spiceClusterMesh: Mesh
    private lateinit var spiceRingMesh: Mesh
    private lateinit var dewPlantMesh: Mesh
    private lateinit var dewPodsMesh: Mesh
    private lateinit var salvageWreckMesh: Mesh
    private lateinit var stilltentMesh: Mesh
    private lateinit var wormSegMesh: Mesh
    private lateinit var wormHeadMesh: Mesh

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

    fun requestHarvestOrBoard() {
        pendingHarvest = true
    }

    fun requestAttack() {
        pendingAttack = true
    }

    fun requestShieldToggle() {
        pendingShieldToggle = true
    }

    fun requestVultureToggle() {
        pendingVultureToggle = true
    }

    fun requestCraft(idx: Int) {
        pendingCraftIdx = idx
    }

    fun startOrRespawn() {
        pendingStart = true
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // Sky shader
        skyProg = buildProgram(SKY_VS, SKY_FS)
        uSkyFwd = GLES30.glGetUniformLocation(skyProg, "uFwd")
        uSkyRight = GLES30.glGetUniformLocation(skyProg, "uRight")
        uSkyUp = GLES30.glGetUniformLocation(skyProg, "uUp")
        uSkyAspect = GLES30.glGetUniformLocation(skyProg, "uAspect")
        uSkyTanHalfFov = GLES30.glGetUniformLocation(skyProg, "uTanHalfFov")
        uSkySunDir = GLES30.glGetUniformLocation(skyProg, "uSunDir")
        uSkyStorm = GLES30.glGetUniformLocation(skyProg, "uStorm")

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
        uFogColor = GLES30.glGetUniformLocation(worldProg, "uFogColor")
        uFogStart = GLES30.glGetUniformLocation(worldProg, "uFogStart")
        uFogRange = GLES30.glGetUniformLocation(worldProg, "uFogRange")
        uSunColor = GLES30.glGetUniformLocation(worldProg, "uSunColor")
        uAmbSky = GLES30.glGetUniformLocation(worldProg, "uAmbSky")
        uAlpha = GLES30.glGetUniformLocation(worldProg, "uAlpha")

        val bIds = IntArray(7)
        GLES30.glGenBuffers(7, bIds, 0)
        innerVbos[0] = bIds[0]; innerVbos[1] = bIds[1]; innerIbo = bIds[2]
        outerVbos[0] = bIds[3]; outerVbos[1] = bIds[4]; outerIbo = bIds[5]
        dustVbo = bIds[6]

        innerVBuf = ByteBuffer.allocateDirect(innerFloats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (v in innerVbos) {
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, v)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, innerFloats.size * 4, null, GLES30.GL_DYNAMIC_DRAW)
        }
        uploadGridIndices(innerIbo, innerN)

        outerVBuf = ByteBuffer.allocateDirect(outerFloats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (v in outerVbos) {
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, v)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, outerFloats.size * 4, null, GLES30.GL_DYNAMIC_DRAW)
        }
        uploadGridIndices(outerIbo, outerN)

        dustVBuf = ByteBuffer.allocateDirect(dustFloats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, dustVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, dustFloats.size * 4, null, GLES30.GL_DYNAMIC_DRAW)

        // Build upgraded sculpted meshes
        torsoMesh = createMesh(MeshBuilder.buildTorso())
        headHoodMesh = createMesh(MeshBuilder.buildHeadHood())
        shoulderMesh = createMesh(MeshBuilder.buildShoulderPad())
        upperArmMesh = createMesh(MeshBuilder.buildLimb(0.32f, 0.084f, 0.068f, 0.44f, 0.36f, 0.25f))
        forearmMesh = createMesh(MeshBuilder.buildLimb(0.30f, 0.066f, 0.052f, 0.22f, 0.24f, 0.27f))
        thighMesh = createMesh(MeshBuilder.buildLimb(0.45f, 0.118f, 0.094f, 0.17f, 0.18f, 0.21f))
        shinBootMesh = createMesh(MeshBuilder.buildBootShin(0.47f))
        backpackMesh = createMesh(MeshBuilder.buildBackpack())
        capeUpperMesh = createMesh(MeshBuilder.buildCapeUpper())
        capeLowerMesh = createMesh(MeshBuilder.buildCapeLower())
        crysknifeMesh = createMesh(MeshBuilder.buildCrysknife())
        suspensorFlareMesh = createMesh(MeshBuilder.buildSuspensorFlare())
        shieldDomeMesh = createMesh(MeshBuilder.buildShieldDome())
        shadowMesh = createMesh(MeshBuilder.buildDisc(0.96f, 14, 0.12f, 0.07f, 0.04f, 2f))

        orniBodyMesh = createMesh(MeshBuilder.buildOrniBody())
        orniCanopyMesh = createMesh(MeshBuilder.buildOrniCanopy())
        orniWingMesh = createMesh(MeshBuilder.buildOrniWing())
        raiderTorsoMesh = createMesh(MeshBuilder.buildRaiderTorso())
        raiderHeadMesh = createMesh(MeshBuilder.buildRaiderHead())
        thumperMesh = createMesh(MeshBuilder.buildThumper())
        beamMesh = createMesh(MeshBuilder.buildBeam())

        mesaMesh = createMesh(MeshBuilder.buildMesa())
        cragMesh = createMesh(MeshBuilder.buildCrag())
        archMesh = createMesh(MeshBuilder.buildRockArch())
        windtrapMesh = createMesh(MeshBuilder.buildWindtrapTower())
        windtrapRotorMesh = createMesh(MeshBuilder.buildWindtrapRotor())
        spiceCraterMesh = createMesh(MeshBuilder.buildSpiceCrater())
        spiceClusterMesh = createMesh(MeshBuilder.buildSpiceCluster())
        spiceRingMesh = createMesh(MeshBuilder.buildSpiceRing())
        dewPlantMesh = createMesh(MeshBuilder.buildDewPlant())
        dewPodsMesh = createMesh(MeshBuilder.buildDewPods())
        salvageWreckMesh = createMesh(MeshBuilder.buildCrashedOrnithopter())
        stilltentMesh = createMesh(MeshBuilder.buildStilltent())
        wormSegMesh = createMesh(MeshBuilder.buildWormSegment())
        wormHeadMesh = createMesh(MeshBuilder.buildWormMaw())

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
        val rawDt = (now - lastFrameNs) / 1_000_000_000f
        lastFrameNs = now
        val dt = rawDt.coerceIn(0.001f, 0.05f)

        fpsFrames++
        fpsAccum += rawDt.coerceIn(0.001f, 0.5f)
        if (fpsAccum >= 0.5f) {
            currentFps = (fpsFrames / fpsAccum).roundToInt().coerceIn(1, 120)
            fpsFrames = 0
            fpsAccum = 0f
        }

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
        hp = 100f
        water = 100f
        heat = 10f
        suspensor = 100f
        shieldOn = false
        inOrni = false
        orniVulture = false
        wormThreat = 0f
        wormActive = false
        shakeTime = 0f
        stormTimer = 95f
        stormActiveTimer = 0f
        stormFactor = 0f
        toastText = if (startGame) "SALVAGE 4 WRECKS & TAP [CRAFT] TO BUILD AN ORNITHOPTER" else ""
        toastTimer = 5.0f
        lastInnerX = Int.MIN_VALUE
        lastOuterX = Int.MIN_VALUE
        syncSnapshots()
        publishHud("")
    }

    private fun syncSnapshots() {
        nodesSnapshot = nodes.toList()
        raidersSnapshot = raiders.filter { it.alive }.map { it.x to it.z }
    }

    private fun initDust() {
        for (i in 0 until dustCount) {
            dustPos[i * 3] = playerX + (Random.nextFloat() - 0.5f) * 34f
            dustPos[i * 3 + 1] = playerY + Random.nextFloat() * 6.5f
            dustPos[i * 3 + 2] = playerZ + (Random.nextFloat() - 0.5f) * 34f
        }
    }

    private fun showToast(msg: String, duration: Float = 3.0f) {
        toastText = msg
        toastTimer = duration
    }

    private fun updateGame(dt: Float) {
        elapsed += dt

        // Gentle Arrakis Day/Night cycle (full cycle ~7 minutes)
        dayClock = (dayClock + dt * 0.0024f) % 1f
        val sunAng = dayClock * 2f * PI.toFloat()
        sunX = cos(sunAng) * 0.72f
        sunY = sin(sunAng) * 0.62f + 0.16f
        sunZ = -0.68f
        val sLen = sqrt(sunX * sunX + sunY * sunY + sunZ * sunZ).coerceAtLeast(1e-4f)
        sunX /= sLen; sunY /= sLen; sunZ /= sLen

        // Coriolis Sandstorm Cycle
        var stormWarning = false
        if (started && !dead) {
            if (stormActiveTimer > 0f) {
                stormActiveTimer -= dt
                stormFactor = (stormFactor + dt * 0.35f).coerceAtMost(1f)
                if (stormActiveTimer <= 0f) {
                    stormTimer = 115f
                    showToast("CORIOLIS STORM SUBSIDING — SKIES CLEARING")
                }
            } else {
                stormFactor = (stormFactor - dt * 0.35f).coerceAtLeast(0f)
                stormTimer -= dt
                if (stormTimer <= 14f && stormTimer > 0f) {
                    stormWarning = true
                }
                if (stormTimer <= 0f) {
                    stormActiveTimer = 26f
                    showToast("!! CORIOLIS SANDSTORM — SEEK ROCK SHADE, TENT, OR ORNITHOPTER !!", 4.2f)
                }
            }
        }

        // Animate dust particles (faster & denser during storm)
        val windMul = 1f + stormFactor * 3.8f
        val focusX = if (inOrni) orniX else playerX
        val focusY = if (inOrni) orniY else playerY
        val focusZ = if (inOrni) orniZ else playerZ
        for (i in 0 until dustCount) {
            val base = i * 3
            dustPos[base] += 4.6f * windMul * dt
            dustPos[base + 2] += 1.6f * windMul * dt
            val dx = dustPos[base] - focusX
            val dz = dustPos[base + 2] - focusZ
            if (dx * dx + dz * dz > 520f) {
                dustPos[base] = focusX + (Random.nextFloat() - 0.5f) * 36f
                dustPos[base + 2] = focusZ + (Random.nextFloat() - 0.5f) * 36f
                dustPos[base + 1] = focusY + 0.5f + Random.nextFloat() * 7.5f
            }
        }

        // Decay active laser/dart beams
        for (i in beams.size - 1 downTo 0) {
            beams[i].ttl -= dt
            if (beams[i].ttl <= 0f) beams.removeAt(i)
        }

        if (swingAnim > 0f) swingAnim = (swingAnim - dt * 4.5f).coerceAtLeast(0f)

        if (!started) {
            camYaw += dt * 0.12f
            updateTerrainIfNeeded(playerX, playerZ)
            publishHud("", stormWarning = false)
            return
        }

        if (dead) {
            if (shakeTime > 0f) shakeTime = max(0f, shakeTime - dt)
            publishHud("", stormWarning = false)
            return
        }

        if (toastTimer > 0f) {
            toastTimer -= dt
            if (toastTimer <= 0f) toastText = ""
        }

        // Camera look
        val dyaw = pendingYawDelta
        val dpitch = pendingPitchDelta
        pendingYawDelta = 0f
        pendingPitchDelta = 0f
        camYaw += dyaw
        camPitch = (camPitch + dpitch).coerceIn(-0.22f, 0.92f)

        // Process Crafting commands
        val craftIdx = pendingCraftIdx
        if (craftIdx != -1) {
            pendingCraftIdx = -1
            handleCraft(craftIdx)
        }

        // Toggle Holtzman Shield (on foot)
        if (pendingShieldToggle) {
            pendingShieldToggle = false
            if (!inOrni) {
                shieldOn = !shieldOn
                showToast(if (shieldOn) "HOLTZMAN SHIELD ACTIVE — WARNING: ATTRACTS SHAI-HULUD ON SAND!" else "HOLTZMAN SHIELD DISENGAGED")
            }
        }

        // Toggle Ornithopter Vulture Glide mode
        if (pendingVultureToggle) {
            pendingVultureToggle = false
            if (inOrni) {
                orniVulture = !orniVulture
                showToast(if (orniVulture) "VULTURE GLIDE MODE ENGAGED (HIGH SPEED)" else "FLIGHT THRUSTERS ENGAGED")
            }
        }

        // Branch: Piloting Ornithopter vs On Foot
        var onRock: Boolean
        var inShade = false
        var prompt = ""

        if (inOrni) {
            updateOrnithopterFlight(dt)
            playerX = orniX; playerY = orniY + 1.0f; playerZ = orniZ
            WorldGen.sampleHeightAndRock(orniX, orniZ, sampleOut)
            onRock = sampleOut[1] > 0.34f
            inShade = true // Cockpit protects from sun & sandstorm!

            val groundGap = orniY - sampleOut[0]
            prompt = if (groundGap < 2.2f) "TAP [EXIT] TO DISMOUNT ORNITHOPTER" else ""

            if (pendingHarvest) {
                pendingHarvest = false
                if (groundGap < 3.5f) {
                    inOrni = false
                    orniVulture = false
                    orniVx = 0f; orniVy = 0f; orniVz = 0f
                    orniPitch = 0f; orniRoll = 0f
                    orniY = sampleOut[0]
                    playerX = orniX + cos(orniYaw) * 2.8f
                    playerZ = orniZ + sin(orniYaw) * 2.8f
                    playerY = WorldGen.getHeight(playerX, playerZ)
                    grounded = true
                    showToast("DISMOUNTED ORNITHOPTER")
                } else {
                    showToast("DESCEND CLOSE TO GROUND TO LAND & EXIT")
                }
            }
            pendingJump = false
            pendingAttack = false
        } else {
            val res = updateOnFoot(dt)
            onRock = res.first
            inShade = res.second
            prompt = res.third
        }

        updateTerrainIfNeeded(playerX, playerZ)

        // Update Thumpers & Nodes
        var activeThumper: WorldGen.WorldNode? = null
        for (i in nodes.size - 1 downTo 0) {
            val n = nodes[i]
            if (n.type == WorldGen.NodeType.THUMPER) {
                n.lifetime -= dt
                if (n.lifetime <= 0f) {
                    nodes.removeAt(i)
                    syncSnapshots()
                } else {
                    activeThumper = n
                }
                continue
            }
            if (!n.active) {
                n.respawnTimer -= dt
                if (n.respawnTimer <= 0f) {
                    n.active = true
                    syncSnapshots()
                }
                continue
            }
            if (!inOrni && n.type == WorldGen.NodeType.SHELTER) {
                val dx = playerX - n.x
                val dz = playerZ - n.z
                if (dx * dx + dz * dz < 32f) {
                    inShade = true
                    water = (water + dt * 14f).coerceAtMost(100f)
                    hp = (hp + dt * 8f).coerceAtMost(100f)
                }
            }
        }

        // Survival vitals (Stillsuit tier reduces heat & water drain!)
        val suitMul = when (stillsuitTier) {
            2 -> 0.65f
            3 -> 0.42f
            else -> 1.0f
        }
        val isDay = sunY > 0.05f
        if (inShade) {
            heat = (heat - dt * 20f).coerceAtLeast(0f)
            water = (water - dt * 0.20f * suitMul).coerceAtLeast(0f)
        } else {
            val sunHeatMul = if (isDay) 1.0f else 0.15f
            val heatGain = (if (inSprint) 2.6f else 1.05f) * sunHeatMul * suitMul + stormFactor * 2.2f
            heat = (heat + dt * heatGain).coerceAtMost(100f)
            val waterDrain = (0.58f + (if (inSprint) 0.95f else 0f) + (heat / 100f) * 1.15f) * suitMul
            water = (water - dt * waterDrain).coerceAtLeast(0f)
            if (stormFactor > 0.5f) {
                hp = (hp - dt * 3.8f * stormFactor).coerceAtLeast(0f)
            }
        }

        if (shieldOn) {
            suspensor = (suspensor - dt * 3.5f).coerceAtLeast(0f)
            if (suspensor <= 0.5f) {
                shieldOn = false
                showToast("HOLTZMAN SHIELD DEPLETED")
            }
        }

        if (water <= 0f) {
            triggerDeath("CLAIMED BY DEHYDRATION")
            return
        }
        if (hp <= 0f) {
            triggerDeath(if (stormFactor > 0.5f) "TORN APART BY CORIOLIS STORM" else "FALLEN IN COMBAT ON ARRAKIS")
            return
        }

        // Update Desert Raiders AI
        updateRaiders(dt)

        // Update Shai-Hulud Sandworm AI (Thumper distracts worm; Holtzman shield enrages worm on sand!)
        updateWorm(dt, onRock, activeThumper)

        if (shakeTime > 0f) shakeTime = max(0f, shakeTime - dt)
        publishHud(prompt, onRock, inShade, stormWarning)
    }

    private fun updateOrnithopterFlight(dt: Float) {
        // Yaw & Steering
        val yawTurn = inMoveX * (if (orniVulture) 1.55f else 1.85f) * dt
        orniYaw += yawTurn
        camYaw += yawTurn * 0.85f
        orniRoll += (-inMoveX * 26f - orniRoll) * (dt * 5.5f).coerceAtMost(1f)

        val fwdX = sin(orniYaw)
        val fwdZ = -cos(orniYaw)

        val throttle = (-inMoveY).coerceIn(-0.45f, 1f)
        val thrustHeld = inGlideHeld

        if (orniVulture) {
            // High-speed swept-wing Vulture Glide
            val targetSpeed = 52f + throttle * 16f
            val curHoriz = hypot(orniVx, orniVz)
            val nextSpeed = curHoriz + (targetSpeed - curHoriz) * (dt * 2.4f).coerceAtMost(1f)
            orniVx = fwdX * nextSpeed
            orniVz = fwdZ * nextSpeed
            val climb = if (thrustHeld) 6.5f else -2.6f - throttle * 2.5f
            orniVy += (climb - orniVy) * (dt * 3.2f).coerceAtMost(1f)
            orniPitch += ((if (thrustHeld) 10f else -8f) - orniPitch) * (dt * 4f).coerceAtMost(1f)
        } else {
            // Powered Dragonfly Flapping Wing Flight
            val targetSpeed = throttle * 36f
            orniVx += (fwdX * targetSpeed - orniVx) * (dt * 3.6f).coerceAtMost(1f)
            orniVz += (fwdZ * targetSpeed - orniVz) * (dt * 3.6f).coerceAtMost(1f)
            val targetVy = when {
                thrustHeld -> 14.5f
                throttle > 0.1f -> -0.4f
                else -> -3.8f
            }
            orniVy += (targetVy - orniVy) * (dt * 4.5f).coerceAtMost(1f)
            orniPitch += ((-throttle * 14f + (if (thrustHeld) 8f else 0f)) - orniPitch) * (dt * 5f).coerceAtMost(1f)
            orniWingPhase += dt * (if (thrustHeld) 34f else 22f)
        }

        val lim = WorldGen.WORLD_LIMIT
        orniX = (orniX + orniVx * dt).coerceIn(-lim, lim)
        orniZ = (orniZ + orniVz * dt).coerceIn(-lim, lim)
        val groundY = WorldGen.getHeight(orniX, orniZ)
        orniY = (orniY + orniVy * dt).coerceIn(groundY, groundY + 115f)
        if (orniY <= groundY + 0.05f) {
            orniY = groundY
            if (orniVy < 0f) orniVy = 0f
            orniVx *= (1f - dt * 4.5f).coerceAtLeast(0f)
            orniVz *= (1f - dt * 4.5f).coerceAtLeast(0f)
            orniVulture = false
        }
    }

    private fun updateOnFoot(dt: Float): Triple<Boolean, Boolean, String> {
        if (pendingJump) {
            pendingJump = false
            if (grounded) {
                velY = 11.2f
                grounded = false
            }
        }
        val gliding = !grounded && inGlideHeld && suspensor > 1f && velY < 1.2f
        if (gliding) {
            suspensor = (suspensor - dt * 19f).coerceAtLeast(0f)
        } else if (grounded && !shieldOn) {
            suspensor = (suspensor + dt * 30f).coerceAtMost(100f)
        }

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
                gliding -> 18.5f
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

        var inShade = false
        for (i in WorldGen.landmarks.indices) {
            val lm = WorldGen.landmarks[i]
            val dx = nextX - lm.x
            val dz = nextZ - lm.z
            val dSq = dx * dx + dz * dz
            val shadeR = if (lm.type == WorldGen.LandmarkType.ARCH) 6.5f else lm.radius + 4.4f
            if (dSq < shadeR * shadeR) inShade = true

            if (lm.type == WorldGen.LandmarkType.ARCH) continue
            val colR = when (lm.type) {
                WorldGen.LandmarkType.MESA -> lm.radius * 0.88f
                WorldGen.LandmarkType.WINDTRAP -> lm.radius * 1.0f
                else -> lm.radius * 0.85f
            } + 0.6f
            if (dSq < colR * colR && dSq > 1e-5f && playerY < lm.y + lm.height * 0.9f) {
                val d = sqrt(dSq)
                nextX = lm.x + (dx / d) * colR
                nextZ = lm.z + (dz / d) * colR
            }
        }
        playerX = nextX
        playerZ = nextZ

        val gravity = if (gliding) 3.6f else 23.0f
        velY -= gravity * dt
        if (gliding && velY < -2.1f) velY = -2.1f
        playerY += velY * dt

        WorldGen.sampleHeightAndRock(playerX, playerZ, sampleOut)
        val groundY = sampleOut[0]
        val onRock = sampleOut[1] > 0.34f
        if (playerY <= groundY) {
            playerY = groundY
            velY = 0f
            grounded = true
        }

        // Check proximity to parked Ornithopter first
        var nearOrni = false
        if (hasOrni) {
            val dx = playerX - orniX
            val dz = playerZ - orniZ
            if (dx * dx + dz * dz < 34f) nearOrni = true
        }

        // Find nearest harvestable node
        var nearby: WorldGen.WorldNode? = null
        var bestDistSq = 28f
        for (i in nodes.indices) {
            val n = nodes[i]
            if (!n.active || n.type == WorldGen.NodeType.SHELTER || n.type == WorldGen.NodeType.THUMPER) continue
            val dx = playerX - n.x
            val dz = playerZ - n.z
            val dSq = dx * dx + dz * dz
            if (dSq < bestDistSq) {
                bestDistSq = dSq
                nearby = n
            }
        }

        val prompt = when {
            nearOrni -> "TAP [USE] TO BOARD ORNITHOPTER"
            nearby?.type == WorldGen.NodeType.SPICE -> "TAP [USE] TO HARVEST SPICE MELANGE (+25)"
            nearby?.type == WorldGen.NodeType.DEW -> "TAP [USE] TO REAP DEW (+45% WATER)"
            nearby?.type == WorldGen.NodeType.SALVAGE -> "TAP [USE] TO SALVAGE ORNITHOPTER WRECK (+1)"
            else -> ""
        }

        // Context USE action (Board Ornithopter or Harvest Node)
        if (pendingHarvest) {
            pendingHarvest = false
            if (nearOrni) {
                inOrni = true
                shieldOn = false
                orniYaw = camYaw
                showToast("ORNITHOPTER ONLINE — HOLD [THRUST] TO LAUNCH, [VULTURE] TO GLIDE")
            } else if (nearby != null) {
                // Emit Cutteray harvest beam FX!
                beams.add(BeamFx(playerX, playerY + 1.35f, playerZ, nearby.x, nearby.y + 0.6f, nearby.z, 0.25f))
                nearby.active = false
                nearby.respawnTimer = 50f
                when (nearby.type) {
                    WorldGen.NodeType.SPICE -> {
                        spice += 25
                        if (spice > bestSpice) {
                            bestSpice = spice
                            onSaveBest(bestSpice)
                        }
                        wormThreat = (wormThreat + 0.18f).coerceAtMost(1f)
                        showToast("HARVESTED +25 SPICE MELANGE!")
                    }
                    WorldGen.NodeType.DEW -> {
                        water = (water + 45f).coerceAtMost(100f)
                        heat = (heat - 24f).coerceAtLeast(0f)
                        showToast("DEW REAPED — STILLSUIT REFILLED (+45% WATER)")
                    }
                    WorldGen.NodeType.SALVAGE -> {
                        salvage += 1
                        val hint = if (!hasOrni && salvage >= 4) "READY! OPEN [CRAFT] TO BUILD ORNITHOPTER!" else "SALVAGE +1 ($salvage/4 FOR ORNITHOPTER)"
                        showToast(hint)
                    }
                    else -> {}
                }
                syncSnapshots()
            }
        }

        // Combat Attack (Crysknife slash up close or Maula Dart beam at range)
        if (pendingAttack) {
            pendingAttack = false
            swingAnim = 1.0f
            var target: WorldGen.Raider? = null
            var bestD = 34f
            for (r in raiders) {
                if (!r.alive) continue
                val dx = r.x - playerX
                val dz = r.z - playerZ
                val d = hypot(dx, dz)
                if (d < bestD) {
                    bestD = d
                    target = r
                }
            }
            if (target != null) {
                val dmg = if (bestD < 4.5f) 55f else 34f
                target.hp -= dmg
                target.hitFlash = 0.22f
                beams.add(BeamFx(playerX, playerY + 1.4f, playerZ, target.x, target.y + 1.2f, target.z, 0.16f))
                if (target.hp <= 0f) {
                    target.alive = false
                    target.respawnTimer = 65f
                    salvage += 1
                    spice += 15
                    if (spice > bestSpice) {
                        bestSpice = spice
                        onSaveBest(bestSpice)
                    }
                    water = (water + 20f).coerceAtMost(100f)
                    syncSnapshots()
                    showToast("RAIDER DEFEATED! LOOTED +1 SALVAGE, +15 SPICE, +20% WATER")
                }
            } else {
                val tx = playerX + sin(camYaw) * 18f
                val tz = playerZ - cos(camYaw) * 18f
                beams.add(BeamFx(playerX, playerY + 1.4f, playerZ, tx, playerY + 1.3f, tz, 0.14f))
            }
        }

        return Triple(onRock, inShade, prompt)
    }

    private fun handleCraft(idx: Int) {
        val fwdX = sin(camYaw)
        val fwdZ = -cos(camYaw)
        when (idx) {
            // 0: Build or Summon Mk1 Scout Ornithopter
            0 -> {
                if (hasOrni) {
                    if (inOrni) {
                        showToast("ALREADY PILOTING YOUR ORNITHOPTER")
                        return
                    }
                    orniX = playerX + fwdX * 7.0f
                    orniZ = playerZ + fwdZ * 7.0f
                    orniY = WorldGen.getHeight(orniX, orniZ)
                    orniYaw = camYaw
                    orniVx = 0f; orniVy = 0f; orniVz = 0f
                    showToast("ORNITHOPTER RECALLED IN FRONT OF YOU!")
                } else if (salvage >= 4) {
                    salvage -= 4
                    hasOrni = true
                    orniX = playerX + fwdX * 7.5f
                    orniZ = playerZ + fwdZ * 7.5f
                    orniY = WorldGen.getHeight(orniX, orniZ)
                    orniYaw = camYaw
                    showToast("MK1 SCOUT ORNITHOPTER BUILT! WALK UP & TAP [USE] TO FLY!", 4.2f)
                } else {
                    showToast("NEED 4 SALVAGE FROM WRECKS ($salvage/4)")
                }
            }
            // 1: Deploy Stilltent (2 Salvage)
            1 -> {
                if (salvage >= 2) {
                    salvage -= 2
                    val tx = playerX + fwdX * 3.5f
                    val tz = playerZ + fwdZ * 3.5f
                    nodes.add(WorldGen.WorldNode(WorldGen.NodeType.SHELTER, tx, tz, WorldGen.getHeight(tx, tz)))
                    syncSnapshots()
                    showToast("STILLTENT DEPLOYED (STORM SHELTER & WATER REFILL)")
                } else {
                    showToast("NEED 2 SALVAGE FOR STILLTENT ($salvage/2)")
                }
            }
            // 2: Plant Thumper (1 Salvage)
            2 -> {
                if (salvage >= 1) {
                    salvage -= 1
                    val tx = playerX + fwdX * 3.0f
                    val tz = playerZ + fwdZ * 3.0f
                    nodes.add(WorldGen.WorldNode(WorldGen.NodeType.THUMPER, tx, tz, WorldGen.getHeight(tx, tz), lifetime = 26f))
                    syncSnapshots()
                    showToast("THUMPER PLANTED — DRAWING SHAI-HULUD FOR 26s!")
                } else {
                    showToast("NEED 1 SALVAGE TO CRAFT THUMPER ($salvage/1)")
                }
            }
            // 3: Upgrade Stillsuit (50 Spice)
            3 -> {
                if (stillsuitTier >= 3) {
                    showToast("STILLSUIT ALREADY AT MAX MK3 FREMEN GRADE")
                } else if (spice >= 50) {
                    spice -= 50
                    stillsuitTier++
                    showToast("STILLSUIT UPGRADED TO MK$stillsuitTier (REDUCED WATER & HEAT LOSS)")
                } else {
                    showToast("NEED 50 SPICE TO UPGRADE STILLSUIT ($spice/50)")
                }
            }
            // 4: Med-Injector & Water Refill (25 Spice)
            4 -> {
                if (spice >= 25) {
                    spice -= 25
                    hp = (hp + 55f).coerceAtMost(100f)
                    water = (water + 55f).coerceAtMost(100f)
                    heat = (heat - 30f).coerceAtLeast(0f)
                    showToast("MED-INJECTOR USED (+55% HP & +55% WATER)")
                } else {
                    showToast("NEED 25 SPICE FOR MED-INJECTOR ($spice/25)")
                }
            }
        }
    }

    private fun updateRaiders(dt: Float) {
        for (r in raiders) {
            if (!r.alive) {
                r.respawnTimer -= dt
                if (r.respawnTimer <= 0f) {
                    r.alive = true
                    r.hp = 100f
                    r.x = r.homeX; r.z = r.homeZ
                    r.y = WorldGen.getHeight(r.x, r.z)
                    syncSnapshots()
                }
                continue
            }
            if (r.hitFlash > 0f) r.hitFlash = (r.hitFlash - dt).coerceAtLeast(0f)

            val dx = playerX - r.x
            val dz = playerZ - r.z
            val dist = hypot(dx, dz)

            if (!inOrni && dist < 38f) {
                r.yawDeg = atan2(-dx, -dz) * (180f / PI.toFloat())
                if (dist > 11f) {
                    r.x += (dx / dist) * 4.5f * dt
                    r.z += (dz / dist) * 4.5f * dt
                    r.y = WorldGen.getHeight(r.x, r.z)
                    r.walkPhase += dt * 7.5f
                }
                r.fireCooldown -= dt
                if (r.fireCooldown <= 0f && dist < 28f) {
                    r.fireCooldown = 1.65f
                    beams.add(BeamFx(r.x, r.y + 1.45f, r.z, playerX, playerY + 1.25f, playerZ, 0.16f))
                    if (shieldOn) {
                        suspensor = (suspensor - 8f).coerceAtLeast(0f)
                        shakeTime = max(shakeTime, 0.14f)
                    } else {
                        hp = (hp - 11f).coerceAtLeast(0f)
                        shakeTime = max(shakeTime, 0.22f)
                    }
                }
            }
        }
    }

    private fun updateWorm(dt: Float, onRock: Boolean, activeThumper: WorldGen.WorldNode?) {
        val airborneSafe = inOrni && (orniY - WorldGen.getHeight(orniX, orniZ) > 4.5f)
        if (!wormActive) {
            if (onRock || airborneSafe) {
                wormThreat = (wormThreat - dt * 0.30f).coerceAtLeast(0f)
            } else {
                val shieldFrenzy = if (shieldOn) 0.34f else 0f
                val vibration = when {
                    inOrni -> 0.05f
                    !grounded -> 0.015f
                    inSprint -> 0.135f
                    moveSpeedNorm > 0.15f -> 0.058f
                    else -> -0.04f
                } + shieldFrenzy
                wormThreat = (wormThreat + vibration * dt).coerceIn(0f, 1f)
                if (wormThreat >= 0.99f) spawnWorm(activeThumper)
            }
            if (activeThumper != null && wormThreat > 0.2f) {
                wormThreat = (wormThreat - dt * 0.18f).coerceAtLeast(0f)
            }
        } else {
            wormTimer -= dt
            val targetX = activeThumper?.x ?: playerX
            val targetZ = activeThumper?.z ?: playerZ
            val toTX = targetX - wormX
            val toTZ = targetZ - wormZ
            val dist = hypot(toTX, toTZ).coerceAtLeast(0.01f)
            val turnRate = if (activeThumper != null) 2.2f else if (onRock || airborneSafe) 0.15f else 1.75f
            wormDirX += (toTX / dist - wormDirX) * (dt * turnRate).coerceAtMost(1f)
            wormDirZ += (toTZ / dist - wormDirZ) * (dt * turnRate).coerceAtMost(1f)
            val dLen = hypot(wormDirX, wormDirZ).coerceAtLeast(1e-4f)
            wormDirX /= dLen
            wormDirZ /= dLen

            wormX += wormDirX * 16.5f * dt
            wormZ += wormDirZ * 16.5f * dt

            if (activeThumper != null && dist < 4.5f) {
                activeThumper.lifetime = 0f
                wormActive = false
                wormThreat = 0.10f
                showToast("SHAI-HULUD SWALLOWED THE THUMPER & SUBMERGED!")
                return
            }

            val pDist = hypot(playerX - wormX, playerZ - wormZ)
            val pGround = WorldGen.getHeight(playerX, playerZ)
            if (WorldGen.rockFactor(wormX, wormZ) > 0.62f || wormTimer <= 0f) {
                wormActive = false
                wormThreat = 0.20f
                showToast("SHAI-HULUD SUBMERGED INTO THE DEEP ERG")
            } else if (!onRock && !airborneSafe && pDist < 4.2f && (playerY - pGround) < 5.2f) {
                triggerDeath("DEVOURED BY SHAI-HULUD")
                return
            }
            if (pDist < 36f) shakeTime = max(shakeTime, 0.25f)
        }
    }

    private fun spawnWorm(activeThumper: WorldGen.WorldNode?) {
        wormActive = true
        wormTimer = 16f
        val angle = camYaw + (Random.nextFloat() - 0.5f) * 1.5f
        wormX = playerX + sin(angle) * 58f
        wormZ = playerZ - cos(angle) * 58f
        val tx = activeThumper?.x ?: playerX
        val tz = activeThumper?.z ?: playerZ
        val dx = tx - wormX
        val dz = tz - wormZ
        val len = hypot(dx, dz).coerceAtLeast(1f)
        wormDirX = dx / len
        wormDirZ = dz / len
        shakeTime = 1.6f
        showToast("!! SHAI-HULUD BREACHING — REACH ROCK OR LAUNCH ORNITHOPTER !!", 3.6f)
    }

    private fun triggerDeath(reason: String) {
        dead = true
        deathReason = reason
        shakeTime = 0.8f
        publishHud("")
    }

    private fun publishHud(prompt: String, onRock: Boolean = true, inShade: Boolean = false, stormWarning: Boolean = false) {
        val orniGround = if (hasOrni) WorldGen.getHeight(orniX, orniZ) else 0f
        val spdKmh = (hypot(orniVx, orniVz) * 3.6f).roundToInt()
        hudState = HudState(
            started = started,
            dead = dead,
            deathReason = deathReason,
            hp = hp,
            water = water,
            heat = heat,
            suspensor = suspensor,
            shieldOn = shieldOn,
            stillsuitTier = stillsuitTier,
            inShade = inShade,
            onRock = onRock,
            stormFactor = stormFactor,
            stormWarning = stormWarning,
            wormThreat = wormThreat,
            wormActive = wormActive,
            wormX = wormX,
            wormZ = wormZ,
            spice = spice,
            bestSpice = bestSpice,
            salvage = salvage,
            hasOrni = hasOrni,
            inOrni = inOrni,
            orniVulture = orniVulture,
            orniX = orniX,
            orniZ = orniZ,
            orniAlt = (orniY - orniGround).coerceAtLeast(0f),
            orniSpeedKmh = spdKmh,
            playerX = playerX,
            playerZ = playerZ,
            camYaw = camYaw,
            regionName = WorldGen.getRegionName(playerX, playerZ),
            nearbyPrompt = prompt,
            toastText = toastText,
            fps = currentFps
        )
    }

    private fun updateTerrainIfNeeded(cx: Float, cz: Float) {
        val ixSnap = floor(cx / innerCell).toInt()
        val izSnap = floor(cz / innerCell).toInt()
        if (ixSnap != lastInnerX || izSnap != lastInnerZ) {
            lastInnerX = ixSnap
            lastInnerZ = izSnap
            innerVboIdx = 1 - innerVboIdx
            fillTerrainGrid(
                floats = innerFloats, vbuf = innerVBuf, vbo = innerVbos[innerVboIdx],
                n = innerN, cell = innerCell, centerX = ixSnap * innerCell, centerZ = izSnap * innerCell, isOuter = false
            )
            return
        }

        val oxSnap = (cx / outerCell).roundToInt()
        val ozSnap = (cz / outerCell).roundToInt()
        if (oxSnap != lastOuterX || ozSnap != lastOuterZ) {
            lastOuterX = oxSnap
            lastOuterZ = ozSnap
            outerVboIdx = 1 - outerVboIdx
            fillTerrainGrid(
                floats = outerFloats, vbuf = outerVBuf, vbo = outerVbos[outerVboIdx],
                n = outerN, cell = outerCell, centerX = oxSnap * outerCell, centerZ = ozSnap * outerCell, isOuter = true
            )
        }
    }

    private fun fillTerrainGrid(
        floats: FloatArray, vbuf: FloatBuffer, vbo: Int,
        n: Int, cell: Float, centerX: Float, centerZ: Float, isOuter: Boolean
    ) {
        val half = (n / 2) * cell
        val originX = centerX - half
        val originZ = centerZ - half

        var k = 0
        for (iz in 0 until n) {
            val wz = originZ + iz * cell
            for (ix in 0 until n) {
                val wx = originX + ix * cell
                WorldGen.sampleHeightAndRock(wx, wz, sampleOut)
                gridHeights[k] = sampleOut[0]
                gridRocks[k] = sampleOut[1]
                k++
            }
        }

        val invTwoCell = 2f * cell
        var idx = 0
        k = 0
        for (iz in 0 until n) {
            val wz = originZ + iz * cell
            val zPrev = if (iz > 0) iz - 1 else 0
            val zNext = if (iz < n - 1) iz + 1 else n - 1
            for (ix in 0 until n) {
                val wx = originX + ix * cell
                val xPrev = if (ix > 0) ix - 1 else 0
                val xNext = if (ix < n - 1) ix + 1 else n - 1

                val hL = gridHeights[iz * n + xPrev]
                val hR = gridHeights[iz * n + xNext]
                val hD = gridHeights[zPrev * n + ix]
                val hU = gridHeights[zNext * n + ix]
                var nx = hL - hR
                var ny = invTwoCell
                var nz = hD - hU
                val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
                nx /= len; ny /= len; nz /= len

                var wy = gridHeights[k]
                val rock = gridRocks[k]
                k++

                if (!isOuter) {
                    if (ix == 0 || ix == n - 1 || iz == 0 || iz == n - 1) wy -= 1.8f
                } else {
                    val dx = wx - centerX
                    val dz = wz - centerZ
                    val dSq = dx * dx + dz * dz
                    if (dSq < 2704f) {
                        val d = sqrt(dSq)
                        val t = ((52f - d) / 10f).coerceIn(0f, 1f)
                        wy -= 1.5f * t
                    }
                }

                val elevT = ((wy + 6f) / 16f).coerceIn(0f, 1f)
                val sr = 0.82f + elevT * 0.14f
                val sg = 0.52f + elevT * 0.17f
                val sb = 0.25f + elevT * 0.11f

                val rr = 0.36f + elevT * 0.10f
                val rg = 0.25f + elevT * 0.08f
                val rb = 0.17f + elevT * 0.06f

                floats[idx++] = wx; floats[idx++] = wy; floats[idx++] = wz
                floats[idx++] = nx; floats[idx++] = ny; floats[idx++] = nz
                floats[idx++] = sr * (1f - rock) + rr * rock
                floats[idx++] = sg * (1f - rock) + rg * rock
                floats[idx++] = sb * (1f - rock) + rb * rock
                floats[idx++] = rock
            }
        }

        vbuf.position(0)
        vbuf.put(floats, 0, idx)
        vbuf.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, idx * 4, vbuf)
    }

    private fun renderScene() {
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)

        val fwdX = sin(camYaw)
        val fwdZ = -cos(camYaw)
        val rightX = cos(camYaw)
        val rightZ = sin(camYaw)

        val shakeX = if (shakeTime > 0f) (Random.nextFloat() - 0.5f) * 0.34f * shakeTime else 0f
        val shakeY = if (shakeTime > 0f) (Random.nextFloat() - 0.5f) * 0.34f * shakeTime else 0f

        val camDist = if (inOrni) 12.8f else 6.0f
        val shoulder = if (inOrni) 0f else 0.72f
        val targetX = if (inOrni) orniX else playerX
        val targetY = if (inOrni) orniY + 1.8f else playerY + 1.85f
        val targetZ = if (inOrni) orniZ else playerZ

        val camX = targetX - fwdX * camDist * cos(camPitch) + rightX * shoulder + shakeX
        val camZ = targetZ - fwdZ * camDist * cos(camPitch) + rightZ * shoulder
        val desiredCamY = targetY + sin(camPitch) * camDist + shakeY
        val camY = max(desiredCamY, WorldGen.getHeight(camX, camZ) + 1.1f)

        val lookX = targetX + fwdX * 12f + rightX * (if (inOrni) 0f else 0.48f)
        val lookY = targetY - 0.25f - sin(camPitch) * 2.2f
        val lookZ = targetZ + fwdZ * 12f + rightZ * (if (inOrni) 0f else 0.48f)

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        val tanHalfFov = tan((fovDeg * 0.5f) * PI.toFloat() / 180f)
        val cullSlope = aspect * tanHalfFov * 1.28f + 0.32f

        fun inViewCone(wx: Float, wz: Float, maxDistSq: Float, margin: Float): Boolean {
            val dx = wx - camX
            val dz = wz - camZ
            if (dx * dx + dz * dz > maxDistSq) return false
            val fDot = dx * fwdX + dz * fwdZ
            if (fDot < -margin) return false
            val rDot = abs(dx * rightX + dz * rightZ)
            return rDot <= fDot * cullSlope + margin
        }

        // Dynamic Lighting & Fog from Sun elevation + Coriolis Sandstorm
        val dayT = ((sunY + 0.10f) / 0.55f).coerceIn(0f, 1f)
        val duskT = (1f - abs(sunY - 0.14f) * 3.8f).coerceIn(0f, 1f)

        var fogR = 0.12f + dayT * 0.74f + duskT * 0.14f
        var fogG = 0.13f + dayT * 0.46f + duskT * 0.04f
        var fogB = 0.22f + dayT * 0.15f
        // Sandstorm overrides fog into thick dusty ochre
        fogR = fogR * (1f - stormFactor) + 0.72f * stormFactor
        fogG = fogG * (1f - stormFactor) + 0.42f * stormFactor
        fogB = fogB * (1f - stormFactor) + 0.20f * stormFactor

        val fogStart = 72f - stormFactor * 56f
        val fogRange = 215f - stormFactor * 145f

        val sunR = (0.35f + dayT * 0.92f + duskT * 0.18f) * (1f - stormFactor * 0.45f)
        val sunG = (0.38f + dayT * 0.64f) * (1f - stormFactor * 0.50f)
        val sunB = (0.55f + dayT * 0.22f) * (1f - stormFactor * 0.55f)

        val ambR = 0.14f + dayT * 0.14f + stormFactor * 0.24f
        val ambG = 0.16f + dayT * 0.11f + stormFactor * 0.14f
        val ambB = 0.28f + dayT * 0.08f

        // 1. Opaque World Pass FIRST (Early-Z skips occluded sky pixels!)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glUseProgram(worldProg)
        GLES30.glUniform3f(uSunDir, sunX, sunY, sunZ)
        GLES30.glUniform3f(uCamPos, camX, camY, camZ)
        GLES30.glUniform3f(uFogColor, fogR, fogG, fogB)
        GLES30.glUniform1f(uFogStart, fogStart)
        GLES30.glUniform1f(uFogRange, fogRange)
        GLES30.glUniform3f(uSunColor, sunR, sunG, sunB)
        GLES30.glUniform3f(uAmbSky, ambR, ambG, ambB)
        GLES30.glUniform1f(uAlpha, 1.0f)

        // 1a. Dual-Tier Terrain
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)

        bindVertexAttribs(innerVbos[innerVboIdx])
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, innerIbo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, innerIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        bindVertexAttribs(outerVbos[outerVboIdx])
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, outerIbo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, outerIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        // 1b. Landmarks (including animated Windtrap turbine rotors!)
        for (i in WorldGen.landmarks.indices) {
            val lm = WorldGen.landmarks[i]
            if (!inViewCone(lm.x, lm.z, 84000f, lm.radius + 14f)) continue
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, lm.x, lm.y - 1.4f, lm.z)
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
                    // Rotating turbine blades on top of Windtrap
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, lm.x, lm.y - 1.4f + lm.height * 0.96f, lm.z)
                    Matrix.rotateM(modelMatrix, 0, elapsed * (65f + stormFactor * 160f), 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, lm.radius * 0.9f, lm.radius * 0.9f, lm.radius * 0.9f)
                    drawMesh(windtrapRotorMesh)
                }
            }
        }

        // 1c. World Nodes
        for (i in nodes.indices) {
            val n = nodes[i]
            if (!n.active) continue
            val maxD = when (n.type) {
                WorldGen.NodeType.SPICE, WorldGen.NodeType.SHELTER, WorldGen.NodeType.THUMPER -> 62500f
                WorldGen.NodeType.SALVAGE -> 30000f
                WorldGen.NodeType.DEW -> 16000f
            }
            if (!inViewCone(n.x, n.z, maxD, 8f)) continue

            when (n.type) {
                WorldGen.NodeType.SPICE -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, n.y - 0.1f, n.z)
                    drawMesh(spiceCraterMesh)

                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, n.y + 0.1f, n.z)
                    Matrix.rotateM(modelMatrix, 0, n.x * 5f, 0f, 1f, 0f)
                    drawMesh(spiceClusterMesh)

                    val ringLift = ((elapsed * 1.4f + n.x * 0.1f) % 4.5f)
                    val ringScale = 0.7f + ringLift * 0.22f
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, n.y + 1.0f + ringLift, n.z)
                    Matrix.rotateM(modelMatrix, 0, elapsed * 40f, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, ringScale, 1f, ringScale)
                    drawMesh(spiceRingMesh)
                }
                WorldGen.NodeType.DEW -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, n.y, n.z)
                    drawMesh(dewPlantMesh)
                    drawMesh(dewPodsMesh)
                }
                WorldGen.NodeType.SALVAGE -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, n.y - 0.1f, n.z)
                    Matrix.rotateM(modelMatrix, 0, n.x * 11f, 0f, 1f, 0f)
                    Matrix.rotateM(modelMatrix, 0, 10f, 0f, 0f, 1f)
                    drawMesh(salvageWreckMesh)
                }
                WorldGen.NodeType.SHELTER -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, n.y - 0.15f, n.z)
                    drawMesh(stilltentMesh)
                }
                WorldGen.NodeType.THUMPER -> {
                    val pound = abs(sin(elapsed * 4.5f)) * 0.28f
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, n.y - 0.1f + pound, n.z)
                    drawMesh(thumperMesh)
                }
            }
        }

        // 1d. Desert Raiders
        for (i in raiders.indices) {
            val r = raiders[i]
            if (!r.alive || !inViewCone(r.x, r.z, 25600f, 4f)) continue
            renderRaider(r)
        }

        // 1e. Articulated Fremen Survivor (hidden inside cockpit when flying)
        if (!inOrni) {
            renderCharacter()
        }

        // 1f. Player's Flyable Ornithopter (Opaque Fuselage + 4 Articulated Flapping Wings)
        if (hasOrni && inViewCone(orniX, orniZ, 90000f, 12f)) {
            renderOrnithopter(canopyPass = false)
        }

        // 1g. Shai-Hulud Sandworm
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

        // 1h. Batched Desert Dust (1 single draw call)
        renderBatchedDust(rightX, rightZ)

        // 2. Arrakis Sky Dome with Twin Moons LAST using Early-Z (GL_LEQUAL at z=1.0)
        var fx = lookX - camX; var fy = lookY - camY; var fz = lookZ - camZ
        val fLen = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-5f)
        fx /= fLen; fy /= fLen; fz /= fLen
        var rx = -fz; var ry = 0f; var rz = fx
        val rLen = sqrt(rx * rx + rz * rz).coerceAtLeast(1e-5f)
        rx /= rLen; rz /= rLen
        val ux = ry * fz - rz * fy
        val uy = rz * fx - rx * fz
        val uz = rx * fy - ry * fx

        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(skyProg)
        GLES30.glUniform3f(uSkyFwd, fx, fy, fz)
        GLES30.glUniform3f(uSkyRight, rx, ry, rz)
        GLES30.glUniform3f(uSkyUp, ux, uy, uz)
        GLES30.glUniform1f(uSkyAspect, aspect)
        GLES30.glUniform1f(uSkyTanHalfFov, tanHalfFov)
        GLES30.glUniform3f(uSkySunDir, sunX, sunY, sunZ)
        GLES30.glUniform1f(uSkyStorm, stormFactor)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)

        // 3. Translucent FX Pass (Ornithopter Canopy, Holtzman Shield Dome, Cutteray/Maula Beams)
        GLES30.glDepthFunc(GLES30.GL_LESS)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glUseProgram(worldProg)

        if (hasOrni && inViewCone(orniX, orniZ, 90000f, 12f)) {
            GLES30.glUniform1f(uAlpha, 0.52f)
            renderOrnithopter(canopyPass = true)
        }

        if (!inOrni && shieldOn) {
            val pulse = 0.24f + sin(elapsed * 7.5f) * 0.05f
            GLES30.glUniform1f(uAlpha, pulse)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, playerX, playerY, playerZ)
            Matrix.rotateM(modelMatrix, 0, elapsed * 40f, 0f, 1f, 0f)
            drawMesh(shieldDomeMesh)
        }

        if (beams.isNotEmpty()) {
            GLES30.glUniform1f(uAlpha, 0.88f)
            for (i in beams.indices) {
                val bm = beams[i]
                val dx = bm.x1 - bm.x0
                val dy = bm.y1 - bm.y0
                val dz = bm.z1 - bm.z0
                val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.05f)
                val yaw = atan2(-dx, -dz) * (180f / PI.toFloat())
                val pitch = atan2(dy, hypot(dx, dz)) * (180f / PI.toFloat())
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, bm.x0, bm.y0, bm.z0)
                Matrix.rotateM(modelMatrix, 0, yaw, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, pitch, 1f, 0f, 0f)
                Matrix.scaleM(modelMatrix, 0, 1f, 1f, len)
                drawMesh(beamMesh)
            }
        }

        GLES30.glUniform1f(uAlpha, 1.0f)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDepthMask(true)
    }

    private fun renderOrnithopter(canopyPass: Boolean) {
        val groundY = WorldGen.getHeight(orniX, orniZ)
        val alt = (orniY - groundY).coerceAtLeast(0f)

        if (!canopyPass) {
            // Ground shadow
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, orniX, groundY + 0.12f, orniZ)
            val shScale = (3.4f - alt * 0.04f).coerceIn(1.2f, 3.4f)
            Matrix.scaleM(modelMatrix, 0, shScale, 1f, shScale * 1.4f)
            drawMesh(shadowMesh)
        }

        // Root Ornithopter transform
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, orniX, orniY, orniZ)
        Matrix.rotateM(modelMatrix, 0, -orniYaw * (180f / PI.toFloat()), 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, orniPitch, 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, orniRoll, 0f, 0f, 1f)
        System.arraycopy(modelMatrix, 0, savedMatrix, 0, 16)

        if (canopyPass) {
            drawMesh(orniCanopyMesh)
            return
        }

        drawMesh(orniBodyMesh)

        // 4 Articulated Mechanical Dragonfly Wings (Front L/R + Rear L/R)
        val isFlying = inOrni && alt > 0.3f
        val sweepDeg = if (orniVulture) 34f else if (!isFlying) 48f else 0f
        val wingConfigs = arrayOf(
            floatArrayOf(0.88f, 1.72f, -0.35f, 1f, 0f),
            floatArrayOf(-0.88f, 1.72f, -0.35f, -1f, 0f),
            floatArrayOf(0.88f, 1.70f, 0.92f, 1f, 1.4f),
            floatArrayOf(-0.88f, 1.70f, 0.92f, -1f, 1.4f)
        )
        for (wc in wingConfigs) {
            val side = wc[3]
            val flapDeg = when {
                !isFlying -> -6f
                orniVulture -> -4f + sin(elapsed * 6f + wc[4]) * 1.8f
                else -> sin(orniWingPhase + wc[4]) * 24f
            }
            System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
            Matrix.translateM(modelMatrix, 0, wc[0], wc[1], wc[2])
            Matrix.rotateM(modelMatrix, 0, -side * sweepDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, side * flapDeg, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, side, 1f, 1f)
            drawMesh(orniWingMesh)
        }
    }

    private fun renderRaider(r: WorldGen.Raider) {
        val stride = sin(r.walkPhase)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, r.x, r.y + 0.08f, r.z)
        drawMesh(shadowMesh)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, r.x, r.y + 0.90f, r.z)
        Matrix.rotateM(modelMatrix, 0, r.yawDeg, 0f, 1f, 0f)
        System.arraycopy(modelMatrix, 0, savedMatrix, 0, 16)
        drawMesh(raiderTorsoMesh)

        System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, 0.67f, 0f)
        drawMesh(raiderHeadMesh)

        for (side in floatArrayOf(-1f, 1f)) {
            System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
            Matrix.translateM(modelMatrix, 0, side * 0.30f, 0.54f, 0f)
            Matrix.rotateM(modelMatrix, 0, if (side > 0f) 38f else stride * 20f, 1f, 0f, 0f)
            drawMesh(upperArmMesh)
            Matrix.translateM(modelMatrix, 0, 0f, -0.32f, 0f)
            drawMesh(forearmMesh)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, r.x, r.y, r.z)
            Matrix.rotateM(modelMatrix, 0, r.yawDeg, 0f, 1f, 0f)
            Matrix.translateM(modelMatrix, 0, side * 0.14f, 0.90f, 0f)
            Matrix.rotateM(modelMatrix, 0, stride * side * 24f, 1f, 0f, 0f)
            drawMesh(thighMesh)
            Matrix.translateM(modelMatrix, 0, 0f, -0.45f, 0f)
            drawMesh(shinBootMesh)
        }
    }

    private fun renderBatchedDust(rightX: Float, rightZ: Float) {
        var idx = 0
        val sz = 0.08f + stormFactor * 0.09f
        for (i in 0 until dustCount) {
            val px = dustPos[i * 3]
            val py = dustPos[i * 3 + 1]
            val pz = dustPos[i * 3 + 2]
            dustFloats[idx++] = px - rightX * sz; dustFloats[idx++] = py - sz * 0.5f; dustFloats[idx++] = pz - rightZ * sz
            dustFloats[idx++] = 0f; dustFloats[idx++] = 1f; dustFloats[idx++] = 0f
            dustFloats[idx++] = 0.94f; dustFloats[idx++] = 0.74f; dustFloats[idx++] = 0.48f; dustFloats[idx++] = 3f

            dustFloats[idx++] = px + rightX * sz; dustFloats[idx++] = py - sz * 0.5f; dustFloats[idx++] = pz + rightZ * sz
            dustFloats[idx++] = 0f; dustFloats[idx++] = 1f; dustFloats[idx++] = 0f
            dustFloats[idx++] = 0.94f; dustFloats[idx++] = 0.74f; dustFloats[idx++] = 0.48f; dustFloats[idx++] = 3f

            dustFloats[idx++] = px; dustFloats[idx++] = py + sz * 0.7f; dustFloats[idx++] = pz
            dustFloats[idx++] = 0f; dustFloats[idx++] = 1f; dustFloats[idx++] = 0f
            dustFloats[idx++] = 0.94f; dustFloats[idx++] = 0.74f; dustFloats[idx++] = 0.48f; dustFloats[idx++] = 3f
        }

        dustVBuf.position(0)
        dustVBuf.put(dustFloats)
        dustVBuf.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, dustVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, dustFloats.size * 4, dustVBuf)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
        bindVertexAttribs(dustVbo)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, dustCount * 3)
    }

    private fun renderCharacter() {
        val groundY = WorldGen.getHeight(playerX, playerZ)
        val heightAbove = (playerY - groundY).coerceAtLeast(0f)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, playerX, groundY + 0.08f, playerZ)
        val shScale = (1f - heightAbove * 0.06f).coerceIn(0.32f, 1f)
        Matrix.scaleM(modelMatrix, 0, shScale, 1f, shScale)
        drawMesh(shadowMesh)

        val bob = if (grounded) sin(walkCycle * 2f) * 0.055f * moveSpeedNorm else 0f
        val stride = sin(walkCycle)
        val strideCos = cos(walkCycle)
        val lean = if (!grounded && inGlideHeld) 22f else moveSpeedNorm * 11f

        fun setRoot() {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, playerX, playerY + bob, playerZ)
            Matrix.rotateM(modelMatrix, 0, charYawDeg, 0f, 1f, 0f)
        }

        setRoot()
        Matrix.translateM(modelMatrix, 0, 0f, 0.90f, 0f)
        Matrix.rotateM(modelMatrix, 0, -lean, 1f, 0f, 0f)
        System.arraycopy(modelMatrix, 0, savedMatrix, 0, 16)
        drawMesh(torsoMesh)

        System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, 0.67f, 0f)
        Matrix.rotateM(modelMatrix, 0, lean * 0.6f, 1f, 0f, 0f)
        drawMesh(headHoodMesh)

        System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, 0.36f, 0.22f)
        drawMesh(backpackMesh)

        val capeWind = stormFactor * 26f
        val cape1 = 15f + moveSpeedNorm * 28f + capeWind + (if (!grounded) 18f else 0f) + sin(elapsed * 6.5f) * 6f
        val cape2 = 8f + moveSpeedNorm * 16f + capeWind * 0.5f + sin(elapsed * 6.5f - 1.2f) * 10f
        System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, 0.62f, 0.14f)
        Matrix.rotateM(modelMatrix, 0, cape1, 1f, 0f, 0f)
        drawMesh(capeUpperMesh)
        Matrix.translateM(modelMatrix, 0, 0f, -0.55f, 0.06f)
        Matrix.rotateM(modelMatrix, 0, cape2, 1f, 0f, 0f)
        drawMesh(capeLowerMesh)

        for (side in floatArrayOf(-1f, 1f)) {
            var armSwing = if (grounded) stride * side * 34f * moveSpeedNorm else -25f
            if (side > 0f && swingAnim > 0f) armSwing += sin(swingAnim * PI.toFloat()) * 85f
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

            if (side > 0f) {
                Matrix.translateM(modelMatrix, 0, 0f, -0.30f, -0.04f)
                drawMesh(crysknifeMesh)
            }
        }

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
    gl_Position = vec4(aPos, 1.0, 1.0);
}
"""

        private const val SKY_FS = """#version 300 es
precision mediump float;
in vec2 vNdc;
uniform vec3 uFwd;
uniform vec3 uRight;
uniform vec3 uUp;
uniform float uAspect;
uniform float uTanHalfFov;
uniform vec3 uSunDir;
uniform float uStorm;
out vec4 fragColor;

void main() {
    vec3 dir = normalize(uFwd + uRight * (vNdc.x * uAspect * uTanHalfFov) + uUp * (vNdc.y * uTanHalfFov));
    float h = clamp(dir.y, 0.0, 1.0);
    vec3 L = normalize(uSunDir);
    float dayT = clamp((L.y + 0.12) / 0.55, 0.0, 1.0);

    vec3 dayHoriz = vec3(0.92, 0.64, 0.37);
    vec3 dayMid   = vec3(0.75, 0.45, 0.27);
    vec3 dayZen   = vec3(0.20, 0.27, 0.44);

    vec3 nitHoriz = vec3(0.16, 0.14, 0.24);
    vec3 nitZen   = vec3(0.03, 0.05, 0.12);

    vec3 horiz = mix(nitHoriz, dayHoriz, dayT);
    vec3 mid   = mix(nitHoriz * 0.7, dayMid, dayT);
    vec3 zen   = mix(nitZen, dayZen, dayT);

    vec3 sky = mix(horiz, mid, smoothstep(0.0, 0.25, h));
    sky = mix(sky, zen, smoothstep(0.18, 0.85, h));

    // Arrakis Sun
    float sunDot = max(dot(dir, L), 0.0);
    float sunDisc = smoothstep(0.9965, 0.9985, sunDot) * smoothstep(-0.04, 0.08, L.y);
    float sunHalo = (pow(sunDot, 14.0) * 0.46 + pow(sunDot, 96.0) * 0.75) * dayT;
    sky += vec3(1.0, 0.82, 0.50) * sunHalo + vec3(1.0, 0.96, 0.84) * sunDisc;

    // Arrakis Twin Moons (First Moon & Muad'Dib Second Moon)
    vec3 m1Dir = normalize(vec3(-0.56, 0.44, -0.70));
    float m1 = smoothstep(0.9920, 0.9935, dot(dir, m1Dir));
    float m1Shadow = smoothstep(0.9930, 0.9950, dot(dir, normalize(m1Dir + vec3(0.035, 0.015, 0.0))));
    vec3 m2Dir = normalize(vec3(-0.34, 0.62, -0.70));
    float m2 = smoothstep(0.9972, 0.9980, dot(dir, m2Dir));
    float moonVis = (1.0 - uStorm * 0.85) * (0.45 + (1.0 - dayT) * 0.65);
    sky += vec3(0.90, 0.84, 0.74) * clamp(m1 - m1Shadow * 0.65, 0.0, 1.0) * moonVis;
    sky += vec3(0.84, 0.76, 0.68) * m2 * moonVis * 0.85;

    // Horizon dust band + Coriolis sandstorm shroud
    float dustBand = exp(-abs(dir.y) * 8.0) * (0.26 + uStorm * 0.45);
    sky = mix(sky, mix(horiz, vec3(0.76, 0.44, 0.21), uStorm), dustBand);
    sky = mix(sky, vec3(0.70, 0.40, 0.19), uStorm * 0.78);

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

out highp vec3 vWorldPos;
out mediump vec3 vNormal;
out mediump vec3 vColor;
out mediump float vMat;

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
precision mediump float;

in highp vec3 vWorldPos;
in mediump vec3 vNormal;
in mediump vec3 vColor;
in mediump float vMat;

uniform mediump vec3 uSunDir;
uniform highp vec3 uCamPos;
uniform mediump vec3 uFogColor;
uniform mediump float uFogStart;
uniform mediump float uFogRange;
uniform mediump vec3 uSunColor;
uniform mediump vec3 uAmbSky;
uniform mediump float uAlpha;

out vec4 fragColor;

void main() {
    vec3 N = normalize(vNormal);
    vec3 L = normalize(uSunDir);
    highp vec3 toCam = uCamPos - vWorldPos;
    float dist = length(toCam);
    vec3 V = vec3(toCam / max(dist, 0.001));
    vec3 baseCol = vColor;

    // Emissive materials (Spice, Eyes of Ibad, Holtzman Shield, Beams, Thumper)
    if (vMat > 2.5) {
        float fresnel = pow(1.0 - max(dot(N, V), 0.0), 2.2);
        float fogE = clamp((dist - uFogStart) / max(uFogRange, 10.0), 0.0, 0.72);
        vec3 em = baseCol * (1.25 + fresnel * 0.55);
        fragColor = vec4(mix(em, uFogColor, fogE), uAlpha);
        return;
    }

    float specStrength = 0.14;
    float specPower = 20.0;
    float rimBoost = 0.18;

    if (vMat < 0.99 && dist < 95.0) {
        // Wind-carved sand ripples + subtle crystalline sand glint
        float sandMask = (1.0 - clamp(vMat, 0.0, 1.0)) * (1.0 - dist / 95.0);
        highp float p1 = vWorldPos.x * 2.5 + vWorldPos.z * 1.45;
        highp float p2 = vWorldPos.x * 0.7 - vWorldPos.z * 1.1;
        float r1 = sin(p1) * 0.75 + sin(p2 * 3.1) * 0.25;
        N = normalize(N + vec3(r1 * 0.085, 0.0, r1 * 0.035) * sandMask);
        baseCol *= (1.0 + r1 * 0.032 * sandMask);
        specStrength = mix(0.08, 0.34, sandMask);
        specPower = 38.0;
    } else if (vMat > 0.15 && vMat < 1.35) {
        // Stratified sandstone canyon bands
        float rockMask = clamp(vMat, 0.0, 1.0);
        float strata = sin(float(vWorldPos.y) * 2.8) * 0.65 + sin(float(vWorldPos.y) * 7.5) * 0.35;
        baseCol *= mix(1.0, 0.88 + strata * 0.13, rockMask);
    } else if (vMat > 1.35 && vMat < 1.85) {
        // Metallic armor, Ornithopter hull & Stillsuit plates
        specStrength = 0.52;
        specPower = 48.0;
        rimBoost = 0.36;
    }

    float ndl = max(dot(N, L), 0.0);
    float skyFill = max(N.y * 0.5 + 0.5, 0.0);
    float sandBounce = max(-N.y * 0.5 + 0.5, 0.0);
    float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0) * rimBoost;

    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), specPower) * specStrength * ndl;

    vec3 ambient = uAmbSky * skyFill + vec3(0.42, 0.24, 0.12) * sandBounce;
    vec3 direct = uSunColor * ndl;
    vec3 lit = baseCol * (ambient * 0.62 + direct * 0.96) + uSunColor * (spec + rim * 0.32);

    lit = (lit * (2.2 * lit + 0.04)) / (lit * (2.15 * lit + 0.56) + 0.12);

    float fog = clamp((dist - uFogStart) / max(uFogRange, 10.0), 0.0, 1.0);
    fog = fog * fog;
    fragColor = vec4(mix(lit, uFogColor, fog), uAlpha);
}
"""
    }
}
