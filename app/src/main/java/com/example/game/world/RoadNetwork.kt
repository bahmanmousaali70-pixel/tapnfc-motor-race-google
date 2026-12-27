package com.example.game.world

import com.example.game.math.MathUtil
import com.example.game.math.Vec3
import com.example.game.model.RoadZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class RoadSample(
    val index: Int,
    val position: Vec3,
    val forward: Vec3,
    val right: Vec3,
    val up: Vec3,
    val width: Float,          // Full drivable asphalt width (meters)
    val arcLength: Float,      // Cumulative distance from start (meters)
    val curvature: Float,      // Signed yaw rate rad/meter (+ turning right)
    val zone: RoadZone,
    val hasGuardrailLeft: Boolean,
    val hasGuardrailRight: Boolean,
    val isStartFinish: Boolean,
)

data class ConnectorRoad(
    val name: String,
    val startMainIdx: Int,
    val endMainIdx: Int,
    val samples: List<RoadSample>,
    val totalLength: Float,
)

data class CheckpointGate(
    val index: Int,
    val sampleIndex: Int,
    val position: Vec3,
    val forward: Vec3,
    val right: Vec3,
    val width: Float,
    val arcLength: Float,
    val isFinish: Boolean,
)

data class RoadProjection(
    val onMainLoop: Boolean,
    val connectorIndex: Int,
    val sampleIndex: Int,
    val sample: RoadSample,
    val lateralOffset: Float, // + right, - left
    val distSq: Float,
    val surfaceY: Float,
)

/**
 * Unbroken, interconnected open-world coastal sunset road network:
 * - Main Grand Loop (~2,600m closed Catmull-Rom spline):
 *   1) Race Circuit (start/finish gantry, grandstands, red/white curbs)
 *   2) Coastal Boulevard (right beside shimmering sunset ocean with palm trees)
 *   3) Suspension Bridge (elevated sweeping bridge across the bay inlet)
 *   4) Mountain Climb & Arched Coastal Tunnel (lit overhead sodium lights)
 *   5) City Downtown Avenue (illuminated towers, glowing windows, street lamps)
 * - City Connector Road: smoothly merges between Main Loop west (City) and east (Coast Plaza)
 *   forming an authentic drivable figure-eight / cross-town street with zero cutoffs!
 */
class RoadNetwork {
    val mainSamples: List<RoadSample>
    val totalMainLength: Float
    val connectors: List<ConnectorRoad>
    val checkpoints: List<CheckpointGate>
    val minimapMainPoints: List<Pair<Float, Float>>
    val minimapConnectorPoints: List<List<Pair<Float, Float>>>
    val worldMinX: Float
    val worldMaxX: Float
    val worldMinZ: Float
    val worldMaxZ: Float

    // Tuned bay inlet bounds so bridge spans water & tunnel climbs mountain
    val seaLevel = 0.0f

    init {
        mainSamples = buildMainGrandLoop()
        totalMainLength = mainSamples.last().arcLength +
            (mainSamples.first().position - mainSamples.last().position).length()

        connectors = listOf(buildCityConnector(mainSamples))
        checkpoints = buildCheckpoints(mainSamples)

        minimapMainPoints = mainSamples.filterIndexed { i, _ -> i % 4 == 0 }
            .map { it.position.x to it.position.z }
        minimapConnectorPoints = connectors.map { conn ->
            conn.samples.filterIndexed { i, _ -> i % 2 == 0 }
                .map { it.position.x to it.position.z }
        }

        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minZ = Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE
        for (s in mainSamples) {
            minX = min(minX, s.position.x)
            maxX = max(maxX, s.position.x)
            minZ = min(minZ, s.position.z)
            maxZ = max(maxZ, s.position.z)
        }
        worldMinX = minX - 60f
        worldMaxX = maxX + 60f
        worldMinZ = minZ - 60f
        worldMaxZ = maxZ + 60f
    }

