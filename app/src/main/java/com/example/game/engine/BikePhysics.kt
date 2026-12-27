package com.example.game.engine

import com.example.game.math.MathUtil
import com.example.game.math.Vec3
import com.example.game.model.BikeState
import com.example.game.model.ControlInput
import com.example.game.model.GameMode
import com.example.game.world.RoadNetwork
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

data class PhysicsEvents(
    var shiftedGear: Boolean = false,
    var upshift: Boolean = false,
    var passedCheckpoint: Boolean = false,
    var lapCompleted: Boolean = false,
    var raceFinished: Boolean = false,
)

/**
 * Responsive, realistic-feeling 6-speed sportbike physics with:
 * - Natural rapid acceleration and RPM curve with gearshift torque drop & backfire pop
 * - Strong front/rear braking with fork nose-dive & forward rider weight transfer
 * - Controlled rear-wheel drift/slide when braking hard into corners
 * - Controllable wheelie under strong throttle
 * - Expressive human rider articulation:
 *   - Inside body hang-off toward turn apex
 *   - Inside knee extension
 *   - Head yaw looking into the turn exit
 *   - Weight forward on brake, backward on throttle
 */
class BikePhysics(private val roadNetwork: RoadNetwork) {
    companion object {
        // Max speed per gear (m/s) -> 6th hits ~302 km/h (84 m/s)
        val GEAR_TOP_SPEEDS = floatArrayOf(0f, 24f, 36f, 49f, 61f, 73f, 85f)
        val GEAR_ACCEL_FACTORS = floatArrayOf(0f, 1.48f, 1.24f, 1.02f, 0.85f, 0.72f, 0.58f)
        const val WHEEL_RADIUS = 0.31f
        const val MAX_LEAN_RAD = 0.68f // ~39 degrees
        const val TOTAL_RACE_LAPS = 2
    }

