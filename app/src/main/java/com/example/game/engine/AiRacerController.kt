package com.example.game.engine

import com.example.game.math.MathUtil
import com.example.game.model.BikeState
import com.example.game.model.ControlInput
import com.example.game.model.GameMode
import com.example.game.world.RoadNetwork
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Smooth look-ahead AI controller for rival motorcyclists.
 * Uses spline curvature planning + damped pure-pursuit steering + gentle overtaking
 * lane offsets so bikes lean gracefully into corners with ZERO erratic left/right jitter.
 */
class AiRacerController(
    private val roadNetwork: RoadNetwork,
    private val rivalBasePace: Float,
    private val preferredLaneOffset: Float,
) {
    private var smoothedLaneOffset = preferredLaneOffset
    private var smoothedSteerError = 0f

    fun computeInput(
        bike: BikeState,
        player: BikeState,
        allBikes: List<BikeState>,
        mode: GameMode,
        dt: Float,
    ): ControlInput {
        val n = roadNetwork.mainSamples.size
        val baseIdx = if (bike.onMainLoop) bike.trackIndex else findNearestMainIndex(bike)

        // Look ahead scales dynamically with speed for ultra-smooth corner entry
        val lookSteps = (4 + (bike.speed * 0.14f).toInt()).coerceIn(4, 14)
        val targetSample = roadNetwork.mainSamples[(baseIdx + lookSteps) % n]

        // Gently shift lane offset to avoid riding directly inside another bike's line
        var desiredLane = preferredLaneOffset
        for (other in allBikes) {
            if (other.id == bike.id) continue
            val ahead = ((other.trackIndex - baseIdx + n) % n)
            if (ahead in 1..6) {
                val latDiff = other.lateralOffset - smoothedLaneOffset
                if (abs(latDiff) < 2.3f) {
                    desiredLane = if (other.lateralOffset >= 0f) {
                        (other.lateralOffset - 3.6f).coerceAtLeast(-5.5f)
                    } else {
                        (other.lateralOffset + 3.6f).coerceAtMost(5.5f)
                    }
                }
            }
        }
        // Keep well inside curbs/guardrails
        val safeMaxLane = targetSample.width * 0.34f
        desiredLane = MathUtil.clamp(desiredLane, -safeMaxLane, safeMaxLane)
        smoothedLaneOffset = MathUtil.lerp(smoothedLaneOffset, desiredLane, (dt * 1.4f).coerceIn(0f, 1f))

        val targetPos = targetSample.position + targetSample.right * smoothedLaneOffset
        val toTargetX = targetPos.x - bike.position.x
        val toTargetZ = targetPos.z - bike.position.z
        val desiredHeading = atan2(toTargetX, toTargetZ)
        val rawError = MathUtil.wrapAngle(desiredHeading - bike.heading)

        // Low-pass filter error to completely eliminate twitchy left-right oscillation
        smoothedSteerError = MathUtil.lerp(smoothedSteerError, rawError, (dt * 7.5f).coerceIn(0f, 1f))

        // Remember right-handed Y-up: negative angle error = turn RIGHT
        val deadzone = 0.032f
        val left = smoothedSteerError > deadzone
        val right = smoothedSteerError < -deadzone

        // Smooth corner speed planning by looking ahead at upcoming curvature
        var maxUpcomingCurv = 0f
        for (k in 2..14) {
            val c = abs(roadNetwork.mainSamples[(baseIdx + k) % n].curvature)
            if (c > maxUpcomingCurv) maxUpcomingCurv = c
        }

        // Subtle rubber-banding in Race Mode keeps packs exciting and close
        val paceFactor = if (mode == GameMode.RACE) {
            val gap = player.totalRaceDistance - bike.totalRaceDistance
            val catchup = MathUtil.clamp(gap / 260f, -0.10f, 0.14f)
            (rivalBasePace + catchup).coerceIn(0.68f, 1.02f)
        } else {
            // Relaxed scenic coastal cruising in Free Roam
            0.60f * rivalBasePace
        }

        val maxStraightSpeed = 76f * paceFactor
        val cornerLimit = MathUtil.clamp(56f / (1f + maxUpcomingCurv * 115f), 28f, maxStraightSpeed)
        val targetSpeed = cornerLimit.coerceAtMost(maxStraightSpeed)

        val throttle = bike.speed < targetSpeed - 1.5f
        val brake = bike.speed > targetSpeed + 6.5f

        return ControlInput(
            left = left,
            right = right,
            brake = brake,
            throttle = throttle,
        )
    }

    private fun findNearestMainIndex(bike: BikeState): Int {
        var best = 0
        var bestD = Float.MAX_VALUE
        for (s in roadNetwork.mainSamples) {
            val dx = bike.position.x - s.position.x
            val dz = bike.position.z - s.position.z
            val d = dx * dx + dz * dz
            if (d < bestD) {
                bestD = d
                best = s.index
            }
        }
        return best
    }
}