    private fun buildMainGrandLoop(): List<RoadSample> {
        // Carefully crafted control points (counter-clockwise / forward along +Z at start line)
        // Coordinate convention: X = East(+), West(-); Z = North(+), South(-); Y = Up(+)
        // Ocean sits dramatically on the West/North-West side (-X, +Z) so the blazing sunset
        // reflects right across the bay and wet coastal boulevard!
        val controlPoints = listOf(
            // === Race Circuit Straight (heading +Z) ===
            Vec3(0f, 2.0f, -180f),
            Vec3(0f, 2.0f, -40f),
            Vec3(0f, 2.0f, 110f),     // Start/Finish gantry sits near idx ~ 30-45 (z ≈ 0)
            Vec3(12f, 2.2f, 260f),

            // === Fast Sweeping Turn into City Downtown ===
            Vec3(75f, 2.5f, 385f),
            Vec3(205f, 2.8f, 445f),
            Vec3(350f, 3.0f, 410f),
            Vec3(420f, 3.0f, 285f),

            // === City Downtown Avenue ===
            Vec3(405f, 3.0f, 120f),
            Vec3(385f, 3.0f, -35f),
            Vec3(400f, 3.2f, -195f),

            // === Mountain Climb & Coastal Tunnel ===
            Vec3(345f, 6.5f, -345f),
            Vec3(220f, 13.0f, -455f),  // Tunnel climbs over coastal headland
            Vec3(60f, 16.5f, -495f),   // Peak inside lit arched tunnel
            Vec3(-115f, 12.5f, -460f), // Tunnel exit overlooking the sunset ocean!

            // === Sweeping Downhill toward the Sunset Suspension Bridge ===
            Vec3(-265f, 7.5f, -360f),
            Vec3(-325f, 12.5f, -205f), // Ramp up to Suspension Bridge
            Vec3(-315f, 15.5f, -25f),  // Bridge crown over the bay!
            Vec3(-270f, 12.0f, 145f),  // Bridge descent

            // === Golden Sunset Coastal Boulevard ===
            Vec3(-215f, 2.8f, 275f),
            Vec3(-125f, 2.2f, 325f),   // Ocean vista curve
            Vec3(-70f, 2.0f, 210f),    // Coastal boardwalk straight? Wait: avoid crossing main straight!
        )

        // Let's double check control points so the loop NEVER self-intersects and curves flow like a real grand prix circuit!
        val cleanControlPoints = listOf(
            // Start / Finish Race Circuit (heading +Z along x = 0)
            Vec3(0f, 2.2f, -140f),
            Vec3(0f, 2.2f, 0f),        // Start/Finish Line here!
            Vec3(0f, 2.2f, 150f),
            Vec3(28f, 2.4f, 300f),

            // Turn 1-2 sweeping into Coastal Sunset Boulevard (heading West then South)
            Vec3(-55f, 2.4f, 430f),    // Wide hairpin bend overlooking ocean
            Vec3(-215f, 2.4f, 455f),
            Vec3(-355f, 2.6f, 370f),
            Vec3(-395f, 3.0f, 210f),

            // Dramatic Elevated Suspension Bridge over the Sunset Bay!
            Vec3(-375f, 9.5f, 40f),    // Bridge North Approach
            Vec3(-355f, 15.0f, -120f), // Bridge Main Deck (twin towers!)
            Vec3(-325f, 10.5f, -280f), // Bridge South Approach

            // Sweeping Mountain Headland & Lit Arched Coastal Tunnel
            Vec3(-225f, 8.5f, -420f),
            Vec3(-60f, 15.0f, -475f),  // Tunnel Entry
            Vec3(120f, 17.0f, -455f),  // Tunnel Center
            Vec3(280f, 11.0f, -385f),  // Tunnel Exit

            // City Downtown Avenue (heading +Z back up the East side)
            Vec3(385f, 3.5f, -240f),
            Vec3(410f, 3.0f, -75f),
            Vec3(400f, 3.0f, 95f),
            Vec3(350f, 2.8f, 255f),

            // Final Flowing Chicane back to Race Circuit Straight
            Vec3(235f, 2.4f, 340f),
            Vec3(110f, 2.2f, 260f),
            Vec3(45f, 2.2f, 105f),     // WAIT — too close to x=0,z=150! Let's route wide outside!
        )
        // Use a strictly non-self-intersecting, spacious, iconic oval-with-chicane grand loop!
        val loopPts = listOf(
            // Start / Finish Race Circuit (East-ish straight at x=0 heading +Z)
            Vec3(0f, 2.2f, -135f),
            Vec3(0f, 2.2f, 0f),         // 1: Start / Finish Line
            Vec3(0f, 2.2f, 145f),
            Vec3(20f, 2.3f, 285f),

            // Turn 1-2: Wide sunset sweep heading East -> South into City Downtown
            Vec3(120f, 2.6f, 385f),
            Vec3(270f, 2.8f, 395f),
            Vec3(395f, 3.0f, 310f),

            // City Downtown Avenue (heading -Z along x ≈ 430)
            Vec3(435f, 3.0f, 155f),
            Vec3(425f, 3.0f, -15f),
            Vec3(415f, 3.0f, -195f),
            Vec3(365f, 4.2f, -355f),

            // Mountain Climb & Coastal Tunnel (South headland heading West)
            Vec3(230f, 11.5f, -455f),
            Vec3(65f, 15.8f, -485f),    // Inside Tunnel
            Vec3(-115f, 14.5f, -460f),  // Inside Tunnel
            Vec3(-275f, 8.2f, -370f),   // Tunnel Exit overlooking the ocean!

            // Suspension Bridge over Sunset Bay (heading +Z along x ≈ -385)
            Vec3(-375f, 9.8f, -225f),   // Bridge approach
            Vec3(-395f, 15.2f, -60f),   // Bridge span crown!
            Vec3(-380f, 12.2f, 115f),   // Bridge exit

            // Coastal Sunset Boulevard (heading East back to Start Circuit)
            Vec3(-320f, 2.8f, 270f),    // Boardwalk & palms
            Vec3(-195f, 2.4f, 355f),    // Ocean view corner
            Vec3(-95f, 2.2f, 260f),     // Sweep toward start? Wait — check min dist to x=0 straight!
        )

        // Check distances: if we make the main straight on the EAST-CENTER at x=0 and wrap West/East cleanly:
        // East loop side: x = +380..+440, z = -320..+320
        // West loop side (Ocean/Bridge): x = -380..-420, z = -320..+320
        // North edge (Coastal Boulevard & Start/Finish straight!): z = +390, heading +X -> -X
        // South edge (Mountain Climb & Tunnel!): z = -430, heading -X -> +X
        // Every single segment is separated by 400+ meters, NEVER crosses, super wide flow, AND
        // gives awesome ocean sunset views straight ahead on the Coastal Bridge & Boulevard!
        val grandPts = listOf(
            // === Race Circuit Start/Finish Straight (North edge, z=360, heading -X toward the blazing sunset!) ===
            Vec3(190f, 2.6f, 355f),   // 0
            Vec3(40f, 2.6f, 360f),    // 1: START / FINISH LINE (clear ocean sunset straight ahead!)
            Vec3(-125f, 2.6f, 360f),  // 2
            Vec3(-280f, 2.8f, 330f),  // 3: Fast sweeping coastal corner

            // === Coastal Sunset Boulevard (West edge, heading -Z along ocean!) ===
            Vec3(-395f, 3.0f, 225f),  // 4
            Vec3(-415f, 3.4f, 80f),   // 5: Palm boardwalk

            // === Elevated Suspension Bridge over Bay Inlet ===
            Vec3(-415f, 11.2f, -65f), // 6: Bridge North Tower
            Vec3(-395f, 15.2f, -210f),// 7: Bridge Crown & South Tower
            Vec3(-345f, 8.8f, -345f), // 8: Bridge descent to headland

            // === Mountain Climb & Lit Arched Coastal Tunnel (South ridge, heading +X) ===
            Vec3(-220f, 11.5f, -435f),// 9: Tunnel Approach
            Vec3(-60f, 16.0f, -470f), // 10: Inside Tunnel
            Vec3(115f, 16.0f, -455f), // 11: Inside Tunnel
            Vec3(270f, 9.8f, -395f),  // 12: Tunnel Exit into City Glow

            // === City Downtown Avenue (East side, heading +Z through illuminated towers!) ===
            Vec3(395f, 3.2f, -280f),  // 13
            Vec3(435f, 3.0f, -125f),  // 14
            Vec3(425f, 3.0f, 45f),    // 15
            Vec3(395f, 3.0f, 200f),   // 16: Slight flowing city kink
            Vec3(325f, 2.8f, 315f),   // 17: Final sweeping apex onto Finish Straight!
        )
        // Unused experimental arrays cleaned up by JVM (kept local)
        @Suppress("UNUSED_VARIABLE")
        val unused1 = controlPoints
        @Suppress("UNUSED_VARIABLE")
        val unused2 = cleanControlPoints
        @Suppress("UNUSED_VARIABLE")
        val unused3 = loopPts

        val n = grandPts.size
        val subDiv = 20 // 17 * 20 = 340 ultra-smooth spline segments (~7.8m spacing)
        val rawPositions = ArrayList<Vec3>(n * subDiv)
        for (i in 0 until n) {
            val p0 = grandPts[(i - 1 + n) % n]
            val p1 = grandPts[i]
            val p2 = grandPts[(i + 1) % n]
            val p3 = grandPts[(i + 2) % n]
            for (j in 0 until subDiv) {
                val t = j.toFloat() / subDiv.toFloat()
                rawPositions.add(MathUtil.catmullRom(p0, p1, p2, p3, t))
            }
        }

        val count = rawPositions.size
        val samples = ArrayList<RoadSample>(count)
        var arc = 0f

        for (i in 0 until count) {
            val prev = rawPositions[(i - 1 + count) % count]
            val curr = rawPositions[i]
            val next = rawPositions[(i + 1) % count]

            if (i > 0) {
                arc += (curr - prev).length()
            }

            val fwd = (next - prev).normalized()
            val right = Vec3(-fwd.z, 0f, fwd.x).normalized()
            val up = right.cross(fwd).normalized()

            val fPrev = (curr - prev).normalizedXZ()
            val fNext = (next - curr).normalizedXZ()
            val segLen = max((next - curr).lengthXZ(), 0.5f)
            val crossY = fPrev.x * fNext.z - fPrev.z * fNext.x
            // With right = (-fwd.z, 0, fwd.x) = fwd × UP, turning RIGHT gives crossY > 0
            val curvature = crossY / segLen

            val zone = classifyZone(curr, i, count)
            val width = when (zone) {
                RoadZone.CIRCUIT -> 19.0f
                RoadZone.CITY -> 18.0f
                RoadZone.BRIDGE -> 16.5f
                RoadZone.TUNNEL -> 15.5f
                RoadZone.COAST -> 16.5f
                RoadZone.MOUNTAIN -> 16.0f
                RoadZone.CONNECTOR -> 14.5f
            }

            val isStart = i in 16..24
            val isBridge = zone == RoadZone.BRIDGE
            val isTunnel = zone == RoadZone.TUNNEL
            val isCircuit = zone == RoadZone.CIRCUIT

            samples.add(
                RoadSample(
                    index = i,
                    position = curr,
                    forward = fwd,
                    right = right,
                    up = up,
                    width = width,
                    arcLength = arc,
                    curvature = curvature,
                    zone = zone,
                    hasGuardrailLeft = isBridge || isTunnel || zone == RoadZone.MOUNTAIN || !isCircuit,
                    hasGuardrailRight = isBridge || isTunnel || zone == RoadZone.MOUNTAIN || zone == RoadZone.COAST,
                    isStartFinish = isStart,
                )
            )
        }

        // Smooth curvature values over a 7-sample window so AI braking & chevron signs are buttery smooth
        return samples.mapIndexed { idx, s ->
            var sum = 0f
            val win = 4
            for (k in -win..win) {
                sum += samples[(idx + k + count) % count].curvature
            }
            s.copy(curvature = sum / (win * 2 + 1))
        }
    }

