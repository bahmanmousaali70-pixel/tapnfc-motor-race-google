package com.example

import com.example.game.engine.AiRacerController
import com.example.game.engine.BikePhysics
import com.example.game.math.MathUtil
import com.example.game.model.BikeLiveries
import com.example.game.model.BikeState
import com.example.game.model.ControlInput
import com.example.game.model.GameMode
import com.example.game.model.RaceRanking
import com.example.game.model.RoadZone
import com.example.game.world.RoadNetwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SunsetMotoUnitTest {

    @Test
    fun roadNetwork_isContinuousAndContainsAllCoastalZones() {
        val net = RoadNetwork()
        assertTrue("Main loop must have dense samples", net.mainSamples.size >= 300)
        assertTrue("Total loop length should be substantial", net.totalMainLength > 2000f)

        // Verify zero sudden breaks/jumps between consecutive road samples (including loop closure!)
        val n = net.mainSamples.size
        for (i in 0 until n) {
            val a = net.mainSamples[i]
            val b = net.mainSamples[(i + 1) % n]
            val step = (b.position - a.position).length()
            assertTrue("No broken road jump at index $i (step=$step)", step < 22f)
            assertFalse("No NaN coordinate", a.position.x.isNaN() || a.position.y.isNaN() || a.position.z.isNaN())
            assertTrue("Road width valid", a.width in 12f..24f)
        }

        val zones = net.mainSamples.map { it.zone }.toSet()
        assertTrue(zones.contains(RoadZone.CIRCUIT))
        assertTrue(zones.contains(RoadZone.COAST))
        assertTrue(zones.contains(RoadZone.BRIDGE))
        assertTrue(zones.contains(RoadZone.MOUNTAIN))
        assertTrue(zones.contains(RoadZone.TUNNEL))
        assertTrue(zones.contains(RoadZone.CITY))

        assertTrue("Connected interior road must exist", net.connectors.isNotEmpty())
        assertEquals("Should have 8 race checkpoints", 8, net.checkpoints.size)
        assertTrue("Last checkpoint must be finish line", net.checkpoints.last().isFinish)
    }

    @Test
    fun bikePhysics_acceleratesShiftsGearsAndWheelies() {
        val net = RoadNetwork()
        val physics = BikePhysics(net)
        val start = net.getStartSample()
        val bike = BikeState(
            id = 0,
            isPlayer = true,
            livery = BikeLiveries.PLAYER,
            position = start.position,
            heading = MathUtil.headingFromXZ(start.forward.x, start.forward.z),
            trackIndex = start.index,
        )

        var sawShift = false
        var sawWheelie = false
        repeat(210) {
            val ev = physics.stepBike(bike, ControlInput(throttle = true), 1f / 60f, GameMode.RACE, 1f)
            if (ev.upshift) sawShift = true
            if (bike.wheelieAmount > 0.25f) sawWheelie = true
        }
        assertTrue("Bike should hit high speed quickly (was ${bike.speed})", bike.speed > 45f)
        assertTrue("Bike should upshift gears automatically (gear=${bike.gear})", sawShift && bike.gear >= 3)
        assertTrue("Bike should pull a controllable wheelie under full throttle", sawWheelie)
        assertTrue("Rider weight shifts backward during acceleration", bike.riderForeAft < -0.2f)
    }

    @Test
    fun bikePhysics_brakingTransfersWeightForwardAndCornerLeansRiderProperly() {
        val net = RoadNetwork()
        val physics = BikePhysics(net)
        val start = net.getStartSample()
        val bike = BikeState(
            id = 0,
            isPlayer = true,
            livery = BikeLiveries.PLAYER,
            position = start.position,
            heading = MathUtil.headingFromXZ(start.forward.x, start.forward.z),
            speed = 40f,
            gear = 3,
            trackIndex = start.index,
        )

        // Corner RIGHT -> bike leans +, rider shifts +, inside knee +, head turns - (right!)
        repeat(45) {
            physics.stepBike(bike, ControlInput(right = true, throttle = true), 1f / 60f, GameMode.FREE_ROAM, 0f)
        }
        assertTrue("Right turn should lean positive", bike.leanAngle > 0.35f)
        assertTrue("Right turn should extend inside knee", bike.riderKneeOut > 0.2f)
        assertTrue("Right turn should rotate head toward right exit", bike.riderHeadYaw < -0.15f)

        // Hard Braking -> slows down strongly & shifts rider weight forward & nose dives!
        val beforeBrake = bike.speed
        repeat(35) {
            physics.stepBike(bike, ControlInput(brake = true, right = true), 1f / 60f, GameMode.FREE_ROAM, 0f)
        }
        assertTrue("Strong braking should significantly reduce speed", bike.speed < beforeBrake - 10f)
        assertTrue("Braking should illuminate LED tail light", bike.brakeIntensity > 0.7f)
        assertTrue("Braking should pitch rider weight forward", bike.riderForeAft > 0.3f)
        assertTrue("Hard braking in turn should trigger controlled drift", bike.driftIntensity > 0.1f)
    }

    @Test
    fun raceRanking_fastestFinisherIsFirstAndUnfinishedFollowByDistance() {
        fun racer(id: Int, player: Boolean, finished: Boolean, finish: Float, distance: Float) = BikeState(
            id = id,
            isPlayer = player,
            livery = if (player) BikeLiveries.PLAYER else BikeLiveries.RIVALS[id - 1],
            finished = finished,
            finishTimeSec = finish,
            totalRaceDistance = distance,
        )
        val player = racer(0, true, true, 102.9f, 4200f)
        val slowerFinisher = racer(1, false, true, 104.5f, 4200f)
        val nearUnfinished = racer(2, false, false, 0f, 4100f)
        val farUnfinished = racer(3, false, false, 0f, 3900f)
        val ranked = RaceRanking.classify(listOf(farUnfinished, nearUnfinished, slowerFinisher, player))
        assertEquals(listOf(0, 1, 2, 3), ranked.map { it.id })
    }

    @Test
    fun aiController_staysStableAroundTrack() {
        val net = RoadNetwork()
        val physics = BikePhysics(net)
        val start = net.getStartSample()
        val player = BikeState(
            id = 0, isPlayer = true, livery = BikeLiveries.PLAYER,
            position = start.position, heading = MathUtil.headingFromXZ(start.forward.x, start.forward.z),
            trackIndex = start.index,
        )
        val rival = BikeState(
            id = 1, isPlayer = false, livery = BikeLiveries.RIVALS[0],
            position = start.position + start.right * 2f,
            heading = MathUtil.headingFromXZ(start.forward.x, start.forward.z),
            trackIndex = start.index,
        )
        val ai = AiRacerController(net, rivalBasePace = 0.9f, preferredLaneOffset = 1.5f)
        val all = listOf(player, rival)

        repeat(600) {
            val input = ai.computeInput(rival, player, all, GameMode.RACE, 1f / 60f)
            physics.stepBike(rival, input, 1f / 60f, GameMode.RACE, it / 60f)
            assertFalse("AI position must remain valid", rival.position.x.isNaN() || rival.position.z.isNaN())
            assertTrue("AI must remain inside track bounds", abs(rival.lateralOffset) < 15f)
        }
        assertTrue("AI should advance meaningfully along the loop", rival.trackProgress > 150f)
    }
}
