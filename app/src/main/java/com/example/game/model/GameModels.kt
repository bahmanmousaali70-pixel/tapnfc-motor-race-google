package com.example.game.model

import com.example.game.math.Vec3

enum class GamePhase {
    MAIN_MENU,
    COUNTDOWN,
    PLAYING,
    PAUSED,
    FINISHED,
}

enum class GameMode {
    RACE,
    FREE_ROAM,
}

enum class GraphicsQuality(val storageKey: String, val drawDistance: Float, val propDensity: Int) {
    LOW("low", 360f, 1),
    MEDIUM("medium", 540f, 2),
    HIGH("high", 760f, 3),
}

enum class CameraMode {
    CHASE_CLOSE,
    CHASE_WIDE,
    ONBOARD,
    ACTION_SIDE,
    ;

    fun next(): CameraMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

enum class RoadZone {
    CIRCUIT,
    COAST,
    BRIDGE,
    MOUNTAIN,
    TUNNEL,
    CITY,
    CONNECTOR,
}

data class BikeLivery(
    val id: Int,
    val nameFa: String,
    val primaryColor: FloatArray,   // Fairing / tank
    val secondaryColor: FloatArray, // Stripes / cowl
    val rimColor: FloatArray,
    val suitColor: FloatArray,
    val helmetColor: FloatArray,
)

object BikeLiveries {
    val PLAYER = BikeLivery(
        id = 0,
        nameFa = "نارنجی غروب",
        primaryColor = floatArrayOf(1.0f, 0.36f, 0.12f),
        secondaryColor = floatArrayOf(0.98f, 0.96f, 0.92f),
        rimColor = floatArrayOf(1.0f, 0.56f, 0.15f),
        suitColor = floatArrayOf(0.14f, 0.16f, 0.22f),
        helmetColor = floatArrayOf(1.0f, 0.42f, 0.12f),
    )