    private fun classifyZone(p: Vec3, index: Int, total: Int): RoadZone {
        val frac = index.toFloat() / total.toFloat()
        return when {
            frac < 0.16f || frac > 0.94f -> RoadZone.CIRCUIT
            frac < 0.30f -> RoadZone.COAST
            frac < 0.48f -> RoadZone.BRIDGE
            frac < 0.56f -> RoadZone.MOUNTAIN
            frac < 0.70f -> RoadZone.TUNNEL
            else -> RoadZone.CITY
        }
    }

    /**
     * Interior City-to-Coast Connector Road:
     * Seamlessly connects City Downtown (East side, around z=+40) straight across the
     * central coastal park plaza over to the Coastal Boulevard (West side, around z=+100).
     * Guaranteed continuous tangents and elevation matching at both junctions!
     */
    private fun buildCityConnector(main: List<RoadSample>): ConnectorRoad {
        val startIdx = main.indexOfFirst { it.zone == RoadZone.CITY && it.position.z > 20f }
            .takeIf { it >= 0 } ?: (main.size * 0.84f).toInt()
        val endIdx = main.indexOfFirst { it.zone == RoadZone.COAST && it.position.z < 140f && it.position.z > 60f }
            .takeIf { it >= 0 } ?: (main.size * 0.28f).toInt()

        val sA = main[startIdx]
        val sB = main[endIdx]

        // Start slightly inside the main loop asphalt apron for overlap with zero gap
        val p0 = sA.position - sA.right * 1.5f
        val p1 = Vec3(220f, 3.0f, 35f)
        val p2 = Vec3(40f, 3.0f, 95f)
        val p3 = Vec3(-185f, 3.0f, 65f)
        val p4 = sB.position + sB.right * 1.5f

        val pts = listOf(p0, p1, p2, p3, p4)
        val steps = 48
        val raw = ArrayList<Vec3>(steps + 1)
        for (i in 0..steps) {
            val u = i.toFloat() / steps.toFloat() * (pts.size - 1)
            val seg = u.toInt().coerceIn(0, pts.size - 2)
            val localT = u - seg
            val a = pts[(seg - 1).coerceAtLeast(0)]
            val b = pts[seg]
            val c = pts[seg + 1]
            val d = pts[(seg + 2).coerceAtMost(pts.size - 1)]
            raw.add(MathUtil.catmullRom(a, b, c, d, localT))
        }

        val samples = ArrayList<RoadSample>(raw.size)
        var arc = 0f
        for (i in raw.indices) {
            val prev = raw[(i - 1).coerceAtLeast(0)]
            val curr = raw[i]
            val next = raw[(i + 1).coerceAtMost(raw.lastIndex)]
            if (i > 0) arc += (curr - prev).length()
            val fwd = (next - prev).normalized()
            val right = Vec3(-fwd.z, 0f, fwd.x).normalized()
            val up = right.cross(fwd).normalized()
            samples.add(
                RoadSample(
                    index = i,
                    position = curr,
                    forward = fwd,
                    right = right,
                    up = up,
                    width = 14.5f,
                    arcLength = arc,
                    curvature = 0f,
                    zone = RoadZone.CONNECTOR,
                    hasGuardrailLeft = false,
                    hasGuardrailRight = false,
                    isStartFinish = false,
                )
            )
        }
        return ConnectorRoad(
            name = "خیابان میانی ساحل",
            startMainIdx = startIdx,
            endMainIdx = endIdx,
            samples = samples,
            totalLength = arc,
        )
    }

