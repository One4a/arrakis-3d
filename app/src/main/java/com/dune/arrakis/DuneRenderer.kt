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
        val water: Float = 100f,
        val heat: Float = 10f,
        val suspensor: Float = 100f,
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
        val regionName: String = "HAGGA SOUTH BASIN",
        val nearbyPrompt: String = "",
        val toastText: String = ""
    )

    @Volatile var hudState = HudState(bestSpice = initialBest)
        private set

    @Volatile var nodesSnapshot: List<WorldGen.WorldNode> = emptyList()
        private set

    // Multi-touch inputs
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

    private var camYaw = 0f
    private var camPitch = 0.22f
    private var aspect = 1.77f
    private val fovDeg = 60f

    private var water = 100f
    private var heat = 10f
    private var suspensor = 100f
    private var spice = 0
    private var bestSpice = initialBest
    private var salvage = 0
    private var wormThreat = 0f
    private var toastText = ""
    private var toastTimer = 0f
    private var shakeTime = 0f
    private var elapsed = 0f
    private var lastFrameNs = 0L

    // Shai-Hulud state
    private var wormActive = false
    private var wormX = 0f
    private var wormZ = 0f
    private var wormDirX = 0f
    private var wormDirZ = -1f
    private var wormTimer = 0f

    private val nodes = WorldGen.createInitialNodes()

    // Wind-blown sand dust
    private val dustCount = 48
    private val dustPos = FloatArray(dustCount * 3)

    // Matrices
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val savedMatrix = FloatArray(16)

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

    // Dual-Tier LOD Terrain (Inner detail 44x44 + Outer horizon 36x36 = ~560m visible span!)
    private val innerN = 44
    private val innerCell = 2.8f
    private val innerVertCount = innerN * innerN
    private val innerIndexCount = (innerN - 1) * (innerN - 1) * 6
    private val innerFloats = FloatArray(innerVertCount * 10)
    private lateinit var innerVBuf: FloatBuffer
    private var innerVbo = 0
    private var innerIbo = 0
    private var lastInnerX = Int.MIN_VALUE
    private var lastInnerZ = Int.MIN_VALUE

    private val outerN = 36
    private val outerCell = 16.0f
    private val outerVertCount = outerN * outerN
    private val outerIndexCount = (outerN - 1) * (outerN - 1) * 6
    private val outerFloats = FloatArray(outerVertCount * 10)
    private lateinit var outerVBuf: FloatBuffer
    private var outerVbo = 0
    private var outerIbo = 0
    private var lastOuterX = Int.MIN_VALUE
    private var lastOuterZ = Int.MIN_VALUE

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
    private lateinit var suspensorFlareMesh: Mesh
    private lateinit var shadowMesh: Mesh

    private lateinit var mesaMesh: Mesh
    private lateinit var cragMesh: Mesh
    private lateinit var archMesh: Mesh
    private lateinit var windtrapMesh: Mesh
    private lateinit var spiceCraterMesh: Mesh
    private lateinit var spiceClusterMesh: Mesh
    private lateinit var spiceRingMesh: Mesh
    private lateinit var dewPlantMesh: Mesh
    private lateinit var dewPodsMesh: Mesh
    private lateinit var salvageWreckMesh: Mesh
    private lateinit var stilltentMesh: Mesh
    private lateinit var wormSegMesh: Mesh
    private lateinit var wormHeadMesh: Mesh
    private lateinit var dustMoteMesh: Mesh

    private val sunX = 0.50f
    private val sunY = 0.36f
    private val sunZ = -0.78f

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

        // Sky shader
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

        // World shader
        worldProg = buildProgram(WORLD_VS, WORLD_FS)
        uMvp = GLES30.glGetUniformLocation(worldProg, "uMVP")
        uModel = GLES30.glGetUniformLocation(worldProg, "uModel")
        uSunDir = GLES30.glGetUniformLocation(worldProg, "uSunDir")
        uCamPos = GLES30.glGetUniformLocation(worldProg, "uCamPos")

        // Dual-Tier Terrain Buffers
        val tIds = IntArray(4)
        GLES30.glGenBuffers(4, tIds, 0)
        innerVbo = tIds[0]; innerIbo = tIds[1]
        outerVbo = tIds[2]; outerIbo = tIds[3]

        innerVBuf = ByteBuffer.allocateDirect(innerFloats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, innerVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, innerFloats.size * 4, null, GLES30.GL_DYNAMIC_DRAW)
        uploadGridIndices(innerIbo, innerN)

        outerVBuf = ByteBuffer.allocateDirect(outerFloats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, outerVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, outerFloats.size * 4, null, GLES30.GL_DYNAMIC_DRAW)
        uploadGridIndices(outerIbo, outerN)

        // Build sculpted meshes
        torsoMesh = createMesh(MeshBuilder.buildTorso())
        headHoodMesh = createMesh(MeshBuilder.buildHeadHood())
        shoulderMesh = createMesh(MeshBuilder.buildShoulderPad())
        upperArmMesh = createMesh(MeshBuilder.buildLimb(0.32f, 0.082f, 0.068f, 0.44f, 0.36f, 0.25f))
        forearmMesh = createMesh(MeshBuilder.buildLimb(0.30f, 0.066f, 0.052f, 0.22f, 0.23f, 0.25f))
        thighMesh = createMesh(MeshBuilder.buildLimb(0.45f, 0.115f, 0.092f, 0.16f, 0.17f, 0.19f))
        shinBootMesh = createMesh(MeshBuilder.buildBootShin(0.47f))
        backpackMesh = createMesh(MeshBuilder.buildBackpack())
        capeUpperMesh = createMesh(MeshBuilder.buildCapeUpper())
        capeLowerMesh = createMesh(MeshBuilder.buildCapeLower())
        suspensorFlareMesh = createMesh(MeshBuilder.buildSuspensorFlare())
        shadowMesh = createMesh(MeshBuilder.buildDisc(0.92f, 14, 0.14f, 0.08f, 0.04f, 2f))

        mesaMesh = createMesh(MeshBuilder.buildMesa())
        cragMesh = createMesh(MeshBuilder.buildCrag())
        archMesh = createMesh(MeshBuilder.buildRockArch())
        windtrapMesh = createMesh(MeshBuilder.buildWindtrapTower())
        spiceCraterMesh = createMesh(MeshBuilder.buildSpiceCrater())
        spiceClusterMesh = createMesh(MeshBuilder.buildSpiceCluster())
        spiceRingMesh = createMesh(MeshBuilder.buildSpiceRing())
        dewPlantMesh = createMesh(MeshBuilder.buildDewPlant())
        dewPodsMesh = createMesh(MeshBuilder.buildDewPods())
        salvageWreckMesh = createMesh(MeshBuilder.buildCrashedOrnithopter())
        stilltentMesh = createMesh(MeshBuilder.buildStilltent())
        wormSegMesh = createMesh(MeshBuilder.buildWormSegment())
        wormHeadMesh = createMesh(MeshBuilder.buildWormMaw())
        dustMoteMesh = createMesh(MeshBuilder.buildDustMote())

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
        playerZ = 4f
        playerY = WorldGen.getHeight(playerX, playerZ)
        velY = 0f
        grounded = true
        camYaw = 0f
        camPitch = 0.22f
        charYawDeg = 0f
        water = 100f
        heat = 10f
        suspensor = 100f
        wormThreat = 0f
        wormActive = false
        shakeTime = 0f
        toastText = if (startGame) "EXPLORE ARRAKIS • HOLD GLIDE OVER DUNES • WATCH WORM SIGN" else ""
        toastTimer = 4.5f
        lastInnerX = Int.MIN_VALUE
        lastOuterX = Int.MIN_VALUE
        nodesSnapshot = nodes.toList()
        publishHud("")
    }

    private fun initDust() {
        for (i in 0 until dustCount) {
            dustPos[i * 3] = playerX + (Random.nextFloat() - 0.5f) * 34f
            dustPos[i * 3 + 1] = playerY + Random.nextFloat() * 7f
            dustPos[i * 3 + 2] = playerZ + (Random.nextFloat() - 0.5f) * 34f
        }
    }

    private fun showToast(msg: String, duration: Float = 2.6f) {
        toastText = msg
        toastTimer = duration
    }

    private fun updateGame(dt: Float) {
        elapsed += dt

        // Wind-blown sand dust particles
        for (i in 0 until dustCount) {
            val base = i * 3
            dustPos[base] += 4.6f * dt
            dustPos[base + 2] += 1.6f * dt
            if (hypot(dustPos[base] - playerX, dustPos[base + 2] - playerZ) > 22f) {
                dustPos[base] = playerX + (Random.nextFloat() - 0.5f) * 36f
                dustPos[base + 2] = playerZ + (Random.nextFloat() - 0.5f) * 36f
                dustPos[base + 1] = WorldGen.getHeight(dustPos[base], dustPos[base + 2]) + 0.5f + Random.nextFloat() * 5.5f
            }
        }

        if (!started) {
            camYaw += dt * 0.12f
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

        // Camera orbit
        val dyaw = pendingYawDelta
        val dpitch = pendingPitchDelta
        pendingYawDelta = 0f
        pendingPitchDelta = 0f
        camYaw += dyaw
        camPitch = (camPitch + dpitch).coerceIn(-0.18f, 0.90f)

        // Jump & Suspensor Belt Glide
        if (pendingJump) {
            pendingJump = false
            if (grounded) {
                velY = 11.0f
                grounded = false
            }
        }
        val gliding = !grounded && inGlideHeld && suspensor > 1f && velY < 1.2f
        if (gliding) {
            suspensor = (suspensor - dt * 20f).coerceAtLeast(0f)
        } else if (grounded) {
            suspensor = (suspensor + dt * 32f).coerceAtMost(100f)
        }

        // Movement relative to camera yaw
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
                gliding -> 18.2f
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

        // Solid collision against mesas, crags, and windtrap bases (arches are pass-through!)
        for (lm in WorldGen.landmarks) {
            if (lm.type == WorldGen.LandmarkType.ARCH) continue
            val dx = nextX - lm.x
            val dz = nextZ - lm.z
            val colR = when (lm.type) {
                WorldGen.LandmarkType.MESA -> lm.radius * 0.88f
                WorldGen.LandmarkType.WINDTRAP -> lm.radius * 1.0f
                else -> lm.radius * 0.85f
            } + 0.6f
            val dSq = dx * dx + dz * dz
            if (dSq < colR * colR && dSq > 1e-5f) {
                val baseH = WorldGen.getHeight(lm.x, lm.z)
                if (playerY < baseH + lm.height * 0.9f) {
                    val d = sqrt(dSq)
                    nextX = lm.x + (dx / d) * colR
                    nextZ = lm.z + (dz / d) * colR
                }
            }
        }
        playerX = nextX
        playerZ = nextZ

        // Vertical physics
        val gravity = if (gliding) 3.6f else 23.0f
        velY -= gravity * dt
        if (gliding && velY < -2.1f) velY = -2.1f
        playerY += velY * dt

        val groundY = WorldGen.getHeight(playerX, playerZ)
        if (playerY <= groundY) {
            playerY = groundY
            velY = 0f
            grounded = true
        }

        updateTerrainIfNeeded()

        // Biome & shade checks
        val onRock = WorldGen.rockFactor(playerX, playerZ) > 0.34f
        var inShade = false
        for (lm in WorldGen.landmarks) {
            val shadeR = if (lm.type == WorldGen.LandmarkType.ARCH) 6.5f else lm.radius + 4.0f
            if (hypot(playerX - lm.x, playerZ - lm.z) < shadeR) {
                inShade = true
                break
            }
        }
        for (n in nodes) {
            if (n.type == WorldGen.NodeType.SHELTER && hypot(playerX - n.x, playerZ - n.z) < 5.5f) {
                inShade = true
                water = (water + dt * 12f).coerceAtMost(100f)
            }
        }

        // Hydration & heat
        if (inShade) {
            heat = (heat - dt * 18f).coerceAtLeast(0f)
            water = (water - dt * 0.25f).coerceAtLeast(0f)
        } else {
            val heatGain = if (sprinting) 2.8f else 1.15f
            heat = (heat + dt * heatGain).coerceAtMost(100f)
            val waterDrain = 0.65f + (if (sprinting) 1.1f else 0f) + (heat / 100f) * 1.2f
            water = (water - dt * waterDrain).coerceAtLeast(0f)
        }

        if (water <= 0f) {
            triggerDeath("CLAIMED BY DEHYDRATION")
            return
        }

        // Nodes proximity & harvest
        var nearby: WorldGen.WorldNode? = null
        var bestDist = 5.0f
        for (n in nodes) {
            if (!n.active) {
                n.respawnTimer -= dt
                if (n.respawnTimer <= 0f) n.active = true
                continue
            }
            if (n.type == WorldGen.NodeType.SHELTER) continue
            val d = hypot(playerX - n.x, playerZ - n.z)
            if (d < bestDist) {
                bestDist = d
                nearby = n
            }
        }

        val prompt = when (nearby?.type) {
            WorldGen.NodeType.SPICE -> "TAP [USE] TO HARVEST SPICE MELANGE (+25)"
            WorldGen.NodeType.DEW -> "TAP [USE] TO COLLECT DEW (+45% WATER)"
            WorldGen.NodeType.SALVAGE -> "TAP [USE] TO SALVAGE ORNITHOPTER WRECK (+1)"
            else -> ""
        }

        if (pendingHarvest) {
            pendingHarvest = false
            if (nearby != null) {
                nearby.active = false
                nearby.respawnTimer = 50f
                when (nearby.type) {
                    WorldGen.NodeType.SPICE -> {
                        spice += 25
                        if (spice > bestSpice) {
                            bestSpice = spice
                            onSaveBest(bestSpice)
                        }
                        wormThreat = (wormThreat + 0.20f).coerceAtMost(1f)
                        showToast("HARVESTED +25 SPICE MELANGE!")
                    }
                    WorldGen.NodeType.DEW -> {
                        water = (water + 45f).coerceAtMost(100f)
                        heat = (heat - 22f).coerceAtLeast(0f)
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
                nodes.add(WorldGen.WorldNode(WorldGen.NodeType.SHELTER, playerX, playerZ))
                nodesSnapshot = nodes.toList()
                showToast("STILLTENT DEPLOYED (SHADE & WATER REFILL)")
            } else {
                showToast("NEED 3 SALVAGE TO BUILD STILLTENT ($salvage/3)")
            }
        }

        // Shai-Hulud Sandworm vibration & chase
        if (!wormActive) {
            if (onRock) {
                wormThreat = (wormThreat - dt * 0.28f).coerceAtLeast(0f)
            } else {
                val vibration = when {
                    !grounded -> 0.015f
                    sprinting -> 0.135f
                    moveSpeedNorm > 0.15f -> 0.058f
                    else -> -0.04f
                }
                wormThreat = (wormThreat + vibration * dt).coerceIn(0f, 1f)
                if (wormThreat >= 0.99f) spawnWorm()
            }
        } else {
            wormTimer -= dt
            val toPX = playerX - wormX
            val toPZ = playerZ - wormZ
            val dist = hypot(toPX, toPZ).coerceAtLeast(0.01f)
            val turnRate = if (onRock) 0.15f else 1.75f
            wormDirX += (toPX / dist - wormDirX) * (dt * turnRate).coerceAtMost(1f)
            wormDirZ += (toPZ / dist - wormDirZ) * (dt * turnRate).coerceAtMost(1f)
            val dLen = hypot(wormDirX, wormDirZ).coerceAtLeast(1e-4f)
            wormDirX /= dLen
            wormDirZ /= dLen

            wormX += wormDirX * 16.5f * dt
            wormZ += wormDirZ * 16.5f * dt

            if (WorldGen.rockFactor(wormX, wormZ) > 0.62f || wormTimer <= 0f) {
                wormActive = false
                wormThreat = 0.22f
                showToast("SHAI-HULUD SUBMERGED INTO THE DEEP ERG")
            } else if (!onRock && dist < 4.0f && (playerY - groundY) < 5.0f) {
                triggerDeath("DEVOURED BY SHAI-HULUD")
                return
            }
            if (dist < 34f) shakeTime = max(shakeTime, 0.25f)
        }

        if (shakeTime > 0f) shakeTime = max(0f, shakeTime - dt)
        publishHud(prompt, onRock, inShade)
    }

    private fun spawnWorm() {
        wormActive = true
        wormTimer = 15f
        val angle = camYaw + (Random.nextFloat() - 0.5f) * 1.5f
        wormX = playerX + sin(angle) * 56f
        wormZ = playerZ - cos(angle) * 56f
        val dx = playerX - wormX
        val dz = playerZ - wormZ
        val len = hypot(dx, dz).coerceAtLeast(1f)
        wormDirX = dx / len
        wormDirZ = dz / len
        shakeTime = 1.6f
        showToast("!! SHAI-HULUD BREACHING — REACH BEDROCK !!", 3.5f)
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
            suspensor = suspensor,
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
            regionName = WorldGen.getRegionName(playerX, playerZ),
            nearbyPrompt = prompt,
            toastText = toastText
        )
    }

    private fun updateTerrainIfNeeded() {
        // 1. Inner high-detail terrain (updates every 2.8m)
        val ixSnap = floor(playerX / innerCell).toInt()
        val izSnap = floor(playerZ / innerCell).toInt()
        if (ixSnap != lastInnerX || izSnap != lastInnerZ) {
            lastInnerX = ixSnap
            lastInnerZ = izSnap
            fillTerrainGrid(
                floats = innerFloats,
                vbuf = innerVBuf,
                vbo = innerVbo,
                n = innerN,
                cell = innerCell,
                centerX = ixSnap * innerCell,
                centerZ = izSnap * innerCell,
                isOuter = false
            )
        }

        // 2. Outer horizon terrain (updates only every 16m, covers 560m across!)
        val oxSnap = (playerX / outerCell).roundToInt()
        val ozSnap = (playerZ / outerCell).roundToInt()
        if (oxSnap != lastOuterX || ozSnap != lastOuterZ) {
            lastOuterX = oxSnap
            lastOuterZ = ozSnap
            fillTerrainGrid(
                floats = outerFloats,
                vbuf = outerVBuf,
                vbo = outerVbo,
                n = outerN,
                cell = outerCell,
                centerX = oxSnap * outerCell,
                centerZ = ozSnap * outerCell,
                isOuter = true
            )
        }
    }

    private fun fillTerrainGrid(
        floats: FloatArray,
        vbuf: FloatBuffer,
        vbo: Int,
        n: Int,
        cell: Float,
        centerX: Float,
        centerZ: Float,
        isOuter: Boolean
    ) {
        val half = (n / 2) * cell
        val originX = centerX - half
        val originZ = centerZ - half
        val norm = FloatArray(3)
        var idx = 0

        for (iz in 0 until n) {
            val wz = originZ + iz * cell
            for (ix in 0 until n) {
                val wx = originX + ix * cell
                var wy = WorldGen.getHeight(wx, wz)
                val rock = WorldGen.rockFactor(wx, wz)
                WorldGen.getNormal(wx, wz, norm)

                if (!isOuter) {
                    // Skirt drop on very outer edge of inner grid to hide LOD stitch
                    if (ix == 0 || ix == n - 1 || iz == 0 || iz == n - 1) {
                        wy -= 1.8f
                    }
                } else {
                    // Depress outer mesh slightly inside inner-grid footprint so zero Z-fighting
                    val d = hypot(wx - centerX, wz - centerZ)
                    if (d < 52f) {
                        val t = ((52f - d) / 10f).coerceIn(0f, 1f)
                        wy -= 1.5f * t
                    }
                }

                val elevT = ((wy + 6f) / 16f).coerceIn(0f, 1f)
                val sr = 0.79f + elevT * 0.15f
                val sg = 0.51f + elevT * 0.17f
                val sb = 0.24f + elevT * 0.12f

                val rr = 0.35f + elevT * 0.10f
                val rg = 0.25f + elevT * 0.08f
                val rb = 0.17f + elevT * 0.06f

                floats[idx++] = wx
                floats[idx++] = wy
                floats[idx++] = wz
                floats[idx++] = norm[0]
                floats[idx++] = norm[1]
                floats[idx++] = norm[2]
                floats[idx++] = sr * (1f - rock) + rr * rock
                floats[idx++] = sg * (1f - rock) + rg * rock
                floats[idx++] = sb * (1f - rock) + rb * rock
                floats[idx++] = rock
            }
        }

        vbuf.position(0)
        vbuf.put(floats)
        vbuf.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, floats.size * 4, vbuf)
    }

    private fun renderScene() {
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)

        val fwdX = sin(camYaw)
        val fwdZ = -cos(camYaw)
        val rightX = cos(camYaw)
        val rightZ = sin(camYaw)

        val shakeX = if (shakeTime > 0f) (Random.nextFloat() - 0.5f) * 0.32f * shakeTime else 0f
        val shakeY = if (shakeTime > 0f) (Random.nextFloat() - 0.5f) * 0.32f * shakeTime else 0f

        val camDist = 6.2f
        val shoulder = 0.72f
        val camX = playerX - fwdX * camDist * cos(camPitch) + rightX * shoulder + shakeX
        val camZ = playerZ - fwdZ * camDist * cos(camPitch) + rightZ * shoulder
        val desiredCamY = playerY + 1.95f + sin(camPitch) * camDist + shakeY
        val camY = max(desiredCamY, WorldGen.getHeight(camX, camZ) + 1.0f)

        val lookX = playerX + fwdX * 10f + rightX * 0.48f
        val lookY = playerY + 1.55f - sin(camPitch) * 2.4f
        val lookZ = playerZ + fwdZ * 10f + rightZ * 0.48f

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Exact camera basis for procedural sky dome
        var fx = lookX - camX; var fy = lookY - camY; var fz = lookZ - camZ
        val fLen = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-5f)
        fx /= fLen; fy /= fLen; fz /= fLen
        var rx = -fz; var ry = 0f; var rz = fx
        val rLen = sqrt(rx * rx + rz * rz).coerceAtLeast(1e-5f)
        rx /= rLen; rz /= rLen
        val ux = ry * fz - rz * fy
        val uy = rz * fx - rx * fz
        val uz = rx * fy - ry * fx

        // 1. Arrakis Sky Dome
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

        // 2a. Dual-Tier Terrain (Inner detail + Outer horizon out to ~280m)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)

        bindVertexAttribs(innerVbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, innerIbo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, innerIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        bindVertexAttribs(outerVbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, outerIbo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, outerIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        // 2b. Eroded Mesas, Crags, Stone Arches, and Imperial Windtrap Towers (visible out to 300m!)
        for (lm in WorldGen.landmarks) {
            if (hypot(lm.x - playerX, lm.z - playerZ) > 300f) continue
            val ly = WorldGen.getHeight(lm.x, lm.z) - 1.4f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, lm.x, ly, lm.z)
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
                }
            }
        }

        // 2c. World Nodes
        for (n in nodes) {
            if (!n.active) continue
            val dist = hypot(n.x - playerX, n.z - playerZ)
            if (dist > 250f) continue
            val ny = WorldGen.getHeight(n.x, n.z)
            when (n.type) {
                WorldGen.NodeType.SPICE -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny - 0.1f, n.z)
                    drawMesh(spiceCraterMesh)

                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny + 0.1f, n.z)
                    Matrix.rotateM(modelMatrix, 0, n.x * 5f, 0f, 1f, 0f)
                    drawMesh(spiceClusterMesh)

                    // Rising glowing spice vapor halo visible from far away
                    val ringLift = ((elapsed * 1.4f + n.x * 0.1f) % 4.5f)
                    val ringScale = 0.7f + ringLift * 0.22f
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny + 1.0f + ringLift, n.z)
                    Matrix.rotateM(modelMatrix, 0, elapsed * 40f, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, ringScale, 1f, ringScale)
                    drawMesh(spiceRingMesh)
                }
                WorldGen.NodeType.DEW -> {
                    if (dist > 140f) continue
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny, n.z)
                    drawMesh(dewPlantMesh)
                    drawMesh(dewPodsMesh)
                }
                WorldGen.NodeType.SALVAGE -> {
                    if (dist > 180f) continue
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny - 0.1f, n.z)
                    Matrix.rotateM(modelMatrix, 0, n.x * 11f, 0f, 1f, 0f)
                    Matrix.rotateM(modelMatrix, 0, 10f, 0f, 0f, 1f)
                    drawMesh(salvageWreckMesh)
                }
                WorldGen.NodeType.SHELTER -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, n.x, ny - 0.15f, n.z)
                    drawMesh(stilltentMesh)
                }
            }
        }

        // 2d. Articulated Stillsuit Survivor
        renderCharacter()

        // 2e. Shai-Hulud Sandworm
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

        // 2f. Blowing desert dust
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

        // Contact ground shadow
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, playerX, groundY + 0.08f, playerZ)
        val shScale = (1f - heightAbove * 0.06f).coerceIn(0.32f, 1f)
        Matrix.scaleM(modelMatrix, 0, shScale, 1f, shScale)
        drawMesh(shadowMesh)

        val bob = if (grounded) sin(walkCycle * 2f) * 0.055f * moveSpeedNorm else 0f
        val stride = sin(walkCycle)
        val strideCos = cos(walkCycle)
        val lean = if (!grounded && inGlideHeld) 22f else moveSpeedNorm * 11f

        // Base character root matrix
        fun setRoot() {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, playerX, playerY + bob, playerZ)
            Matrix.rotateM(modelMatrix, 0, charYawDeg, 0f, 1f, 0f)
        }

        // Torso (from hips y=0.92 up to shoulders y=1.58)
        setRoot()
        Matrix.translateM(modelMatrix, 0, 0f, 0.90f, 0f)
        Matrix.rotateM(modelMatrix, 0, -lean, 1f, 0f, 0f)
        System.arraycopy(modelMatrix, 0, savedMatrix, 0, 16)
        drawMesh(torsoMesh)

        // Head & Desert Hood attached to torso top
        System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, 0.67f, 0f)
        Matrix.rotateM(modelMatrix, 0, lean * 0.6f, 1f, 0f, 0f)
        drawMesh(headHoodMesh)

        // Stillsuit Reclaimer Backpack
        System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, 0.36f, 0.22f)
        drawMesh(backpackMesh)

        // 2-Segment Flowing Desert Cloak (chained at mid-back for wave ripple!)
        val cape1 = 15f + moveSpeedNorm * 28f + (if (!grounded) 18f else 0f) + sin(elapsed * 6.5f) * 6f
        val cape2 = 8f + moveSpeedNorm * 16f + sin(elapsed * 6.5f - 1.2f) * 10f
        System.arraycopy(savedMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, 0.62f, 0.14f)
        Matrix.rotateM(modelMatrix, 0, cape1, 1f, 0f, 0f)
        drawMesh(capeUpperMesh)
        Matrix.translateM(modelMatrix, 0, 0f, -0.55f, 0.06f)
        Matrix.rotateM(modelMatrix, 0, cape2, 1f, 0f, 0f)
        drawMesh(capeLowerMesh)

        // Left & Right Articulated Arms (Shoulder Pad -> Upper Arm -> Elbow -> Forearm)
        for (side in floatArrayOf(-1f, 1f)) {
            val armSwing = if (grounded) stride * side * 34f * moveSpeedNorm else -25f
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
        }

        // Left & Right Articulated Legs (Hip -> Thigh -> Knee -> Shin & Boot)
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

        // Holtzman Suspensor Belt Flare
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

    vec3 horizonCol = vec3(0.91, 0.63, 0.37);
    vec3 midCol     = vec3(0.73, 0.45, 0.27);
    vec3 zenithCol  = vec3(0.22, 0.27, 0.40);

    vec3 sky = mix(horizonCol, midCol, smoothstep(0.0, 0.26, h));
    sky = mix(sky, zenithCol, smoothstep(0.18, 0.85, h));

    vec3 L = normalize(uSunDir);
    float sunDot = max(dot(dir, L), 0.0);
    float sunDisc = smoothstep(0.9965, 0.9985, sunDot);
    float sunHalo = pow(sunDot, 14.0) * 0.48 + pow(sunDot, 120.0) * 0.80;
    sky += vec3(1.0, 0.84, 0.52) * sunHalo + vec3(1.0, 0.96, 0.82) * sunDisc;

    float dustBand = exp(-abs(dir.y) * 8.5) * 0.26;
    sky = mix(sky, vec3(0.93, 0.66, 0.40), dustBand);

    // Subtle filmic curve matching world pass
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