    fun stepBike(
        bike: BikeState,
        input: ControlInput,
        dt: Float,
        mode: GameMode,
        raceTimeSec: Float,
        isCountdown: Boolean = false,
    ): PhysicsEvents {
        val events = PhysicsEvents()
        val safeDt = dt.coerceIn(0.001f, 0.05f)

        if (isCountdown) {
            // Rev engine smoothly at the starting line!
            val targetRpm = if (input.throttle) 10800f else 1900f
            bike.rpm = MathUtil.lerp(bike.rpm, targetRpm, safeDt * 7f)
            bike.brakeIntensity = if (input.brake) 1f else 0f
            bike.riderTuck = MathUtil.lerp(bike.riderTuck, if (input.throttle) 0.45f else 0.1f, safeDt * 5f)
            bike.riderForeAft = MathUtil.lerp(bike.riderForeAft, if (input.throttle) -0.2f else 0f, safeDt * 5f)
            return events
        }

        val speed = bike.speed
        val speedNorm = MathUtil.clamp(speed / 72f, 0f, 1f)

        // === Steering Input (-1 left, +1 right) ===
        val steerInput = when {
            input.left && !input.right -> -1f
            input.right && !input.left -> 1f
            else -> 0f
        }

        // Smooth visual handlebar & lean responsiveness
        val targetSteerVisual = steerInput * MathUtil.lerp(0.32f, 0.10f, speedNorm)
        bike.steerVisual = MathUtil.lerp(bike.steerVisual, targetSteerVisual, safeDt * 12f)

        // === Longitudinal Dynamics: Throttle, Braking & Natural Aerodynamic Drag ===
        val aeroDrag = 0.0014f * speed * speed + 0.08f * speed
        val engineBrake = if (!input.throttle && !input.brake) 2.4f + 0.05f * speed else 0f
        val cornerScrub = abs(bike.leanAngle) * (1.2f + speed * 0.032f)

        var accel = -aeroDrag - engineBrake - cornerScrub

        val gearTop = GEAR_TOP_SPEEDS[bike.gear]
        val gearFactor = GEAR_ACCEL_FACTORS[bike.gear]

        if (input.throttle) {
            val baseDrive = 26.5f * gearFactor
            // Strong mid-to-top powerband tapering gently only at very top of gear
            val rpmBand = MathUtil.clamp(1f - (speed / (gearTop * 1.12f)), 0.35f, 1.0f)
            val shiftCut = if (bike.shiftFlashTimer > 0.14f) 0.45f else 1.0f
            accel += baseDrive * (0.62f + 0.38f * rpmBand) * shiftCut
        }

        var brakeTarget = 0f
        if (input.brake) {
            if (speed > 1.2f) {
                // Strong progressive sportbike braking
                val brakeForce = 31.0f + 0.14f * speed
                accel -= brakeForce
                brakeTarget = 1.0f
            } else {
                // Gentle reverse / parking crawl if stopped and holding brake
                accel = -5.5f
                brakeTarget = 0.6f
            }
        }
        bike.brakeIntensity = MathUtil.lerp(bike.brakeIntensity, brakeTarget, safeDt * 14f)

        // Soft top speed cap
        var newSpeed = speed + accel * safeDt
        if (newSpeed > 84.5f) newSpeed = 84.5f
        if (newSpeed < -5.0f) newSpeed = -5.0f
        if (!input.throttle && !input.brake && abs(newSpeed) < 0.25f) newSpeed = 0f
        bike.speed = newSpeed

        // === Automatic 6-Speed Sequential Gearbox + Shift Flame Pop ===
        if (bike.shiftFlashTimer > 0f) {
            bike.shiftFlashTimer = max(0f, bike.shiftFlashTimer - safeDt)
        }
        val prevGear = bike.gear
        val absSpeed = abs(bike.speed)
        if (bike.gear < 6 && absSpeed > GEAR_TOP_SPEEDS[bike.gear] * 0.91f && input.throttle) {
            bike.gear += 1
            bike.shiftFlashTimer = 0.22f
            events.shiftedGear = true
            events.upshift = true
        } else if (bike.gear > 1 && absSpeed < GEAR_TOP_SPEEDS[bike.gear - 1] * 0.72f) {
            bike.gear -= 1
            events.shiftedGear = true
            events.upshift = false
        }
        if (prevGear != bike.gear && events.upshift) {
            bike.pitchAngle += 0.04f // Brief torque kick on upshift!
        }

        // Smooth inline-4 RPM computation
        val gearMin = if (bike.gear == 1) 0f else GEAR_TOP_SPEEDS[bike.gear - 1] * 0.62f
        val gearSpan = (GEAR_TOP_SPEEDS[bike.gear] - gearMin).coerceAtLeast(8f)
        val rawRpmRatio = MathUtil.clamp((absSpeed - gearMin) / gearSpan, 0f, 1.0f)
        val targetRpm = 1750f + rawRpmRatio * 11400f + if (input.throttle) 450f else -250f
        bike.rpm = MathUtil.lerp(bike.rpm, MathUtil.clamp(targetRpm, 1650f, 13400f), safeDt * 11f)

        // === Turning, Leaning & Controlled Rear-Wheel Drift ===
        val turnAuthority = MathUtil.clamp(absSpeed / 6.5f, 0f, 1f) *
            MathUtil.lerp(1.0f, 0.56f, speedNorm)
        val brakingDriftBonus = if (input.brake && absSpeed > 18f && steerInput != 0f) 1.28f else 1.0f
        val targetLean = steerInput * MAX_LEAN_RAD * MathUtil.clamp(absSpeed / 12f, 0f, 1f)

        // Dynamic counter-steering snap feel
        val leanSpeed = if (steerInput != 0f) 6.2f else 5.2f
        bike.leanAngle = MathUtil.lerp(bike.leanAngle, targetLean, safeDt * leanSpeed)

        // Right-handed Y-up: turning RIGHT (steerInput > 0) decreases heading!
        val yawRate = -bike.leanAngle * 1.98f * turnAuthority * brakingDriftBonus
        if (bike.speed >= 0f) {
            bike.heading = MathUtil.wrapAngle(bike.heading + yawRate * safeDt)
        } else {
            bike.heading = MathUtil.wrapAngle(bike.heading - yawRate * safeDt * 0.5f)
        }

        // Controlled rear drift slide
        val targetDriftIntensity = when {
            input.brake && abs(bike.leanAngle) > 0.25f && absSpeed > 16f ->
                MathUtil.clamp((abs(bike.leanAngle) - 0.2f) * 1.8f, 0f, 1f)
            abs(bike.leanAngle) > 0.58f && absSpeed > 42f ->
                MathUtil.clamp((abs(bike.leanAngle) - 0.52f) * 2.2f, 0f, 0.65f)
            else -> 0f
        }
        bike.driftIntensity = MathUtil.lerp(bike.driftIntensity, targetDriftIntensity, safeDt * 7.5f)
        val targetSlip = steerInput * bike.driftIntensity * 4.8f
        bike.lateralSlip = MathUtil.lerp(bike.lateralSlip, targetSlip, safeDt * 6f)

        // === Wheelie & Braking Nose-Dive Pitch ===
        val wheelieEligible = input.throttle && !input.brake &&
            abs(bike.leanAngle) < 0.20f &&
            bike.gear in 1..3 &&
            bike.speed in 12f..50f
        val targetWheelie = if (wheelieEligible) {
            val gearWeight = when (bike.gear) {
                1 -> 1.0f
                2 -> 0.85f
                else -> 0.48f
            }
            gearWeight * MathUtil.clamp((bike.speed - 11f) / 14f, 0f, 1f)
        } else 0f
        bike.wheelieAmount = MathUtil.lerp(
            bike.wheelieAmount,
            targetWheelie,
            safeDt * if (targetWheelie > bike.wheelieAmount) 2.2f else 5.5f,
        )

        val brakeDivePitch = -bike.brakeIntensity * MathUtil.clamp(absSpeed / 22f, 0f, 1f) * 0.085f
        val wheeliePitch = bike.wheelieAmount * 0.26f
        val targetPitch = brakeDivePitch + wheeliePitch + if (input.throttle && !wheelieEligible) 0.02f else 0f
        bike.pitchAngle = MathUtil.lerp(bike.pitchAngle, targetPitch, safeDt * 6.5f)

        // Front suspension travel
        val targetSusp = -bike.brakeIntensity * 0.065f + bike.wheelieAmount * 0.055f
        bike.suspensionOffset = MathUtil.lerp(bike.suspensionOffset, targetSusp, safeDt * 9f)

        // === Human Rider Articulation (Exact cornering, brake & accel kinematics!) ===
        val leanNorm = MathUtil.clamp(bike.leanAngle / MAX_LEAN_RAD, -1f, 1f)
        // Inside hang-off shifts rider's torso toward the inside of the turn
        bike.riderLateralShift = MathUtil.lerp(bike.riderLateralShift, leanNorm, safeDt * 6.5f)
        // Inside knee juts out sharply when leaning past ~12 degrees
        val targetKnee = if (abs(leanNorm) > 0.18f) {
            MathUtil.clamp((abs(leanNorm) - 0.18f) / 0.55f, 0f, 1f) * if (leanNorm > 0f) 1f else -1f
        } else 0f
        bike.riderKneeOut = MathUtil.lerp(bike.riderKneeOut, targetKnee, safeDt * 7.2f)
        // Rider turns head smoothly toward the turn exit (opposite heading sign matches inside turn!)
        bike.riderHeadYaw = MathUtil.lerp(bike.riderHeadYaw, -leanNorm * 0.52f, safeDt * 6.8f)
        // Weight transfers forward under braking (+1) and backward under acceleration/wheelie (-1)
        val targetForeAft = when {
            input.brake -> MathUtil.clamp(bike.brakeIntensity * 0.95f, 0f, 1f)
            input.throttle -> -(0.45f + bike.wheelieAmount * 0.55f)
            else -> 0f
        }
        bike.riderForeAft = MathUtil.lerp(bike.riderForeAft, targetForeAft, safeDt * 7.5f)
        // Full aero tuck at high speed on straights
        val targetTuck = if (input.throttle && abs(leanNorm) < 0.35f) {
            MathUtil.clamp((absSpeed - 18f) / 38f, 0.15f, 1.0f)
        } else if (input.brake) {
            0.0f // Sits slightly up under hard braking for aero drag!
        } else {
            0.25f
        }
        bike.riderTuck = MathUtil.lerp(bike.riderTuck, targetTuck, safeDt * 5.0f)

        // === Integrate World Position ===
        val fwdX = sin(bike.heading)
        val fwdZ = cos(bike.heading)
        val rightX = -fwdZ
        val rightZ = fwdX
        val nextX = bike.position.x + (fwdX * bike.speed - rightX * bike.lateralSlip) * safeDt
        val nextZ = bike.position.z + (fwdZ * bike.speed - rightZ * bike.lateralSlip) * safeDt

        // Project onto unbroken interconnected road network
        val proj = roadNetwork.projectPosition(nextX, nextZ, if (bike.onMainLoop) bike.trackIndex else -1)
        val maxLateral = proj.sample.width * 0.5f - 0.65f
        var finalX = nextX
        var finalZ = nextZ
        var finalLat = proj.lateralOffset

        // Soft sliding guardrail containment so bikes NEVER fall off the bridge or clip into tunnel walls!
        val guardrailBuffer = if (proj.sample.hasGuardrailLeft || proj.sample.hasGuardrailRight) maxLateral else maxLateral + 6.5f
        if (abs(proj.lateralOffset) > guardrailBuffer) {
            val clampedLat = MathUtil.clamp(proj.lateralOffset, -guardrailBuffer, guardrailBuffer)
            val pushBack = clampedLat - proj.lateralOffset
            finalX += proj.sample.right.x * pushBack
            finalZ += proj.sample.right.z * pushBack
            finalLat = clampedLat

            // Gently slide bike heading along road direction on wall brush & scrub a bit of speed
            val wallSpeedScale = if (abs(proj.lateralOffset) > maxLateral + 0.5f) 0.90f else 0.96f
            bike.speed *= wallSpeedScale
            val roadHeading = MathUtil.headingFromXZ(proj.sample.forward.x, proj.sample.forward.z)
            bike.heading = MathUtil.lerpAngle(bike.heading, roadHeading, safeDt * 5.0f)
        } else if (abs(proj.lateralOffset) > maxLateral && !proj.sample.hasGuardrailLeft) {
            // Slightly rougher shoulder feel off tarmac edge
            bike.speed *= (1f - safeDt * 0.45f)
        }

        bike.position = Vec3(finalX, proj.surfaceY, finalZ)
        bike.wheelAngle = (bike.wheelAngle + (bike.speed / WHEEL_RADIUS) * safeDt) % MathUtil.TWO_PI
        bike.onMainLoop = proj.onMainLoop
        bike.lateralOffset = finalLat
        bike.currentZone = proj.sample.zone

        // Wrong way detection (only meaningful on main loop in Race mode)
        val roadDir = proj.sample.forward
        val bikeDirX = sin(bike.heading)
        val bikeDirZ = cos(bike.heading)
        val alignDot = bikeDirX * roadDir.x + bikeDirZ * roadDir.z
        bike.wrongWay = mode == GameMode.RACE && proj.onMainLoop && bike.speed > 5f && alignDot < -0.35f

        // === Update Race Progress, Checkpoints & Laps ===
        if (proj.onMainLoop) {
            val prevIdx = bike.trackIndex
            val currIdx = proj.sampleIndex
            bike.trackIndex = currIdx
            val prevProgress = bike.trackProgress
            val currProgress = roadNetwork.getLoopProgress(currIdx)
            bike.trackProgress = currProgress

            if (mode == GameMode.RACE && !bike.finished) {
                val gate = roadNetwork.checkpoints[bike.nextCheckpoint]
                val distToGate = (bike.position - gate.position).lengthXZ()
                val crossedGate = distToGate < gate.width * 1.15f ||
                    didPassIndex(prevIdx, currIdx, gate.sampleIndex, roadNetwork.mainSamples.size)
                if (crossedGate) {
                    events.passedCheckpoint = true
                    if (gate.isFinish && prevProgress > roadNetwork.totalMainLength * 0.65f) {
                        if (bike.lap >= TOTAL_RACE_LAPS) {
                            bike.finished = true
                            bike.finishTimeSec = raceTimeSec
                            events.raceFinished = true
                        } else {
                            bike.lap += 1
                            bike.nextCheckpoint = 0
                            events.lapCompleted = true
                        }
                    } else if (!gate.isFinish) {
                        bike.nextCheckpoint = (bike.nextCheckpoint + 1) % roadNetwork.checkpoints.size
                    }
                }
            }
            // Accumulate progress continuously across the start/finish wrap.
            // Using lap*length+progress made a finisher jump back by almost a
            // whole lap (progress wraps to ~0), so the winner ranked last.
            if (!bike.raceDistanceInitialized) {
                bike.totalRaceDistance = if (currProgress > roadNetwork.totalMainLength * 0.5f) {
                    currProgress - roadNetwork.totalMainLength
                } else {
                    currProgress
                }
                bike.raceDistanceInitialized = true
            } else {
                var progressDelta = currProgress - prevProgress
                val halfLoop = roadNetwork.totalMainLength * 0.5f
                if (progressDelta < -halfLoop) progressDelta += roadNetwork.totalMainLength
                if (progressDelta > halfLoop) progressDelta -= roadNetwork.totalMainLength
                bike.totalRaceDistance += progressDelta
            }
        }

        return events
    }