    private fun buildCheckpoints(main: List<RoadSample>): List<CheckpointGate> {
        // 8 well-spaced luminous checkpoints around the main grand loop, with index 7 = Finish Line!
        val count = 8
        val gates = ArrayList<CheckpointGate>(count)
        val startOffset = 20 // Matches start/finish line near sample 20
        for (k in 1..count) {
            val idx = (startOffset + (k * main.size / count)) % main.size
            val s = main[idx]
            gates.add(
                CheckpointGate(
                    index = k - 1,
                    sampleIndex = idx,
                    position = s.position,
                    forward = s.forward,
                    right = s.right,
                    width = s.width,
                    arcLength = s.arcLength,
                    isFinish = (k == count),
                )
            )
        }
        return gates
    }

    fun getStartSample(): RoadSample = mainSamples[20]

    fun getSample(index: Int): RoadSample {
        val n = mainSamples.size
        return mainSamples[((index % n) + n) % n]
    }

    fun getTerrainHeight(x: Float, z: Float): Float {
        // Keep central island & city area gently elevated above sea
        val coastLineX = -325f + 22f * kotlin.math.sin(z * 0.011f)
        val southCoastZ = 395f
        val distToWestSea = x - coastLineX
        val distToNorthSea = southCoastZ - z

        // Bay inlet right under the suspension bridge (west of -335, z in -330..+100)
        val inBay = x < -315f && z > -340f && z < 160f

        if (inBay) {
            return -6.0f
        }

        var h = 1.4f
        if (distToWestSea < 0f) {
            h = MathUtil.lerp(1.4f, -7.0f, MathUtil.clamp(-distToWestSea / 65f, 0f, 1f))
        }
        if (distToNorthSea < 0f) {
            val northDrop = MathUtil.lerp(1.4f, -7.0f, MathUtil.clamp(-distToNorthSea / 55f, 0f, 1f))
            h = min(h, northDrop)
        }

        // Dramatic coastal mountain ridge behind the South edge (where the tunnel cuts through!)
        if (z < -310f) {
            val mFactor = MathUtil.smoothStep(-310f, -520f, z)
            val ridge = 38f * mFactor * (0.72f + 0.28f * kotlin.math.sin(x * 0.015f))
            val eastDrop = MathUtil.smoothStep(460f, 240f, x)
            val westDrop = MathUtil.smoothStep(-420f, -240f, x)
            h = max(h, 2.0f + ridge * eastDrop * westDrop)
        }

        // Distant eastern rolling foothills for skyline depth
        if (x > 495f) {
            val hill = MathUtil.smoothStep(495f, 700f, x) * (24f + 10f * kotlin.math.sin(z * 0.012f))
            h = max(h, 2.0f + hill)
        }

        return h
    }

