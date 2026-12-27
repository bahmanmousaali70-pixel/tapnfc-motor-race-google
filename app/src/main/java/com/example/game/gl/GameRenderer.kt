package com.example.game.gl

import android.content.res.AssetManager
import android.opengl.GLES30
import android.util.Log
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.game.audio.EngineAudio
import com.example.game.engine.AiRacerController
import com.example.game.engine.BikePhysics
import com.example.game.math.MathUtil
import com.example.game.math.Vec3
import com.example.game.model.BikeLiveries
import com.example.game.model.BikeState
import com.example.game.model.CameraMode
import com.example.game.model.ControlInput
import com.example.game.model.GameMode
import com.example.game.model.GamePhase
import com.example.game.model.GraphicsQuality
import com.example.game.model.HudState
import com.example.game.model.MinimapBikeDot
import com.example.game.model.RaceRanking
import com.example.game.model.RaceResultRow
import com.example.game.world.RoadNetwork
import java.nio.IntBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private class Particle(
    var active: Boolean = false,
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var vz: Float = 0f,
    var life: Float = 0f,
    var maxLife: Float = 1f,
    var size: Float = 0.5f,
    var r: Float = 1f,
    var g: Float = 1f,
    var b: Float = 1f,
    var additive: Boolean = false,
)