    private fun didPassIndex(prev: Int, curr: Int, target: Int, n: Int): Boolean {
        if (prev == curr) return false
        val step = (curr - prev + n) % n
        if (step > n / 3) return false // Wrapped backward, ignore
        val toTarget = (target - prev + n) % n
        return toTarget in 1..step
    }

    /**
     * Gentle bike-to-bike soft collision separation so riders never overlap unrealistically.
     */
    fun resolveBikeSeparation(bikes: List<BikeState>) {
        val minDist = 1.65f
        for (i in bikes.indices) {
            for (j in i + 1 until bikes.size) {
                val a = bikes[i]
                val b = bikes[j]
                if (abs(a.position.y - b.position.y) > 2.5f) continue
                val dx = b.position.x - a.position.x
                val dz = b.position.z - a.position.z
                val dSq = dx * dx + dz * dz
                if (dSq in 0.001f..(minDist * minDist)) {
                    val d = kotlin.math.sqrt(dSq)
                    val nx = dx / d
                    val nz = dz / d
                    val push = (minDist - d) * 0.5f
                    a.position = Vec3(a.position.x - nx * push, a.position.y, a.position.z - nz * push)
                    b.position = Vec3(b.position.x + nx * push, b.position.y, b.position.z + nz * push)
                    // Minor speed scrub on shoulder rub
                    a.speed *= 0.992f
                    b.speed *= 0.992f
                }
            }
        }
    }
}