out vec4 fragColor;

void main() {
    vec3 N = normalize(vNormal);
    vec3 L = normalize(uSunDir);
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 baseCol = vColor;
    float dist = length(uCamPos - vWorldPos);

    // Fog color matched to filmic Arrakis horizon
    vec3 fogColor = vec3(0.84, 0.58, 0.36);

    if (vMat > 2.5) {
        float fogE = clamp((dist - 90.0) / 210.0, 0.0, 0.65);
        vec3 colE = mix(baseCol * 1.25, fogColor, fogE);
        fragColor = vec4(colE, 1.0);
        return;
    }

    float specStrength = 0.14;
    float specPower = 24.0;

    if (vMat < 0.99) {
        // Lightweight wind-carved sand ripples (faded out past 90m to avoid aliasing)
        float sandMask = (1.0 - clamp(vMat, 0.0, 1.0)) * clamp(1.0 - dist / 95.0, 0.0, 1.0);
        float phase = vWorldPos.x * 2.4 + vWorldPos.z * 1.45 + sin(vWorldPos.z * 0.25) * 2.0;
        float r1 = sin(phase);
        N = normalize(N + vec3(r1 * 0.08, 0.0, cos(phase * 0.5) * 0.04) * sandMask);
        baseCol *= (1.0 + r1 * 0.03 * sandMask);
        specStrength = mix(0.08, 0.30, sandMask);
        specPower = 36.0;
    }

    if (vMat > 0.15 && vMat < 1.5) {
        // Sedimentary rock bands on mesas, cliffs, and outcrops
        float rockMask = clamp(vMat, 0.0, 1.0);
        float strata = sin(vWorldPos.y * 2.8 + sin(vWorldPos.x * 0.18 + vWorldPos.z * 0.18) * 1.5);
        baseCol *= mix(1.0, 0.90 + strata * 0.12, rockMask);
    }

    float ndl = max(dot(N, L), 0.0);
    // Warm-cool contrast on leeward vs sunward dune slopes (gives strong depth without shadow maps!)
    float skyFill = max(N.y * 0.5 + 0.5, 0.0);
    float sandBounce = max(-N.y * 0.5 + 0.5, 0.0);

    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), specPower) * specStrength * ndl;
    float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0) * (vMat > 1.5 ? 0.30 : 0.08);

    vec3 ambient = vec3(0.24, 0.23, 0.34) * skyFill + vec3(0.44, 0.24, 0.12) * sandBounce;
    vec3 direct = vec3(1.22, 0.98, 0.72) * ndl;
    vec3 lit = baseCol * (ambient * 0.58 + direct * 0.95) + vec3(1.0, 0.86, 0.60) * (spec + rim);

    // ACES-lite filmic tone mapping (zero extra render passes!)
    lit = (lit * (2.2 * lit + 0.04)) / (lit * (2.15 * lit + 0.56) + 0.12);

    // Smooth atmospheric perspective out to 285m
    float fog = clamp((dist - 70.0) / 215.0, 0.0, 1.0);
    fog = fog * fog;
    vec3 finalCol = mix(lit, fogColor, fog);

    fragColor = vec4(finalCol, 1.0);
}
"""
    }
}