class GameRenderer(
    private val assetManager: AssetManager,
    private val roadNetwork: RoadNetwork,
    private val engineAudio: EngineAudio,
    initialQuality: GraphicsQuality,
    initialSoundEnabled: Boolean,
    private val onHudUpdate: (HudState) -> Unit,
) : GLSurfaceView.Renderer {

    private val physics = BikePhysics(roadNetwork)
    private val aiControllers = listOf(
        AiRacerController(roadNetwork, rivalBasePace = 0.96f, preferredLaneOffset = -3.4f),
        AiRacerController(roadNetwork, rivalBasePace = 0.92f, preferredLaneOffset = 3.2f),
        AiRacerController(roadNetwork, rivalBasePace = 0.89f, preferredLaneOffset = -1.2f),
        AiRacerController(roadNetwork, rivalBasePace = 0.85f, preferredLaneOffset = 4.6f),
        AiRacerController(roadNetwork, rivalBasePace = 0.82f, preferredLaneOffset = -4.6f),
    )

    private lateinit var skyShader: ShaderProgram
    private lateinit var roadShader: ShaderProgram
    private lateinit var oceanShader: ShaderProgram
    private lateinit var litShader: ShaderProgram
    private lateinit var fxShader: ShaderProgram
    private lateinit var pbrShader: ShaderProgram
    private lateinit var depthShader: ShaderProgram

    private lateinit var worldMeshes: WorldMeshes
    private lateinit var bikeMeshes: BikeMeshes
    private var realBikeModels: List<GlbModel> = emptyList()
    private var realRiderModel: GlbModel? = null
    private var asphaltTextures: IntArray = IntArray(0)
    private var groundTextures: IntArray = IntArray(0)
    private var shadowFbo = 0
    private var shadowTexture = 0
    private var shadowSize = 0
    private val lightViewMatrix = FloatArray(16)
    private val lightProjMatrix = FloatArray(16)
    private val lightViewProjMatrix = FloatArray(16)

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val viewProjMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val bikeRootMatrix = FloatArray(16)
    private val tempMatrix = FloatArray(16)
    private val riderTorsoMatrix = FloatArray(16)
    private val skyViewMatrix = FloatArray(16)
    private val skyViewProjMatrix = FloatArray(16)

    // Pre-allocated particle pool (zero GC during gameplay!)
    private val particles = Array(90) { Particle() }
    private var nextParticleIdx = 0

    // Volatile thread-safe inputs from Compose UI
    @Volatile var input = ControlInput()
    @Volatile private var pendingAction: (() -> Unit)? = null

    private var phase = GamePhase.MAIN_MENU
    private var mode = GameMode.RACE
    private var quality = initialQuality
    private var cameraMode = CameraMode.CHASE_CLOSE
    private var soundEnabled = initialSoundEnabled

    private lateinit var playerBike: BikeState
    private lateinit var allBikes: List<BikeState>

    private var viewportWidth = 1280
    private var viewportHeight = 720
    private var lastFrameNs = 0L
    private var worldTime = 0f
    private var raceTimeSec = 0f
    private var countdownTimer = 0f
    private var lastCountdownBeep = 4
    private var hudEmitAccum = 0f

    // Smoothed camera state
    private var camPos = Vec3(40f, 5f, 355f)
    private var camLook = Vec3(30f, 3.5f, 360f)
    private var camFov = 60f
    private var camRollDeg = 0f
    private val fogColor = floatArrayOf(0.86f, 0.44f, 0.30f)

    init {
        engineAudio.enabled = soundEnabled
        resetGrid(GameMode.RACE)
    }

    fun requestStartGame(newMode: GameMode) {
        pendingAction = {
            mode = newMode
            resetGrid(newMode)
            if (newMode == GameMode.RACE) {
                phase = GamePhase.COUNTDOWN
                countdownTimer = 3.2f
                lastCountdownBeep = 4
            } else {
                phase = GamePhase.PLAYING
            }
            engineAudio.active = true
            emitHudNow()
        }
    }

    fun requestPause(paused: Boolean) {
        pendingAction = {
            if (paused && (phase == GamePhase.PLAYING || phase == GamePhase.COUNTDOWN)) {
                phase = GamePhase.PAUSED
                engineAudio.active = false
            } else if (!paused && phase == GamePhase.PAUSED) {
                phase = GamePhase.PLAYING
                engineAudio.active = true
            }
            emitHudNow()
        }
    }

    fun requestRestart() {
        requestStartGame(mode)
    }

    fun requestReturnToMenu() {
        pendingAction = {
            phase = GamePhase.MAIN_MENU
            engineAudio.active = false
            resetGrid(mode)
            emitHudNow()
        }
    }

    fun requestCycleCamera() {
        pendingAction = {
            cameraMode = cameraMode.next()
            emitHudNow()
        }
    }

    fun requestSetQuality(q: GraphicsQuality) {
        pendingAction = {
            quality = q
            emitHudNow()
        }
    }

    fun requestSetSound(enabled: Boolean) {
        soundEnabled = enabled
        engineAudio.enabled = enabled
        pendingAction = { emitHudNow() }
    }

    private fun resetGrid(targetMode: GameMode) {
        val n = roadNetwork.mainSamples.size
        val startIdx = 20
        val created = ArrayList<BikeState>(6)

        // Create player in front-ish heroic grid slot (or front row on Free Roam)
        val pSample = roadNetwork.mainSamples[(startIdx - 2 + n) % n]
        val pLane = if (targetMode == GameMode.RACE) 1.8f else 0f
        val pHeading = MathUtil.headingFromXZ(pSample.forward.x, pSample.forward.z)
        playerBike = BikeState(
            id = 0,
            isPlayer = true,
            livery = BikeLiveries.PLAYER,
            position = pSample.position + pSample.right * pLane,
            heading = pHeading,
            trackIndex = pSample.index,
            trackProgress = roadNetwork.getLoopProgress(pSample.index),
            totalRaceDistance = initialRaceDistance(roadNetwork.getLoopProgress(pSample.index)),
            lateralOffset = pLane,
            currentZone = pSample.zone,
        )
        created.add(playerBike)

        // Staggered 5-rival racing grid right ahead/beside player so rivals are visible immediately!
        val rivalOffsets = listOf(
            Pair(1, -2.8f),
            Pair(1, 2.8f),
            Pair(0, -1.5f),
            Pair(-1, -3.5f),
            Pair(-2, 3.4f),
        )
        for (i in 0 until 5) {
            val (stepOff, lane) = rivalOffsets[i]
            val rs = roadNetwork.mainSamples[(startIdx + stepOff + n) % n]
            val h = MathUtil.headingFromXZ(rs.forward.x, rs.forward.z)
            created.add(
                BikeState(
                    id = i + 1,
                    isPlayer = false,
                    livery = BikeLiveries.RIVALS[i],
                    position = rs.position + rs.right * lane,
                    heading = h,
                    trackIndex = rs.index,
                    trackProgress = roadNetwork.getLoopProgress(rs.index),
                    totalRaceDistance = initialRaceDistance(roadNetwork.getLoopProgress(rs.index)),
                    lateralOffset = lane,
                    currentZone = rs.zone,
                )
            )
        }
        allBikes = created
        raceTimeSec = 0f
        particles.forEach { it.active = false }

        // Place camera smoothly behind player immediately
        val fwd = Vec3(sin(playerBike.heading), 0f, cos(playerBike.heading))
        camPos = playerBike.position - fwd * 5.2f + Vec3(0f, 2.2f, 0f)
        camLook = playerBike.position + fwd * 12f + Vec3(0f, 1.1f, 0f)
        camRollDeg = 0f
    }

    private fun initialRaceDistance(loopProgress: Float): Float =
        if (loopProgress > roadNetwork.totalMainLength * 0.5f) {
            loopProgress - roadNetwork.totalMainLength
        } else {
            loopProgress
        }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.28f, 0.16f, 0.34f, 1.0f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)

        skyShader = ShaderProgram(Shaders.SKY_VS, Shaders.SKY_FS, "Sky")
        roadShader = ShaderProgram(Shaders.ROAD_VS, Shaders.ROAD_FS, "Road")
        oceanShader = ShaderProgram(Shaders.OCEAN_VS, Shaders.OCEAN_FS, "Ocean")
        litShader = ShaderProgram(Shaders.LIT_VS, Shaders.LIT_FS, "Lit")
        fxShader = ShaderProgram(Shaders.FX_VS, Shaders.FX_FS, "Fx")
        pbrShader = ShaderProgram(Shaders.PBR_VS, Shaders.PBR_FS, "PbrGlb")
        depthShader = ShaderProgram(Shaders.DEPTH_VS, Shaders.DEPTH_FS, "ShadowDepth")

        worldMeshes = WorldMeshFactory.build(roadNetwork)
        bikeMeshes = BikeMeshFactory.build()
        try {
            realBikeModels = listOf(
                GlbModel.load(assetManager, "models/player-bike.glb"),
                GlbModel.load(assetManager, "models/rival-bike-red.glb"),
                GlbModel.load(assetManager, "models/rival-bike-super.glb"),
            )
            realRiderModel = GlbModel.load(assetManager, "models/rider.glb", poseRider = true)
            asphaltTextures = intArrayOf(
                AssetTextures.load(assetManager, "textures/asphalt-color.jpg", srgb = true),
                AssetTextures.load(assetManager, "textures/asphalt-normal.jpg", srgb = false),
                AssetTextures.load(assetManager, "textures/asphalt-rough.jpg", srgb = false),
            )
            groundTextures = intArrayOf(
                AssetTextures.load(assetManager, "textures/grass-color.jpg", srgb = true),
                AssetTextures.load(assetManager, "textures/grass-normal.jpg", srgb = false),
                AssetTextures.load(assetManager, "textures/grass-rough.jpg", srgb = false),
            )
        } catch (e: Exception) {
            // Never let an asset problem take the whole game down: the
            // procedural bike/world remains as a safe fallback.
            Log.e("SunsetMotoGL", "Real model/texture load failed; using fallback", e)
            realBikeModels = emptyList()
            realRiderModel = null
            asphaltTextures = IntArray(0)
            groundTextures = IntArray(0)
        }
        lastFrameNs = System.nanoTime()
        emitHudNow()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        pendingAction?.let {
            pendingAction = null
            it()
        }

        val now = System.nanoTime()
        val rawDt = if (lastFrameNs == 0L) 0.016f else (now - lastFrameNs) * 1e-9f
        lastFrameNs = now
        val dt = rawDt.coerceIn(0.001f, 0.045f)

        updateSimulation(dt)
        updateCamera(dt)
        renderScene()

        hudEmitAccum += dt
        if (hudEmitAccum >= 0.065f) {
            hudEmitAccum = 0f
            emitHudNow()
        }
    }

    private fun updateSimulation(dt: Float) {
        worldTime += dt

        when (phase) {
            GamePhase.MAIN_MENU -> {
                // Keep engine breathing softly at menu showcase
                playerBike.rpm = 1850f + sin(worldTime * 2.2f) * 120f
                return
            }
            GamePhase.PAUSED -> return
            GamePhase.COUNTDOWN -> {
                countdownTimer -= dt
                val sec = kotlin.math.ceil(countdownTimer.toDouble()).toInt().coerceIn(0, 3)
                if (sec < lastCountdownBeep) {
                    lastCountdownBeep = sec
                    engineAudio.triggerChime(if (sec == 0) 980f else 540f, if (sec == 0) 0.30f else 0.16f)
                }
                physics.stepBike(playerBike, input, dt, mode, raceTimeSec, isCountdown = true)
                for (i in 1 until allBikes.size) {
                    physics.stepBike(allBikes[i], ControlInput(throttle = (i % 2 == 0)), dt, mode, raceTimeSec, isCountdown = true)
                }
                engineAudio.update(playerBike.rpm, input.throttle, 0f, 0f)
                if (countdownTimer <= 0f) {
                    phase = GamePhase.PLAYING
                    emitHudNow()
                }
            }
            GamePhase.PLAYING, GamePhase.FINISHED -> {
                if (phase == GamePhase.PLAYING && mode == GameMode.RACE) {
                    raceTimeSec += dt
                }
                val playerInput = if (phase == GamePhase.FINISHED) ControlInput(brake = playerBike.speed > 18f) else input
                val pEvents = physics.stepBike(playerBike, playerInput, dt, mode, raceTimeSec)
                if (pEvents.shiftedGear && pEvents.upshift) {
                    engineAudio.triggerShiftPop()
                    spawnExhaustBurst(playerBike)
                }
                if (pEvents.passedCheckpoint) {
                    engineAudio.triggerChime(if (pEvents.lapCompleted) 880f else 660f, 0.18f)
                }
                if (pEvents.raceFinished) {
                    phase = GamePhase.FINISHED
                    engineAudio.triggerChime(1046f, 0.45f)
                    emitHudNow()
                }

                // Step AI rival racers smoothly
                for (i in 1 until allBikes.size) {
                    val rival = allBikes[i]
                    val aiInput = aiControllers[i - 1].computeInput(rival, playerBike, allBikes, mode, dt)
                    val ev = physics.stepBike(rival, aiInput, dt, mode, raceTimeSec)
                    if (ev.shiftedGear && ev.upshift) {
                        spawnExhaustBurst(rival)
                    }
                    if (rival.driftIntensity > 0.3f && Random.nextFloat() < 0.35f) {
                        spawnTireSmoke(rival)
                    }
                }

                physics.resolveBikeSeparation(allBikes)

                // STEP 10: wind/speed streaks rushing past the camera at high speed
                if (abs(playerBike.speed) > 34f && Random.nextFloat() < 0.75f) {
                    spawnSpeedStreak(playerBike)
                }

                // Tire smoke on player controlled drifts/braking
                if (playerBike.driftIntensity > 0.18f || (playerBike.brakeIntensity > 0.7f && abs(playerBike.speed) > 18f)) {
                    spawnTireSmoke(playerBike)
                }

                engineAudio.update(
                    rpm = playerBike.rpm,
                    throttle = playerInput.throttle,
                    speedKmh = abs(playerBike.speed) * 3.6f,
                    drift = playerBike.driftIntensity,
                )
            }
        }

        // Update particles
        for (p in particles) {
            if (!p.active) continue
            p.life += dt
            if (p.life >= p.maxLife) {
                p.active = false
                continue
            }
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.z += p.vz * dt
            p.size += dt * if (p.additive) 0.5f else 1.4f
        }
    }

    private fun spawnExhaustBurst(bike: BikeState) {
        val fwd = Vec3(sin(bike.heading), 0f, cos(bike.heading))
        val right = Vec3(-fwd.z, 0f, fwd.x)
        val exhaustPos = bike.position + right * 0.27f - fwd * 0.90f + Vec3(0f, 0.56f, 0f)
        repeat(3) {
            val p = particles[nextParticleIdx]
            nextParticleIdx = (nextParticleIdx + 1) % particles.size
            p.active = true
            p.x = exhaustPos.x
            p.y = exhaustPos.y
            p.z = exhaustPos.z
            p.vx = -fwd.x * (6f + Random.nextFloat() * 4f)
            p.vy = (Random.nextFloat() - 0.5f) * 1.2f
            p.vz = -fwd.z * (6f + Random.nextFloat() * 4f)
            p.life = 0f
            p.maxLife = 0.20f + Random.nextFloat() * 0.10f
            p.size = 0.42f + Random.nextFloat() * 0.26f
            p.r = 1.0f
            p.g = 0.66f + Random.nextFloat() * 0.28f
            p.b = 0.18f
            p.additive = true
        }
    }

    private fun spawnSpeedStreak(bike: BikeState) {
        val fwd = Vec3(sin(bike.heading), 0f, cos(bike.heading))
        val right = Vec3(-fwd.z, 0f, fwd.x)
        val side = if (Random.nextBoolean()) 1f else -1f
        val start = bike.position + fwd * (10f + Random.nextFloat() * 14f) +
            right * side * (2.2f + Random.nextFloat() * 3.4f) +
            Vec3(0f, 0.5f + Random.nextFloat() * 1.8f, 0f)
        val p = particles[nextParticleIdx]
        nextParticleIdx = (nextParticleIdx + 1) % particles.size
        p.active = true
        p.x = start.x; p.y = start.y; p.z = start.z
        p.vx = -fwd.x * (26f + abs(bike.speed) * 0.7f)
        p.vy = 0f
        p.vz = -fwd.z * (26f + abs(bike.speed) * 0.7f)
        p.life = 0f
        p.maxLife = 0.32f
        p.size = 0.55f + Random.nextFloat() * 0.5f
        p.r = 0.92f; p.g = 0.88f; p.b = 0.94f
        p.additive = true
    }

    private fun spawnTireSmoke(bike: BikeState) {
        val fwd = Vec3(sin(bike.heading), 0f, cos(bike.heading))
        val rear = bike.position - fwd * 0.72f + Vec3(0f, 0.16f, 0f)
        val p = particles[nextParticleIdx]
        nextParticleIdx = (nextParticleIdx + 1) % particles.size
        p.active = true
        p.x = rear.x + (Random.nextFloat() - 0.5f) * 0.25f
        p.y = rear.y
        p.z = rear.z + (Random.nextFloat() - 0.5f) * 0.25f
        p.vx = (Random.nextFloat() - 0.5f) * 1.1f
        p.vy = 0.6f + Random.nextFloat() * 0.7f
        p.vz = (Random.nextFloat() - 0.5f) * 1.1f
        p.life = 0f
        p.maxLife = 0.45f + Random.nextFloat() * 0.25f
        p.size = 0.38f + Random.nextFloat() * 0.25f
        p.r = 0.88f
        p.g = 0.84f
        p.b = 0.86f
        p.additive = false
    }

    private fun updateCamera(dt: Float) {
        val aspect = viewportWidth.toFloat() / viewportHeight.toFloat()
        val fwd = Vec3(sin(playerBike.heading), 0f, cos(playerBike.heading))
        val right = Vec3(-fwd.z, 0f, fwd.x)
        val speedNorm = MathUtil.clamp(abs(playerBike.speed) / 76f, 0f, 1f)

        val targetPos: Vec3
        val targetLook: Vec3
        val targetFov: Float
        val targetRoll: Float

        if (phase == GamePhase.MAIN_MENU) {
            // Dramatic slow golden-hour orbit framing the gleaming sportbike & rivals against the sunset coast!
            val orbit = playerBike.heading + 0.65f + sin(worldTime * 0.24f) * 0.55f
            targetPos = playerBike.position + Vec3(sin(orbit) * 4.5f, 1.85f, cos(orbit) * 4.5f)
            targetLook = playerBike.position + Vec3(0f, 0.92f, 0f) + fwd * 0.4f
            targetFov = 54f
            targetRoll = 0f
        } else {
            when (cameraMode) {
                CameraMode.CHASE_CLOSE -> {
                    val dist = MathUtil.lerp(4.6f, 5.2f, speedNorm)
                    val height = MathUtil.lerp(1.95f, 2.05f, speedNorm)
                    targetPos = playerBike.position - fwd * dist + Vec3(0f, height, 0f) +
                        right * (playerBike.leanAngle * 0.95f)
                    targetLook = playerBike.position + fwd * 12f + Vec3(0f, 1.15f, 0f)
                    targetFov = MathUtil.lerp(58f, 76f, speedNorm)
                    targetRoll = playerBike.leanAngle * MathUtil.RAD_TO_DEG * 0.22f
                }
                CameraMode.CHASE_WIDE -> {
                    targetPos = playerBike.position - fwd * 7.6f + Vec3(0f, 3.1f, 0f) +
                        right * (playerBike.leanAngle * 1.2f)
                    targetLook = playerBike.position + fwd * 16f + Vec3(0f, 1.4f, 0f)
                    targetFov = MathUtil.lerp(62f, 78f, speedNorm)
                    targetRoll = playerBike.leanAngle * MathUtil.RAD_TO_DEG * 0.14f
                }
                CameraMode.ONBOARD -> {
                    // Dramatic helmet/cockpit rider view over tank & handlebars!
                    val headShift = playerBike.riderLateralShift * 0.22f
                    val tuckDrop = playerBike.riderTuck * 0.14f
                    targetPos = playerBike.position +
                        fwd * (0.28f + playerBike.riderForeAft * 0.12f) +
                        right * headShift +
                        Vec3(0f, 1.30f - tuckDrop, 0f)
                    targetLook = targetPos + fwd * 25f + Vec3(0f, -0.55f + playerBike.pitchAngle * 6f, 0f)
                    targetFov = MathUtil.lerp(72f, 88f, speedNorm)
                    targetRoll = playerBike.leanAngle * MathUtil.RAD_TO_DEG * 0.65f
                }
                CameraMode.ACTION_SIDE -> {
                    val sideSweep = sin(worldTime * 0.55f) * 1.4f + 2.8f
                    targetPos = playerBike.position - fwd * 3.8f + right * sideSweep + Vec3(0f, 1.28f, 0f)
                    targetLook = playerBike.position + fwd * 8.0f + Vec3(0f, 0.95f, 0f)
                    targetFov = MathUtil.lerp(60f, 74f, speedNorm)
                    targetRoll = playerBike.leanAngle * MathUtil.RAD_TO_DEG * 0.18f
                }
            }
        }

        val followRate = if (cameraMode == CameraMode.ONBOARD && phase != GamePhase.MAIN_MENU) 28f else 9.5f
        camPos = MathUtil.lerpVec(camPos, targetPos, (dt * followRate).coerceIn(0f, 1f))
        camLook = MathUtil.lerpVec(camLook, targetLook, (dt * 12f).coerceIn(0f, 1f))
        camFov = MathUtil.lerp(camFov, targetFov, (dt * 6f).coerceIn(0f, 1f))
        camRollDeg = MathUtil.lerp(camRollDeg, targetRoll, (dt * 8f).coerceIn(0f, 1f))

        // Camera roll around forward axis for thrilling leaning feel
        val rollRad = camRollDeg * MathUtil.DEG_TO_RAD
        val upX = sin(rollRad) * right.x
        val upY = cos(rollRad)
        val upZ = sin(rollRad) * right.z

        Matrix.perspectiveM(projMatrix, 0, camFov, aspect, 0.25f, quality.drawDistance + 420f)
        Matrix.setLookAtM(
            viewMatrix, 0,
            camPos.x, camPos.y, camPos.z,
            camLook.x, camLook.y, camLook.z,
            upX, upY, upZ,
        )
        Matrix.multiplyMM(viewProjMatrix, 0, projMatrix, 0, viewMatrix, 0)
    }


    private fun desiredShadowSize(): Int = when (quality) {
        GraphicsQuality.LOW -> 0
        GraphicsQuality.MEDIUM -> 1024
        GraphicsQuality.HIGH -> 2048
    }

    private fun ensureShadowMap(size: Int): Boolean {
        if (size <= 0) return false
        if (shadowFbo != 0 && shadowTexture != 0 && shadowSize == size) return true
        if (shadowTexture != 0) GLES30.glDeleteTextures(1, intArrayOf(shadowTexture), 0)
        if (shadowFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(shadowFbo), 0)
        val textures = IntArray(1)
        GLES30.glGenTextures(1, textures, 0)
        shadowTexture = textures[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTexture)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT24, size, size, 0,
            GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_INT, null,
        )
        val fbos = IntArray(1)
        GLES30.glGenFramebuffers(1, fbos, 0)
        shadowFbo = fbos[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
            GLES30.GL_TEXTURE_2D, shadowTexture, 0,
        )
        GLES30.glDrawBuffers(1, IntBuffer.wrap(intArrayOf(GLES30.GL_NONE)))
        GLES30.glReadBuffer(GLES30.GL_NONE)
        val complete = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) ==
            GLES30.GL_FRAMEBUFFER_COMPLETE
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        shadowSize = if (complete) size else 0
        if (!complete) Log.e("SunsetMotoGL", "Shadow framebuffer incomplete; shadows disabled")
        return complete
    }

    private fun renderShadowMap() {
        val size = desiredShadowSize()
        if (!ensureShadowMap(size)) return
        val sun = Vec3(Shaders.SUN_DIR[0], Shaders.SUN_DIR[1], Shaders.SUN_DIR[2]).normalized()
        val center = playerBike.position
        val eye = center + sun * 150f
        Matrix.setLookAtM(
            lightViewMatrix, 0,
            eye.x, eye.y, eye.z,
            center.x, center.y, center.z,
            0f, 1f, 0f,
        )
        val extent = 78f
        Matrix.orthoM(lightProjMatrix, 0, -extent, extent, -extent, extent, 25f, 290f)
        Matrix.multiplyMM(lightViewProjMatrix, 0, lightProjMatrix, 0, lightViewMatrix, 0)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glViewport(0, 0, shadowSize, shadowSize)
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
        GLES30.glPolygonOffset(2.0f, 4.0f)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_FRONT)
        depthShader.use()
        GLES30.glUniformMatrix4fv(
            depthShader.loc("uLightViewProj"), 1, false, lightViewProjMatrix, 0,
        )
        Matrix.setIdentityM(modelMatrix, 0)
        GLES30.glUniformMatrix4fv(depthShader.loc("uModel"), 1, false, modelMatrix, 0)
        worldMeshes.staticWorld.draw()
        if (realBikeModels.isNotEmpty() && realRiderModel != null) {
            for (bike in allBikes) {
                val model = realBikeModelFor(bike)
                val bikeMatrix = realBikeMatrix(bike, model)
                GLES30.glUniformMatrix4fv(depthShader.loc("uModel"), 1, false, bikeMatrix, 0)
                model.draw()
                if (!(bike.isPlayer && cameraMode == CameraMode.ONBOARD &&
                        phase != GamePhase.MAIN_MENU)
                ) {
                    val riderMatrix = realRiderMatrix(bike)
                    GLES30.glUniformMatrix4fv(depthShader.loc("uModel"), 1, false, riderMatrix, 0)
                    realRiderModel?.draw()
                }
            }
        }
        GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    private fun bindShadowMap(shader: ShaderProgram) {
        val enabled = shadowSize > 0 && shadowTexture != 0 && desiredShadowSize() > 0
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (enabled) shadowTexture else 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glUniform1i(shader.loc("uShadowMap"), 3)
        GLES30.glUniformMatrix4fv(shader.loc("uLightViewProj"), 1, false, lightViewProjMatrix, 0)
        GLES30.glUniform1f(shader.loc("uShadowStrength"), if (enabled) 0.82f else 0f)
        GLES30.glUniform1f(
            shader.loc("uShadowTexel"),
            if (shadowSize > 0) 1f / shadowSize.toFloat() else 0f,
        )
    }

    private fun renderScene() {
        renderShadowMap()
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val fogStart = quality.drawDistance * 0.34f
        val fogEnd = quality.drawDistance
        val qualityVal = quality.ordinal.toFloat()

        // 1. GOLDEN-HOUR SUNSET SKY DOME (no culling, no depth write)
        System.arraycopy(viewMatrix, 0, skyViewMatrix, 0, 16)
        skyViewMatrix[12] = 0f; skyViewMatrix[13] = 0f; skyViewMatrix[14] = 0f
        Matrix.multiplyMM(skyViewProjMatrix, 0, projMatrix, 0, skyViewMatrix, 0)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        skyShader.use()
        GLES30.glUniformMatrix4fv(skyShader.loc("uViewProj"), 1, false, skyViewProjMatrix, 0)
        GLES30.glUniform3fv(skyShader.loc("uSunDir"), 1, Shaders.SUN_DIR, 0)
        GLES30.glUniform1f(skyShader.loc("uTime"), worldTime)
        worldMeshes.skyDome.draw()
        GLES30.glDepthMask(true)

        // 2. STATIC TERRAIN, BRIDGE, TUNNEL, CITY, PALMS, GRANDSTANDS, LAMPS
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        Matrix.setIdentityM(modelMatrix, 0)
        litShader.use()
        GLES30.glUniformMatrix4fv(litShader.loc("uModel"), 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(litShader.loc("uViewProj"), 1, false, viewProjMatrix, 0)
        GLES30.glUniform3f(litShader.loc("uCamPos"), camPos.x, camPos.y, camPos.z)
        GLES30.glUniform3fv(litShader.loc("uSunDir"), 1, Shaders.SUN_DIR, 0)
        GLES30.glUniform3fv(litShader.loc("uFogColor"), 1, fogColor, 0)
        GLES30.glUniform1f(litShader.loc("uFogStart"), fogStart)
        GLES30.glUniform1f(litShader.loc("uFogEnd"), fogEnd)
        GLES30.glUniform1f(litShader.loc("uSpecStrength"), 0.14f)
        GLES30.glUniform1f(litShader.loc("uEmissiveBoost"), 0.25f)
        GLES30.glUniform1f(litShader.loc("uUseTint"), 0f)
        GLES30.glUniform1f(litShader.loc("uTime"), worldTime)
        bindShadowMap(litShader)
        bindTextures(groundTextures)
        GLES30.glUniform1i(litShader.loc("uGroundColor"), 0)
        GLES30.glUniform1i(litShader.loc("uGroundNormal"), 1)
        GLES30.glUniform1i(litShader.loc("uGroundRough"), 2)
        GLES30.glUniform1f(
            litShader.loc("uUseGroundTextures"),
            if (groundTextures.size == 3) 1f else 0f,
        )
        worldMeshes.terrain.draw()
        GLES30.glUniform1f(litShader.loc("uUseGroundTextures"), 0f)
        GLES30.glUniform1f(litShader.loc("uSpecStrength"), 0.30f)
        worldMeshes.staticWorld.draw()

        // 3. WET REFLECTIVE COASTAL ASPHALT ROAD NETWORK (with headlight & brake-light wet road pools!)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        val pFwd = Vec3(sin(playerBike.heading), 0f, cos(playerBike.heading))
        roadShader.use()
        GLES30.glUniformMatrix4fv(roadShader.loc("uViewProj"), 1, false, viewProjMatrix, 0)
        GLES30.glUniform3f(roadShader.loc("uCamPos"), camPos.x, camPos.y, camPos.z)
        GLES30.glUniform3fv(roadShader.loc("uSunDir"), 1, Shaders.SUN_DIR, 0)
        GLES30.glUniform3fv(roadShader.loc("uFogColor"), 1, fogColor, 0)
        GLES30.glUniform1f(roadShader.loc("uFogStart"), fogStart)
        GLES30.glUniform1f(roadShader.loc("uFogEnd"), fogEnd)
        GLES30.glUniform1f(roadShader.loc("uQuality"), qualityVal)
        GLES30.glUniform3f(roadShader.loc("uPlayerPos"), playerBike.position.x, playerBike.position.y, playerBike.position.z)
        GLES30.glUniform3f(roadShader.loc("uPlayerFwd"), pFwd.x, pFwd.y, pFwd.z)
        GLES30.glUniform1f(roadShader.loc("uPlayerBrake"), playerBike.brakeIntensity)
        bindShadowMap(roadShader)
        bindTextures(asphaltTextures)
        GLES30.glUniform1i(roadShader.loc("uAsphaltColor"), 0)
        GLES30.glUniform1i(roadShader.loc("uAsphaltNormal"), 1)
        GLES30.glUniform1i(roadShader.loc("uAsphaltRough"), 2)
        GLES30.glUniform1f(
            roadShader.loc("uUseAsphaltTextures"),
            if (asphaltTextures.size == 3) 1f else 0f,
        )
        worldMeshes.road.draw()

        // 4. ANIMATED SUNSET OCEAN (shimmering golden glitter path!)
        oceanShader.use()
        GLES30.glUniformMatrix4fv(oceanShader.loc("uViewProj"), 1, false, viewProjMatrix, 0)
        GLES30.glUniform3f(oceanShader.loc("uCamPos"), camPos.x, camPos.y, camPos.z)
        GLES30.glUniform3fv(oceanShader.loc("uSunDir"), 1, Shaders.SUN_DIR, 0)
        GLES30.glUniform3fv(oceanShader.loc("uFogColor"), 1, fogColor, 0)
        GLES30.glUniform1f(oceanShader.loc("uTime"), worldTime)
        GLES30.glUniform1f(oceanShader.loc("uFogStart"), fogStart)
        GLES30.glUniform1f(oceanShader.loc("uFogEnd"), fogEnd)
        worldMeshes.ocean.draw()

        // 5. GROUNDED SOFT SHADOWS UNDER ALL BIKES
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        fxShader.use()
        GLES30.glUniformMatrix4fv(fxShader.loc("uViewProj"), 1, false, viewProjMatrix, 0)
        GLES30.glUniform4f(fxShader.loc("uColor"), 0.03f, 0.02f, 0.06f, 0.44f)
        GLES30.glUniform1f(fxShader.loc("uSoftCircle"), 1f)
        for (bike in allBikes) {
            Matrix.setIdentityM(modelMatrix, 0)
            // Shift drop shadow subtly opposite the low sunset sun direction!
            Matrix.translateM(modelMatrix, 0, bike.position.x + 0.85f, bike.position.y + 0.04f, bike.position.z + 0.42f)
            Matrix.rotateM(modelMatrix, 0, bike.heading * MathUtil.RAD_TO_DEG, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, 1.25f + abs(bike.leanAngle) * 0.45f, 1f, 1.45f)
            GLES30.glUniformMatrix4fv(fxShader.loc("uModel"), 1, false, modelMatrix, 0)
            worldMeshes.shadowQuad.draw()
        }
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)

        // 6. REAL TEXTURED GLB MOTORCYCLES & RIDER (procedural fallback only
        // if an asset ever fails to load on a device).
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        if (realBikeModels.isNotEmpty() && realRiderModel != null) {
            pbrShader.use()
            GLES30.glUniformMatrix4fv(pbrShader.loc("uViewProj"), 1, false, viewProjMatrix, 0)
            GLES30.glUniform3f(pbrShader.loc("uCamPos"), camPos.x, camPos.y, camPos.z)
            GLES30.glUniform3fv(pbrShader.loc("uSunDir"), 1, Shaders.SUN_DIR, 0)
            GLES30.glUniform3fv(pbrShader.loc("uFogColor"), 1, fogColor, 0)
            GLES30.glUniform1f(pbrShader.loc("uFogStart"), fogStart)
            GLES30.glUniform1f(pbrShader.loc("uFogEnd"), fogEnd)
            GLES30.glUniform1i(pbrShader.loc("uBaseColor"), 0)
            GLES30.glUniform1i(pbrShader.loc("uOrm"), 1)
            GLES30.glUniform1i(pbrShader.loc("uNormalMap"), 2)
            bindShadowMap(pbrShader)
            for (bike in allBikes) renderRealBikeAndRider(bike)

            // Crisp emissive head/brake lights over the real model.
            litShader.use()
            GLES30.glUniformMatrix4fv(litShader.loc("uViewProj"), 1, false, viewProjMatrix, 0)
            GLES30.glUniform3f(litShader.loc("uCamPos"), camPos.x, camPos.y, camPos.z)
            GLES30.glUniform3fv(litShader.loc("uSunDir"), 1, Shaders.SUN_DIR, 0)
            GLES30.glUniform3fv(litShader.loc("uFogColor"), 1, fogColor, 0)
            GLES30.glUniform1f(litShader.loc("uFogStart"), fogStart)
            GLES30.glUniform1f(litShader.loc("uFogEnd"), fogEnd)
            GLES30.glUniform1f(litShader.loc("uUseTint"), 0f)
            GLES30.glUniform1f(litShader.loc("uUseGroundTextures"), 0f)
            GLES30.glUniform1f(litShader.loc("uSpecStrength"), 0.88f)
            GLES30.glUniform1f(litShader.loc("uTime"), worldTime)
            bindShadowMap(litShader)
            for (bike in allBikes) renderBikeLights(bike)
        } else {
            litShader.use()
            GLES30.glUniformMatrix4fv(litShader.loc("uViewProj"), 1, false, viewProjMatrix, 0)
            GLES30.glUniform3f(litShader.loc("uCamPos"), camPos.x, camPos.y, camPos.z)
            GLES30.glUniform3fv(litShader.loc("uSunDir"), 1, Shaders.SUN_DIR, 0)
            GLES30.glUniform3fv(litShader.loc("uFogColor"), 1, fogColor, 0)
            GLES30.glUniform1f(litShader.loc("uFogStart"), fogStart)
            GLES30.glUniform1f(litShader.loc("uFogEnd"), fogEnd)
            GLES30.glUniform1f(litShader.loc("uUseTint"), 1f)
            GLES30.glUniform1f(litShader.loc("uUseGroundTextures"), 0f)
            GLES30.glUniform1f(litShader.loc("uSpecStrength"), 0.88f)
            GLES30.glUniform1f(litShader.loc("uTime"), worldTime)
            bindShadowMap(litShader)
            for (bike in allBikes) renderBikeAndRider(bike)
        }

        // 7. ACTIVE CHECKPOINT LIGHT ARCH (in Race Mode)
        if (mode == GameMode.RACE && phase != GamePhase.MAIN_MENU) {
            val gate = roadNetwork.checkpoints[playerBike.nextCheckpoint]
            val yaw = MathUtil.headingFromXZ(gate.forward.x, gate.forward.z) * MathUtil.RAD_TO_DEG
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, gate.position.x, gate.position.y, gate.position.z)
            Matrix.rotateM(modelMatrix, 0, yaw, 0f, 1f, 0f)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
            GLES30.glDepthMask(false)
            fxShader.use()
            GLES30.glUniformMatrix4fv(fxShader.loc("uViewProj"), 1, false, viewProjMatrix, 0)
            GLES30.glUniformMatrix4fv(fxShader.loc("uModel"), 1, false, modelMatrix, 0)
            GLES30.glUniform1f(fxShader.loc("uSoftCircle"), 0f)
            val pulse = 0.65f + 0.35f * sin(worldTime * 5.0f)
            if (gate.isFinish) {
                GLES30.glUniform4f(fxShader.loc("uColor"), 1.0f, 0.72f, 0.16f, 0.75f * pulse)
            } else {
                GLES30.glUniform4f(fxShader.loc("uColor"), 0.14f, 0.86f, 0.96f, 0.68f * pulse)
            }
            worldMeshes.checkpointArch.draw()
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
        }

        // 8. EXHAUST SHIFT FLAMES & TIRE DRIFT SMOKE PARTICLES
        renderParticles()
    }


    private fun bindTextures(textures: IntArray) {
        for (i in textures.indices) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + i)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[i])
        }
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    private fun bikeRootMatrix(bike: BikeState): FloatArray {
        Matrix.setIdentityM(bikeRootMatrix, 0)
        Matrix.translateM(bikeRootMatrix, 0, bike.position.x, bike.position.y, bike.position.z)
        Matrix.rotateM(bikeRootMatrix, 0, bike.heading * MathUtil.RAD_TO_DEG, 0f, 1f, 0f)
        Matrix.rotateM(bikeRootMatrix, 0, bike.leanAngle * MathUtil.RAD_TO_DEG, 0f, 0f, 1f)
        Matrix.translateM(bikeRootMatrix, 0, 0f, 0f, BikeMeshFactory.REAR_WHEEL_Z)
        Matrix.rotateM(bikeRootMatrix, 0, -bike.pitchAngle * MathUtil.RAD_TO_DEG, 1f, 0f, 0f)
        Matrix.translateM(bikeRootMatrix, 0, 0f, 0f, -BikeMeshFactory.REAR_WHEEL_Z)
        return bikeRootMatrix
    }

    private fun realBikeModelFor(bike: BikeState): GlbModel = when {
        bike.isPlayer -> realBikeModels[0]
        bike.id % 2 == 1 -> realBikeModels[1]
        else -> realBikeModels[2]
    }

    private fun realBikeMatrix(bike: BikeState, model: GlbModel): FloatArray {
        val root = bikeRootMatrix(bike)
        System.arraycopy(root, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, bike.suspensionOffset * 0.55f, 0f)
        Matrix.scaleM(modelMatrix, 0, 0.94f, 0.94f, 0.94f)
        Matrix.translateM(modelMatrix, 0, 0f, -model.minY, 0f)
        return modelMatrix
    }

    private fun realRiderMatrix(bike: BikeState): FloatArray {
        val root = bikeRootMatrix(bike)
        System.arraycopy(root, 0, modelMatrix, 0, 16)
        Matrix.translateM(
            modelMatrix, 0,
            -bike.riderLateralShift * 0.16f,
            0.74f + bike.suspensionOffset * 0.45f,
            -0.22f + bike.riderForeAft * 0.09f,
        )
        Matrix.rotateM(modelMatrix, 0, bike.riderLateralShift * 11f, 0f, 0f, 1f)
        Matrix.rotateM(
            modelMatrix, 0,
            bike.riderTuck * 7f + bike.riderForeAft * 6f,
            1f, 0f, 0f,
        )
        Matrix.scaleM(modelMatrix, 0, 0.95f, 0.95f, 0.95f)
        return modelMatrix
    }

    private fun renderRealBikeAndRider(bike: BikeState) {
        val model = realBikeModelFor(bike)
        val bikeMatrix = realBikeMatrix(bike, model)
        GLES30.glUniformMatrix4fv(pbrShader.loc("uModel"), 1, false, bikeMatrix, 0)
        GLES30.glUniform3fv(pbrShader.loc("uTint"), 1, bike.livery.primaryColor, 0)
        GLES30.glUniform1f(pbrShader.loc("uTintStrength"), if (bike.isPlayer) 0.06f else 0.34f)
        model.draw()

        if (bike.isPlayer && cameraMode == CameraMode.ONBOARD && phase != GamePhase.MAIN_MENU) return
        val rider = realRiderModel ?: return
        val riderMatrix = realRiderMatrix(bike)
        GLES30.glUniformMatrix4fv(pbrShader.loc("uModel"), 1, false, riderMatrix, 0)
        GLES30.glUniform3fv(pbrShader.loc("uTint"), 1, bike.livery.primaryColor, 0)
        GLES30.glUniform1f(pbrShader.loc("uTintStrength"), 0.42f)
        rider.draw()
    }

    private fun renderBikeLights(bike: BikeState) {
        val root = bikeRootMatrix(bike)
        System.arraycopy(root, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, bike.suspensionOffset * 0.55f, 0f)
        GLES30.glUniformMatrix4fv(litShader.loc("uModel"), 1, false, modelMatrix, 0)
        GLES30.glUniform1f(litShader.loc("uEmissiveBoost"), 1.15f)
        bikeMeshes.headLight.draw()
        GLES30.glUniform1f(litShader.loc("uEmissiveBoost"), 0.35f + bike.brakeIntensity * 3.4f)
        bikeMeshes.brakeLight.draw()
        GLES30.glUniform1f(litShader.loc("uEmissiveBoost"), 0f)
    }

    private fun renderBikeAndRider(bike: BikeState) {
        val mModelLoc = litShader.loc("uModel")
        val uTintLoc = litShader.loc("uTint")
        val uEmissiveLoc = litShader.loc("uEmissiveBoost")

        // Root transform: world position -> yaw heading -> roll lean (around +Z) -> pitch (wheelie/dive around +X)
        Matrix.setIdentityM(bikeRootMatrix, 0)
        Matrix.translateM(bikeRootMatrix, 0, bike.position.x, bike.position.y, bike.position.z)
        Matrix.rotateM(bikeRootMatrix, 0, bike.heading * MathUtil.RAD_TO_DEG, 0f, 1f, 0f)
        // Right-handed +Z forward: +leanDeg leans RIGHT (-X)
        Matrix.rotateM(bikeRootMatrix, 0, bike.leanAngle * MathUtil.RAD_TO_DEG, 0f, 0f, 1f)
        // Pivot wheelie nicely around rear tire contact patch!
        Matrix.translateM(bikeRootMatrix, 0, 0f, 0f, BikeMeshFactory.REAR_WHEEL_Z)
        Matrix.rotateM(bikeRootMatrix, 0, -bike.pitchAngle * MathUtil.RAD_TO_DEG, 1f, 0f, 0f)
        Matrix.translateM(bikeRootMatrix, 0, 0f, 0f, -BikeMeshFactory.REAR_WHEEL_Z)

        // Chassis + subtle brake-dive body drop
        System.arraycopy(bikeRootMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, bike.suspensionOffset * 0.55f, 0f)
        GLES30.glUniformMatrix4fv(mModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform3fv(uTintLoc, 1, bike.livery.primaryColor, 0)
        GLES30.glUniform1f(uEmissiveLoc, 0f)
        bikeMeshes.chassis.draw()

        // Headlights (crisp warm twin LED)
        GLES30.glUniform1f(uEmissiveLoc, 1.15f)
        bikeMeshes.headLight.draw()

        // Tail / LED Brake Light (flares intensely crimson when braking!)
        GLES30.glUniform1f(uEmissiveLoc, 0.35f + bike.brakeIntensity * 3.4f)
        bikeMeshes.brakeLight.draw()
        GLES30.glUniform1f(uEmissiveLoc, 0f)

        // Rear spinning wheel
        System.arraycopy(bikeRootMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, BikeMeshFactory.WHEEL_Y, BikeMeshFactory.REAR_WHEEL_Z)
        Matrix.rotateM(modelMatrix, 0, bike.wheelAngle * MathUtil.RAD_TO_DEG, 1f, 0f, 0f)
        GLES30.glUniformMatrix4fv(mModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform3fv(uTintLoc, 1, bike.livery.rimColor, 0)
        bikeMeshes.wheel.draw()

        // Front steering USD forks + clip-on handlebars
        System.arraycopy(bikeRootMatrix, 0, tempMatrix, 0, 16)
        Matrix.translateM(tempMatrix, 0, 0f, BikeMeshFactory.STEER_PIVOT_Y + bike.suspensionOffset * 0.6f, BikeMeshFactory.STEER_PIVOT_Z)
        Matrix.rotateM(tempMatrix, 0, -bike.steerVisual * MathUtil.RAD_TO_DEG, 0f, 1f, 0f)
        GLES30.glUniformMatrix4fv(mModelLoc, 1, false, tempMatrix, 0)
        GLES30.glUniform3fv(uTintLoc, 1, bike.livery.primaryColor, 0)
        bikeMeshes.frontFork.draw()

        // Front spinning wheel attached to steered fork assembly!
        System.arraycopy(tempMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(
            modelMatrix, 0,
            0f,
            BikeMeshFactory.WHEEL_Y - BikeMeshFactory.STEER_PIVOT_Y,
            BikeMeshFactory.FRONT_WHEEL_Z - BikeMeshFactory.STEER_PIVOT_Z,
        )
        Matrix.rotateM(modelMatrix, 0, bike.wheelAngle * MathUtil.RAD_TO_DEG, 1f, 0f, 0f)
        GLES30.glUniformMatrix4fv(mModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform3fv(uTintLoc, 1, bike.livery.rimColor, 0)
        bikeMeshes.wheel.draw()

        // Skip rendering player's own torso/head in ONBOARD cockpit camera so view stays crystal clear!
        if (bike.isPlayer && cameraMode == CameraMode.ONBOARD && phase != GamePhase.MAIN_MENU) {
            return
        }

        // === ARTICULATED HUMAN RIDER ===
        // Hip anchor shifts laterally toward INSIDE of turn (-X for right turn) and fore/aft for brake/accel!
        val hipX = -bike.riderLateralShift * 0.14f
        val hipZ = -0.22f + bike.riderForeAft * 0.11f
        val hipY = 0.78f + bike.suspensionOffset * 0.45f
        val torsoPitchDeg = (bike.riderTuck * 22f) + (bike.riderForeAft * 14f)
        val torsoLeanDeg = bike.riderLateralShift * 14f

        System.arraycopy(bikeRootMatrix, 0, riderTorsoMatrix, 0, 16)
        Matrix.translateM(riderTorsoMatrix, 0, hipX, hipY, hipZ)
        Matrix.rotateM(riderTorsoMatrix, 0, torsoLeanDeg, 0f, 0f, 1f)
        Matrix.rotateM(riderTorsoMatrix, 0, torsoPitchDeg, 1f, 0f, 0f)
        GLES30.glUniformMatrix4fv(mModelLoc, 1, false, riderTorsoMatrix, 0)
        GLES30.glUniform3fv(uTintLoc, 1, bike.livery.primaryColor, 0)
        bikeMeshes.riderTorso.draw()

        // Rider Head / Full-Face Helmet turns toward the TURN EXIT!
        System.arraycopy(riderTorsoMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, 0.50f, 0.16f)
        Matrix.rotateM(modelMatrix, 0, bike.riderHeadYaw * MathUtil.RAD_TO_DEG, 0f, 1f, 0f)
        // Counter-pitch head slightly so eyes stay locked on the horizon!
        Matrix.rotateM(modelMatrix, 0, -torsoPitchDeg * 0.65f, 1f, 0f, 0f)
        GLES30.glUniformMatrix4fv(mModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform3fv(uTintLoc, 1, bike.livery.helmetColor, 0)
        bikeMeshes.riderHead.draw()

        // Left Arm (+X side) & Right Arm (-X side) reaching onto handlebars
        GLES30.glUniform3fv(uTintLoc, 1, bike.livery.primaryColor, 0)
        System.arraycopy(riderTorsoMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0.18f, 0.41f, 0.12f)
        Matrix.rotateM(modelMatrix, 0, -bike.steerVisual * 26f, 0f, 1f, 0f)
        GLES30.glUniformMatrix4fv(mModelLoc, 1, false, modelMatrix, 0)
        bikeMeshes.riderArmLeft.draw()

        System.arraycopy(riderTorsoMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, -0.18f, 0.41f, 0.12f)
        Matrix.rotateM(modelMatrix, 0, -bike.steerVisual * 26f, 0f, 1f, 0f)
        GLES30.glUniformMatrix4fv(mModelLoc, 1, false, modelMatrix, 0)
        bikeMeshes.riderArmRight.draw()

        // Left & Right Legs with DRAMATIC INSIDE KNEE-OUT APEX POSTURE!
        // Right turn -> riderKneeOut > 0 -> RIGHT knee (side=-1, -X) swings OUTWARD (-X)!
        val rightKneeSwing = bike.riderKneeOut.coerceAtLeast(0f) * 34f
        val leftKneeSwing = (-bike.riderKneeOut).coerceAtLeast(0f) * 34f

        // Left Thigh & Shin (+X side)
        System.arraycopy(bikeRootMatrix, 0, tempMatrix, 0, 16)
        Matrix.translateM(tempMatrix, 0, hipX + 0.12f, hipY - 0.04f, hipZ + 0.02f)
        Matrix.rotateM(tempMatrix, 0, leftKneeSwing, 0f, 1f, 0f)
        Matrix.rotateM(tempMatrix, 0, -leftKneeSwing * 0.45f, 0f, 0f, 1f)
        GLES30.glUniformMatrix4fv(mModelLoc, 1, false, tempMatrix, 0)
        bikeMeshes.riderThighLeft.draw()
        Matrix.translateM(tempMatrix, 0, 0.14f, -0.16f, 0.32f)
        Matrix.rotateM(tempMatrix, 0, -leftKneeSwing * 0.7f, 0f, 1f, 0f)
        GLES30.glUniformMatrix4fv(mModelLoc, 1, false, tempMatrix, 0)
        bikeMeshes.riderShinLeft.draw()

        // Right Thigh & Shin (-X side)
        System.arraycopy(bikeRootMatrix, 0, tempMatrix, 0, 16)
        Matrix.translateM(tempMatrix, 0, hipX - 0.12f, hipY - 0.04f, hipZ + 0.02f)
        Matrix.rotateM(tempMatrix, 0, -rightKneeSwing, 0f, 1f, 0f)
        Matrix.rotateM(tempMatrix, 0, rightKneeSwing * 0.45f, 0f, 0f, 1f)
        GLES30.glUniformMatrix4fv(mModelLoc, 1, false, tempMatrix, 0)
        bikeMeshes.riderThighRight.draw()
        Matrix.translateM(tempMatrix, 0, -0.14f, -0.16f, 0.32f)
        Matrix.rotateM(tempMatrix, 0, rightKneeSwing * 0.7f, 0f, 1f, 0f)
        GLES30.glUniformMatrix4fv(mModelLoc, 1, false, tempMatrix, 0)
        bikeMeshes.riderShinRight.draw()
    }

    private fun renderParticles() {
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glDepthMask(false)
        fxShader.use()
        GLES30.glUniformMatrix4fv(fxShader.loc("uViewProj"), 1, false, viewProjMatrix, 0)
        GLES30.glUniform1f(fxShader.loc("uSoftCircle"), 1f)

        val camYaw = MathUtil.headingFromXZ(camPos.x - camLook.x, camPos.z - camLook.z) * MathUtil.RAD_TO_DEG

        for (p in particles) {
            if (!p.active) continue
            val t = p.life / p.maxLife
            val alpha = (1f - t) * if (p.additive) 0.90f else 0.42f
            GLES30.glBlendFunc(
                GLES30.GL_SRC_ALPHA,
                if (p.additive) GLES30.GL_ONE else GLES30.GL_ONE_MINUS_SRC_ALPHA,
            )
            GLES30.glUniform4f(fxShader.loc("uColor"), p.r, p.g, p.b, alpha)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, p.y, p.z)
            Matrix.rotateM(modelMatrix, 0, camYaw, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, p.size, p.size, p.size)
            GLES30.glUniformMatrix4fv(fxShader.loc("uModel"), 1, false, modelMatrix, 0)
            worldMeshes.fxQuad.draw()
        }

        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun emitHudNow() {
        val sorted = RaceRanking.classify(allBikes)
        val playerRank = sorted.indexOfFirst { it.isPlayer } + 1
        val totalDist = BikePhysics.TOTAL_RACE_LAPS * roadNetwork.totalMainLength
        val remaining = (totalDist - playerBike.totalRaceDistance).toInt().coerceAtLeast(0)

        // Upcoming sharp turn sign for smooth guidance
        val n = roadNetwork.mainSamples.size
        var maxCurv = 0f
        if (playerBike.onMainLoop && abs(playerBike.speed) > 15f) {
            for (k in 6..18) {
                val c = roadNetwork.mainSamples[(playerBike.trackIndex + k) % n].curvature
                if (abs(c) > abs(maxCurv)) maxCurv = c
            }
        }
        val turnSign = when {
            maxCurv > 0.0085f -> 1   // Right
            maxCurv < -0.0085f -> -1 // Left
            else -> 0
        }

        val dots = allBikes.map { b ->
            val r = (b.livery.primaryColor[0] * 255).toInt().coerceIn(0, 255)
            val g = (b.livery.primaryColor[1] * 255).toInt().coerceIn(0, 255)
            val bl = (b.livery.primaryColor[2] * 255).toInt().coerceIn(0, 255)
            val argb = (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or bl.toLong()
            MinimapBikeDot(b.id, b.isPlayer, b.position.x, b.position.z, b.heading, argb)
        }

        val activeCp = if (mode == GameMode.RACE) {
            val g = roadNetwork.checkpoints[playerBike.nextCheckpoint]
            g.position.x to g.position.z
        } else null

        val results = if (phase == GamePhase.FINISHED) {
            var previousDisplayTime = 0f
            sorted.mapIndexed { idx, b ->
                val r = (b.livery.primaryColor[0] * 255).toInt().coerceIn(0, 255)
                val g = (b.livery.primaryColor[1] * 255).toInt().coerceIn(0, 255)
                val bl = (b.livery.primaryColor[2] * 255).toInt().coerceIn(0, 255)
                val argb = (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or bl.toLong()
                val displayTime = if (b.finished) {
                    b.finishTimeSec
                } else {
                    // Project unfinished riders from remaining distance, but keep
                    // the displayed column monotonic with official classification.
                    val remainingMeters = (totalDist - b.totalRaceDistance).coerceAtLeast(0f)
                    val projected = raceTimeSec + remainingMeters / abs(b.speed).coerceAtLeast(12f)
                    maxOf(projected, previousDisplayTime + 0.1f)
                }
                previousDisplayTime = displayTime
                RaceResultRow(
                    rank = idx + 1,
                    nameFa = if (b.isPlayer) "شما (${b.livery.nameFa})" else b.livery.nameFa,
                    isPlayer = b.isPlayer,
                    timeSec = displayTime,
                    colorArgb = argb,
                )
            }
        } else emptyList()

        onHudUpdate(
            HudState(
                phase = phase,
                mode = mode,
                quality = quality,
                cameraMode = cameraMode,
                soundEnabled = soundEnabled,
                speedKmh = (abs(playerBike.speed) * 3.6f).toInt(),
                gear = playerBike.gear,
                rpmRatio = MathUtil.clamp((playerBike.rpm - 1600f) / 11800f, 0f, 1f),
                lap = playerBike.lap.coerceAtMost(BikePhysics.TOTAL_RACE_LAPS),
                totalLaps = BikePhysics.TOTAL_RACE_LAPS,
                rank = playerRank,
                totalRacers = allBikes.size,
                distanceRemainingMeters = remaining,
                raceTimeSec = raceTimeSec,
                countdownValue = kotlin.math.ceil(countdownTimer.toDouble()).toInt().coerceIn(0, 3),
                activeZone = playerBike.currentZone,
                isWheelie = playerBike.wheelieAmount > 0.25f,
                isDrifting = playerBike.driftIntensity > 0.25f,
                isBraking = playerBike.brakeIntensity > 0.2f,
                wrongWay = playerBike.wrongWay,
                sharpTurnSign = turnSign,
                bikeDots = dots,
                activeCheckpointXZ = activeCp,
                results = results,
            )
        )
    }

    fun release() {
        try {
            if (::worldMeshes.isInitialized) worldMeshes.release()
            if (::bikeMeshes.isInitialized) bikeMeshes.release()
            if (::skyShader.isInitialized) skyShader.release()
            if (::roadShader.isInitialized) roadShader.release()
            if (::oceanShader.isInitialized) oceanShader.release()
            if (::litShader.isInitialized) litShader.release()
            if (::fxShader.isInitialized) fxShader.release()
            if (::pbrShader.isInitialized) pbrShader.release()
            if (::depthShader.isInitialized) depthShader.release()
            if (shadowTexture != 0) GLES30.glDeleteTextures(1, intArrayOf(shadowTexture), 0)
            if (shadowFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(shadowFbo), 0)
            realBikeModels.forEach { it.release() }
            realRiderModel?.release()
            if (asphaltTextures.isNotEmpty()) {
                GLES30.glDeleteTextures(asphaltTextures.size, asphaltTextures, 0)
            }
            if (groundTextures.isNotEmpty()) {
                GLES30.glDeleteTextures(groundTextures.size, groundTextures, 0)
            }
        } catch (_: Exception) {
        }
    }
}