    val RIVALS = listOf(
        BikeLivery(
            id = 1,
            nameFa = "آبی کوبالت",
            primaryColor = floatArrayOf(0.10f, 0.46f, 0.98f),
            secondaryColor = floatArrayOf(0.92f, 0.97f, 1.0f),
            rimColor = floatArrayOf(0.25f, 0.72f, 1.0f),
            suitColor = floatArrayOf(0.08f, 0.20f, 0.42f),
            helmetColor = floatArrayOf(0.12f, 0.55f, 1.0f),
        ),
        BikeLivery(
            id = 2,
            nameFa = "سبز مسابقه",
            primaryColor = floatArrayOf(0.12f, 0.84f, 0.36f),
            secondaryColor = floatArrayOf(0.10f, 0.12f, 0.15f),
            rimColor = floatArrayOf(0.20f, 0.92f, 0.42f),
            suitColor = floatArrayOf(0.12f, 0.22f, 0.16f),
            helmetColor = floatArrayOf(0.14f, 0.88f, 0.40f),
        ),
        BikeLivery(
            id = 3,
            nameFa = "سفید صدفی",
            primaryColor = floatArrayOf(0.96f, 0.96f, 0.98f),
            secondaryColor = floatArrayOf(0.96f, 0.74f, 0.18f),
            rimColor = floatArrayOf(0.96f, 0.78f, 0.24f),
            suitColor = floatArrayOf(0.22f, 0.22f, 0.26f),
            helmetColor = floatArrayOf(0.96f, 0.96f, 0.98f),
        ),
        BikeLivery(
            id = 4,
            nameFa = "قرمز یاقوتی",
            primaryColor = floatArrayOf(0.92f, 0.12f, 0.18f),
            secondaryColor = floatArrayOf(0.15f, 0.15f, 0.18f),
            rimColor = floatArrayOf(0.95f, 0.22f, 0.22f),
            suitColor = floatArrayOf(0.28f, 0.10f, 0.12f),
            helmetColor = floatArrayOf(0.92f, 0.14f, 0.18f),
        ),
        BikeLivery(
            id = 5,
            nameFa = "فیروزه‌ای ساحل",
            primaryColor = floatArrayOf(0.08f, 0.80f, 0.84f),
            secondaryColor = floatArrayOf(0.12f, 0.16f, 0.26f),
            rimColor = floatArrayOf(0.18f, 0.90f, 0.92f),
            suitColor = floatArrayOf(0.12f, 0.24f, 0.30f),
            helmetColor = floatArrayOf(0.12f, 0.84f, 0.88f),
        ),
    )
}

data class ControlInput(
    val left: Boolean = false,
    val right: Boolean = false,
    val brake: Boolean = false,
    val throttle: Boolean = false,
)

data class BikeState(
    val id: Int,
    val isPlayer: Boolean,
    val livery: BikeLivery,
    var position: Vec3 = Vec3.ZERO,
    var heading: Float = 0f,           // Yaw around +Y (rad), 0 points toward +Z
    var speed: Float = 0f,             // Forward speed m/s
    var lateralSlip: Float = 0f,       // Controlled rear drift slide speed m/s
    var steerVisual: Float = 0f,       // Handlebar turn angle (rad)
    var leanAngle: Float = 0f,         // Bike roll lean angle (rad), + right, - left
    var pitchAngle: Float = 0f,        // + wheelie nose up, - brake nose dive
    var suspensionOffset: Float = 0f,  // Front fork compression/extension
    var wheelAngle: Float = 0f,        // Accumulated wheel rotation (rad)
    var gear: Int = 1,                 // 1..6
    var rpm: Float = 1800f,            // 1800..13500
    var shiftFlashTimer: Float = 0f,   // Brief exhaust flame pop after shift
    var brakeIntensity: Float = 0f,    // 0..1 for LED brake light & wet reflection
    var driftIntensity: Float = 0f,    // 0..1 for tire smoke & audio
    var wheelieAmount: Float = 0f,     // 0..1 for visual & HUD
    // Rider articulation (all smooth!)
    var riderLateralShift: Float = 0f, // -1 left hang-off, +1 right hang-off
    var riderKneeOut: Float = 0f,      // -1 left knee out, +1 right knee out
    var riderHeadYaw: Float = 0f,      // Turns toward turn exit
    var riderForeAft: Float = 0f,      // +1 forward (brake), -1 back (accel/wheelie)
    var riderTuck: Float = 0f,         // 0 upright, 1 full race tuck
    // Track progress
    var onMainLoop: Boolean = true,
    var trackIndex: Int = 0,
    var trackProgress: Float = 0f,     // Distance along main loop in meters
    var lateralOffset: Float = 0f,     // Signed meters from road center (+ right)
    var lap: Int = 1,
    var nextCheckpoint: Int = 0,
    var totalRaceDistance: Float = 0f,
    var raceDistanceInitialized: Boolean = false,
    var finished: Boolean = false,
    var finishTimeSec: Float = 0f,
    var currentZone: RoadZone = RoadZone.CIRCUIT,
    var wrongWay: Boolean = false,
)

data class MinimapBikeDot(
    val id: Int,
    val isPlayer: Boolean,
    val x: Float,
    val z: Float,
    val heading: Float,
    val colorArgb: Long,
)

data class RaceResultRow(
    val rank: Int,
    val nameFa: String,
    val isPlayer: Boolean,
    val timeSec: Float,
    val colorArgb: Long,
)

data class HudState(
    val phase: GamePhase = GamePhase.MAIN_MENU,
    val mode: GameMode = GameMode.RACE,
    val quality: GraphicsQuality = GraphicsQuality.MEDIUM,
    val cameraMode: CameraMode = CameraMode.CHASE_CLOSE,
    val soundEnabled: Boolean = true,
    val speedKmh: Int = 0,
    val gear: Int = 1,
    val rpmRatio: Float = 0.15f,
    val lap: Int = 1,
    val totalLaps: Int = 2,
    val rank: Int = 1,
    val totalRacers: Int = 6,
    val distanceRemainingMeters: Int = 0,
    val raceTimeSec: Float = 0f,
    val countdownValue: Int = 3,
    val activeZone: RoadZone = RoadZone.CIRCUIT,
    val isWheelie: Boolean = false,
    val isDrifting: Boolean = false,
    val isBraking: Boolean = false,
    val wrongWay: Boolean = false,
    val sharpTurnSign: Int = 0, // -1 left, +1 right, 0 none
    val bikeDots: List<MinimapBikeDot> = emptyList(),
    val activeCheckpointXZ: Pair<Float, Float>? = null,
    val results: List<RaceResultRow> = emptyList(),
)

/**
 * Official race classification.
 *
 * Finished riders always rank ahead of unfinished riders and are ordered by
 * ascending finish time (fastest first). Unfinished riders are ordered by
 * descending continuous race distance. This deliberately does not sort the
 * final table by the fabricated/projected display times of unfinished riders.
 */
object RaceRanking {
    fun classify(bikes: List<BikeState>): List<BikeState> = bikes.sortedWith(
        compareByDescending<BikeState> { it.finished }
            .thenBy { if (it.finished) it.finishTimeSec else Float.MAX_VALUE }
            .thenByDescending { it.totalRaceDistance }
            .thenBy { it.id }
    )
}