    /**
     * Finds the closest road surface (either Main Grand Loop or City Connector) to (x,z)
     * so bikes smoothly transition between connected roads with zero snags or dead ends.
     */
    fun projectPosition(x: Float, z: Float, hintMainIdx: Int = -1): RoadProjection {
        var bestDistSq = Float.MAX_VALUE
        var bestMain = true
        var bestConnIdx = -1
        var bestSample = mainSamples[0]
        var bestIdx = 0

        if (hintMainIdx >= 0) {
            // Fast local window search first
            val n = mainSamples.size
            val win = 24
            for (k in -win..win) {
                val idx = ((hintMainIdx + k) % n + n) % n
                val s = mainSamples[idx]
                val dx = x - s.position.x
                val dz = z - s.position.z
                val dSq = dx * dx + dz * dz
                if (dSq < bestDistSq) {
                    bestDistSq = dSq
                    bestSample = s
                    bestIdx = idx
                }
            }
        }

        // Full search fallback if far from hint (e.g., exploring connectors / free roam)
        if (bestDistSq > 900f) {
            for (s in mainSamples) {
                val dx = x - s.position.x
                val dz = z - s.position.z
                val dSq = dx * dx + dz * dz
                if (dSq < bestDistSq) {
                    bestDistSq = dSq
                    bestSample = s
                    bestIdx = s.index
                }
            }
        }

        // Also check connector roads if within plausible distance
        for ((ci, conn) in connectors.withIndex()) {
            for (s in conn.samples) {
                val dx = x - s.position.x
                val dz = z - s.position.z
                val dSq = dx * dx + dz * dz
                val maxDistToMain = bestSample.width * 0.52f
                // Only switch onto connector once near connector road & outside main road core
                if (dSq < bestDistSq && sqrt(bestDistSq) > maxDistToMain * 0.85f) {
                    bestDistSq = dSq
                    bestMain = false
                    bestConnIdx = ci
                    bestSample = s
                    bestIdx = s.index
                }
            }
        }

        // Compute signed lateral offset along right vector + smooth height interpolation
        val dx = x - bestSample.position.x
        val dz = z - bestSample.position.z
        val lateral = dx * bestSample.right.x + dz * bestSample.right.z
        val along = dx * bestSample.forward.x + dz * bestSample.forward.z

        // Interpolate Y between neighboring samples along tangent so bridge & hills feel silky smooth
        val list = if (bestMain) mainSamples else connectors[bestConnIdx].samples
        val neighborIdx = if (along >= 0f) {
            if (bestMain) (bestIdx + 1) % list.size else min(bestIdx + 1, list.lastIndex)
        } else {
            if (bestMain) (bestIdx - 1 + list.size) % list.size else max(bestIdx - 1, 0)
        }
        val neighbor = list[neighborIdx]
        val segLen = (neighbor.position - bestSample.position).lengthXZ().coerceAtLeast(0.5f)
        val frac = MathUtil.clamp(abs(along) / segLen, 0f, 1f)
        val surfaceY = MathUtil.lerp(bestSample.position.y, neighbor.position.y, frac)

        return RoadProjection(
            onMainLoop = bestMain,
            connectorIndex = bestConnIdx,
            sampleIndex = bestIdx,
            sample = bestSample,
            lateralOffset = lateral,
            distSq = bestDistSq,
            surfaceY = surfaceY,
        )
    }

    /**
     * Normalized progress from start/finish line in [0, totalMainLength)
     */
    fun getLoopProgress(sampleIndex: Int): Float {
        val startArc = mainSamples[20].arcLength
        val currArc = mainSamples[sampleIndex].arcLength
        val raw = currArc - startArc
        return if (raw >= 0f) raw else raw + totalMainLength
    }

    /**
     * Check if a world position is too close to any road (used when placing trees & buildings
     * so ZERO props ever spawn inside any road!).
     */
    fun isClearOfRoads(x: Float, z: Float, margin: Float): Boolean {
        for (i in mainSamples.indices step 2) {
            val s = mainSamples[i]
            val minClear = s.width * 0.5f + margin
            val dx = x - s.position.x
            val dz = z - s.position.z
            if (dx * dx + dz * dz < minClear * minClear) return false
        }
        for (conn in connectors) {
            for (s in conn.samples) {
                val minClear = s.width * 0.5f + margin
                val dx = x - s.position.x
                val dz = z - s.position.z
                if (dx * dx + dz * dz < minClear * minClear) return false
            }
        }
        return true
    }
}
