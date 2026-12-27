package com.example.game.gl

import com.example.game.math.MathUtil
import com.example.game.math.Vec3
import com.example.game.model.RoadZone
import com.example.game.world.RoadNetwork
import com.example.game.world.RoadSample
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class WorldMeshes(
    val skyDome: GpuMesh,
    val road: GpuMesh,
    val terrain: GpuMesh,
    val ocean: GpuMesh,
    val staticWorld: GpuMesh,
    val checkpointArch: GpuMesh,
    val shadowQuad: GpuMesh,
    val fxQuad: GpuMesh,
) {
    fun release() {
        skyDome.release()
        road.release()
        terrain.release()
        ocean.release()
        staticWorld.release()
        checkpointArch.release()
        shadowQuad.release()
        fxQuad.release()
    }
}

/**
 * Generates the entire sunlit sunset coastal open world directly from RoadNetwork:
 * - Seamless continuous road ribbon (Main Grand Loop + City Connector Road + wide junction aprons)
 * - Terrain & dramatic coastal mountains wrapping the tunnel headland
 * - Animated ocean bay under the suspension bridge & stretching to the horizon
 * - Suspension bridge towers, cables, piers & guardrails
 * - Arched coastal mountain tunnel with warm glowing ceiling sodium lamps
 * - Sunset-lit city skyscrapers & glowing apartment windows
 * - Circuit grandstands, crowd figures, pit awnings & Start/Finish gantry arch
 * - Palm trees & cypress trees strictly clear of all roads
 * - Curved street lamps & corner chevron warning signs
 */
object WorldMeshFactory {

    fun build(roadNetwork: RoadNetwork): WorldMeshes = WorldMeshes(
        skyDome = buildSkyDome(),
        road = buildRoadMesh(roadNetwork),
        terrain = buildTerrainMesh(roadNetwork),
        ocean = buildOceanMesh(),
        staticWorld = buildStaticProps(roadNetwork),
        checkpointArch = buildCheckpointArch(),
        shadowQuad = buildShadowQuad(),
        fxQuad = buildFxQuad(),
    )

    private fun buildSkyDome(): GpuMesh {
        val m = MeshBuilder(600)
        // Inverted sphere radius 100 (rendered with depth mask false & pos.xyww!)
        m.addSphere(0f, 0f, 0f, 100f, 100f, 100f, 16, 24, 1f, 1f, 1f)
        return m.build()
    }

    private fun buildRoadMesh(net: RoadNetwork): GpuMesh {
        val m = MeshBuilder(2400)
        appendRoadRibbon(m, net.mainSamples, closed = true)
        for (conn in net.connectors) {
            appendRoadRibbon(m, conn.samples, closed = false, yBias = -0.02f)
        }
        return m.build()
    }

    private fun appendRoadRibbon(
        m: MeshBuilder,
        samples: List<RoadSample>,
        closed: Boolean,
        yBias: Float = 0f,
    ) {
        val n = samples.size
        val startVert = ArrayList<Int>(n)
        val endVert = ArrayList<Int>(n)

        for (i in 0 until n) {
            val s = samples[i]
            val hw = s.width * 0.5f
            val pL = s.position - s.right * hw + Vec3(0f, yBias, 0f)
            val pR = s.position + s.right * hw + Vec3(0f, yBias, 0f)

            val flag = when {
                s.isStartFinish -> 1.0f
                s.zone == RoadZone.TUNNEL -> 0.55f
                s.zone == RoadZone.CIRCUIT -> 0.30f
                else -> 0.0f
            }

            // Road deck top vertices
            val vL = m.vertex(pL.x, pL.y, pL.z, s.up.x, s.up.y, s.up.z, 1f, 1f, 1f, flag, 0f, s.arcLength)
            val vR = m.vertex(pR.x, pR.y, pR.z, s.up.x, s.up.y, s.up.z, 1f, 1f, 1f, flag, 1f, s.arcLength)
            startVert.add(vL)
            endVert.add(vR)
        }

        val segCount = if (closed) n else n - 1
        for (i in 0 until segCount) {
            val iNext = (i + 1) % n
            if (closed && i == n - 1) {
                // Seam wrap: duplicate final edge with total arcLength to avoid UV jump
                val s0 = samples[i]
                val s1 = samples[0]
                val len = (s1.position - s0.position).length()
                val arcEnd = s0.arcLength + len
                val hw = s1.width * 0.5f
                val pL = s1.position - s1.right * hw + Vec3(0f, yBias, 0f)
                val pR = s1.position + s1.right * hw + Vec3(0f, yBias, 0f)
                val wL = m.vertex(pL.x, pL.y, pL.z, s1.up.x, s1.up.y, s1.up.z, 1f, 1f, 1f, 0.3f, 0f, arcEnd)
                val wR = m.vertex(pR.x, pR.y, pR.z, s1.up.x, s1.up.y, s1.up.z, 1f, 1f, 1f, 0.3f, 1f, arcEnd)
                m.quad(startVert[i], endVert[i], wR, wL)
            } else {
                m.quad(startVert[i], endVert[i], endVert[iNext], startVert[iNext])
            }
        }
    }

    private fun buildTerrainMesh(net: RoadNetwork): GpuMesh {
        val m = MeshBuilder(4200)
        val grid = 64
        val minX = -680f
        val maxX = 780f
        val minZ = -700f
        val maxZ = 620f
        val dx = (maxX - minX) / grid
        val dz = (maxZ - minZ) / grid

        val heights = Array(grid + 1) { FloatArray(grid + 1) }
        for (iz in 0..grid) {
            val z = minZ + iz * dz
            for (ix in 0..grid) {
                val x = minX + ix * dx
                var h = net.getTerrainHeight(x, z)
                // Gently sink terrain slightly right underneath elevated roads & tunnel approaches so zero z-fighting!
                for (si in net.mainSamples.indices step 3) {
                    val s = net.mainSamples[si]
                    if (s.zone == RoadZone.TUNNEL) continue // Keep dramatic mountain above the tunnel!
                    val rx = x - s.position.x
                    val rz = z - s.position.z
                    val dSq = rx * rx + rz * rz
                    val clear = s.width * 0.85f + 16f
                    if (dSq < clear * clear) {
                        val target = s.position.y - 1.15f
                        if (h > target) h = target
                    }
                }
                heights[iz][ix] = h
            }
        }

        val vIdx = Array(grid + 1) { IntArray(grid + 1) }
        for (iz in 0..grid) {
            val z = minZ + iz * dz
            for (ix in 0..grid) {
                val x = minX + ix * dx
                val h = heights[iz][ix]
                val hL = heights[iz][(ix - 1).coerceAtLeast(0)]
                val hR = heights[iz][(ix + 1).coerceAtMost(grid)]
                val hD = heights[(iz - 1).coerceAtLeast(0)][ix]
                val hU = heights[(iz + 1).coerceAtMost(grid)][ix]
                val n = Vec3(hL - hR, 2f * dx, hD - hU).normalized()

                // Warm coastal palette: sandy beach near sea, Mediterranean olive-green slopes, dusty terracotta rock peaks
                val col = when {
                    h < 0.8f -> floatArrayOf(0.56f, 0.44f, 0.34f)
                    h < 3.5f -> floatArrayOf(0.44f, 0.38f, 0.28f)
                    h < 14f -> floatArrayOf(0.24f, 0.30f, 0.20f)
                    else -> floatArrayOf(0.38f, 0.27f, 0.24f)
                }
                vIdx[iz][ix] = m.vertex(x, h, z, n.x, n.y, n.z, col[0], col[1], col[2], 1f)
            }
        }
        for (iz in 0 until grid) {
            for (ix in 0 until grid) {
                m.quad(vIdx[iz][ix], vIdx[iz + 1][ix], vIdx[iz + 1][ix + 1], vIdx[iz][ix + 1])
            }
        }
        return m.build()
    }

    private fun buildOceanMesh(): GpuMesh {
        val m = MeshBuilder(1600)
        val grid = 36
        val minX = -1600f
        val maxX = 1200f
        val minZ = -1400f
        val maxZ = 1600f
        val dx = (maxX - minX) / grid
        val dz = (maxZ - minZ) / grid
        val vIdx = Array(grid + 1) { IntArray(grid + 1) }
        for (iz in 0..grid) {
            val z = minZ + iz * dz
            for (ix in 0..grid) {
                val x = minX + ix * dx
                vIdx[iz][ix] = m.vertex(x, 0f, z, 0f, 1f, 0f, 1f, 1f, 1f, 1f)
            }
        }
        for (iz in 0 until grid) {
            for (ix in 0 until grid) {
                m.quad(vIdx[iz][ix], vIdx[iz + 1][ix], vIdx[iz + 1][ix + 1], vIdx[iz][ix + 1])
            }
        }
        return m.build()
    }

    private fun buildStaticProps(net: RoadNetwork): GpuMesh {
        val m = MeshBuilder(12000)
        val rng = Random(2026)
        val samples = net.mainSamples

        // 1. Concrete road embankments & metallic guardrails along elevated / coastal / mountain roads
        val railCol = floatArrayOf(0.68f, 0.70f, 0.74f)
        val deckCol = floatArrayOf(0.32f, 0.30f, 0.34f)
        for (i in samples.indices step 2) {
            val s = samples[i]
            val sNext = samples[(i + 2) % samples.size]
            val hw = s.width * 0.5f + 0.35f
            val hwN = sNext.width * 0.5f + 0.35f

            if (s.zone == RoadZone.BRIDGE) {
                // Solid elevated bridge underside deck so road looks genuinely engineered!
                val mid = (s.position + sNext.position) * 0.5f
                val yaw = MathUtil.headingFromXZ(sNext.position.x - s.position.x, sNext.position.z - s.position.z)
                val segLen = (sNext.position - s.position).length() + 0.6f
                m.addBox(mid.x, mid.y - 0.85f, mid.z, s.width + 1.8f, 1.5f, segLen, deckCol[0], deckCol[1], deckCol[2], rotY = yaw)
            }
            if (s.hasGuardrailLeft && s.zone != RoadZone.TUNNEL) {
                m.addTubeBetween(
                    s.position - s.right * hw + Vec3(0f, 0.75f, 0f),
                    sNext.position - sNext.right * hwN + Vec3(0f, 0.75f, 0f),
                    0.16f, 0.16f, 4, railCol[0], railCol[1], railCol[2],
                )
            }
            if (s.hasGuardrailRight && s.zone != RoadZone.TUNNEL) {
                m.addTubeBetween(
                    s.position + s.right * hw + Vec3(0f, 0.75f, 0f),
                    sNext.position + sNext.right * hwN + Vec3(0f, 0.75f, 0f),
                    0.16f, 0.16f, 4, railCol[0], railCol[1], railCol[2],
                )
            }
        }

        // 2. Iconic Twin Suspension Bridge Towers, Piers & Sweeping Parabolic Cables!
        val bridgeSamples = samples.filter { it.zone == RoadZone.BRIDGE }
        if (bridgeSamples.size > 16) {
            val t1 = bridgeSamples[bridgeSamples.size / 4]
            val t2 = bridgeSamples[(bridgeSamples.size * 3) / 4]
            val towerColor = floatArrayOf(0.84f, 0.28f, 0.20f) // Golden-Gate sunset vermilion red!
            val cableColor = floatArrayOf(0.82f, 0.84f, 0.88f)
            val towerHeight = 42f

            for (ts in listOf(t1, t2)) {
                val hw = ts.width * 0.5f + 1.8f
                val yaw = MathUtil.headingFromXZ(ts.forward.x, ts.forward.z)
                // Twin tall steel pylon legs anchored into ocean!
                for (side in listOf(-1f, 1f)) {
                    val base = ts.position + ts.right * (side * hw)
                    m.addBox(base.x, (base.y + towerHeight - 8f) * 0.5f - 2f, base.z, 2.8f, towerHeight + base.y + 8f, 3.2f, towerColor[0], towerColor[1], towerColor[2], rotY = yaw)
                    // Aviation red glowing beacon atop pylon
                    m.addSphere(base.x, base.y + towerHeight + 1.0f, base.z, 0.9f, 0.9f, 0.9f, 5, 6, 1.0f, 0.20f, 0.10f, 2.0f)
                }
                // Horizontal cross-beams bracing the tower
                for (hOff in listOf(14f, 28f, 39f)) {
                    m.addBox(ts.position.x, ts.position.y + hOff, ts.position.z, hw * 2.15f, 2.4f, 2.6f, towerColor[0], towerColor[1], towerColor[2], rotY = yaw)
                }
            }

            // Sweeping main suspension cables & vertical suspenders
            val bridgeStart = bridgeSamples.first()
            val bridgeEnd = bridgeSamples.last()
            val spanPts = listOf(bridgeStart, t1, t2, bridgeEnd)
            for (side in listOf(-1f, 1f)) {
                for (seg in 0 until spanPts.lastIndex) {
                    val a = spanPts[seg]
                    val b = spanPts[seg + 1]
                    val aTop = a.position + a.right * (side * (a.width * 0.5f + 1.6f)) + Vec3(0f, if (seg == 0) 2.2f else towerHeight - 1f, 0f)
                    val bTop = b.position + b.right * (side * (b.width * 0.5f + 1.6f)) + Vec3(0f, if (seg == spanPts.lastIndex - 1) 2.2f else towerHeight - 1f, 0f)
                    val steps = 8
                    for (k in 0 until steps) {
                        val u0 = k.toFloat() / steps
                        val u1 = (k + 1).toFloat() / steps
                        val sag0 = -4f * u0 * (1f - u0) * if (seg == 1) 24f else 6f
                        val sag1 = -4f * u1 * (1f - u1) * if (seg == 1) 24f else 6f
                        val c0 = MathUtil.lerpVec(aTop, bTop, u0) + Vec3(0f, sag0, 0f)
                        val c1 = MathUtil.lerpVec(aTop, bTop, u1) + Vec3(0f, sag1, 0f)
                        m.addTubeBetween(c0, c1, 0.36f, 0.36f, 5, cableColor[0], cableColor[1], cableColor[2])
                        if (k % 2 == 0) {
                            val deckPt = Vec3(c0.x, MathUtil.lerp(a.position.y, b.position.y, u0) + 0.5f, c0.z)
                            m.addTubeBetween(deckPt, c0, 0.14f, 0.14f, 4, cableColor[0], cableColor[1], cableColor[2])
                        }
                    }
                }
            }
        }

        // 3. Lit Arched Coastal Mountain Tunnel with Overhead Sodium Lights!
        val tunnelSamples = samples.filter { it.zone == RoadZone.TUNNEL }
        val tunnelWall = floatArrayOf(0.24f, 0.25f, 0.29f)
        val tunnelRib = floatArrayOf(0.36f, 0.34f, 0.38f)
        for (i in tunnelSamples.indices) {
            val s = tunnelSamples[i]
            val hw = s.width * 0.5f + 0.9f
            val h = 7.4f
            val yaw = MathUtil.headingFromXZ(s.forward.x, s.forward.z)
            // Left & right concrete walls
            for (side in listOf(-1f, 1f)) {
                val wp = s.position + s.right * (side * (hw + 1.7f))
                m.addBox(wp.x, wp.y + h * 0.45f, wp.z, 1.8f, h, 9.0f, tunnelWall[0], tunnelWall[1], tunnelWall[2], rotY = yaw)
            }
            // Thick overhead arch roof slab
            val isPortal = i == 0 || i >= tunnelSamples.size - 1
            val roofCol = if (isPortal) tunnelRib else tunnelWall
            m.addBox(s.position.x, s.position.y + h + 0.8f, s.position.z, (hw + 1.7f) * 2.2f, if (isPortal) 3.0f else 1.8f, 9.0f, roofCol[0], roofCol[1], roofCol[2], rotY = yaw)
            // Warm glowing sodium light strip mounted on ceiling!
            m.addBox(s.position.x, s.position.y + h - 0.15f, s.position.z, 2.2f, 0.25f, 5.5f, 1.0f, 0.78f, 0.35f, 2.0f, rotY = yaw)
        }

        // 4. Start / Finish Gantry Arch + Circuit Grandstands with Spectators!
        val startS = net.getStartSample()
        val startYaw = MathUtil.headingFromXZ(startS.forward.x, startS.forward.z)
        val gantrySpan = startS.width * 0.5f + 2.8f
        val gantryH = 9.2f
        val gantryMetal = floatArrayOf(0.18f, 0.20f, 0.26f)
        for (side in listOf(-1f, 1f)) {
            val base = startS.position + startS.right * (side * gantrySpan)
            m.addBox(base.x, base.y + gantryH * 0.5f, base.z, 1.6f, gantryH, 2.4f, gantryMetal[0], gantryMetal[1], gantryMetal[2], rotY = startYaw)
        }
        // Overhead checkered & illuminated sunset banner truss
        m.addBox(startS.position.x, startS.position.y + gantryH, startS.position.z, gantrySpan * 2.1f, 2.4f, 2.8f, gantryMetal[0], gantryMetal[1], gantryMetal[2], rotY = startYaw)
        m.addBox(startS.position.x, startS.position.y + gantryH, startS.position.z, gantrySpan * 1.9f, 1.1f, 3.0f, 1.0f, 0.62f, 0.22f, 2.0f, rotY = startYaw)

        // Grandstands along both sides of Race Circuit straight with colorful spectator crowd!
        for (gOff in listOf(-32f, -6f, 20f)) {
            val gs = samples[(startS.index + gOff.toInt() + samples.size) % samples.size]
            val yaw = MathUtil.headingFromXZ(gs.forward.x, gs.forward.z)
            val distOut = gs.width * 0.5f + 11.5f
            val sidePos = gs.position + gs.right * distOut
            // Concrete stepped tiers
            for (tier in 0..3) {
                val tp = sidePos + gs.right * (tier * 2.6f)
                m.addBox(tp.x, tp.y + 1.0f + tier * 1.3f, tp.z, 3.2f, 1.6f, 21f, 0.34f, 0.35f, 0.40f, rotY = yaw)
                // Crowd spectator silhouettes filling each tier!
                for (c in -3..3) {
                    val cp = tp + gs.forward * (c * 2.6f + rng.nextFloat() * 0.6f)
                    val shirt = when (rng.nextInt(5)) {
                        0 -> floatArrayOf(0.72f, 0.36f, 0.24f)
                        1 -> floatArrayOf(0.30f, 0.44f, 0.62f)
                        2 -> floatArrayOf(0.80f, 0.78f, 0.72f)
                        3 -> floatArrayOf(0.66f, 0.26f, 0.28f)
                        else -> floatArrayOf(0.32f, 0.54f, 0.38f)
                    }
                    m.addBox(cp.x, cp.y + 2.4f + tier * 1.3f, cp.z, 0.65f, 1.0f, 0.55f, shirt[0], shirt[1], shirt[2], rotY = yaw)
                    m.addSphere(cp.x, cp.y + 3.15f + tier * 1.3f, cp.z, 0.24f, 0.26f, 0.24f, 4, 5, 0.88f, 0.72f, 0.58f)
                }
            }
            // Angled white cantilever grandstand canopy roof
            val roofP = sidePos + gs.right * 4.5f
            m.addBox(roofP.x, roofP.y + 9.2f, roofP.z, 11.5f, 0.6f, 22f, 0.92f, 0.90f, 0.86f, rotY = yaw)
        }

        // 5. Coastal Street Lamps along Circuit, Coast, Bridge & City!
        for (i in samples.indices step 9) {
            val s = samples[i]
            if (s.zone == RoadZone.TUNNEL) continue
            val yaw = MathUtil.headingFromXZ(s.forward.x, s.forward.z)
            val sides = if (s.zone == RoadZone.CITY || s.zone == RoadZone.BRIDGE) listOf(-1f, 1f) else listOf(1f)
            for (side in sides) {
                val base = s.position + s.right * (side * (s.width * 0.5f + 2.8f))
                m.addCylinderY(base.x, base.y + 4.4f, base.z, 0.16f, 0.11f, 8.8f, 5, 0.24f, 0.26f, 0.30f)
                val armEnd = base - s.right * (side * 1.9f) + Vec3(0f, 8.6f, 0f)
                m.addTubeBetween(base + Vec3(0f, 8.4f, 0f), armEnd, 0.10f, 0.08f, 4, 0.26f, 0.28f, 0.32f)
                // Warm amber glowing streetlight bulb
                m.addBox(armEnd.x, armEnd.y - 0.15f, armEnd.z, 0.75f, 0.22f, 0.42f, 1.0f, 0.76f, 0.38f, 2.0f, rotY = yaw)
            }
        }

        // 6. Directional Corner Chevron Signs so player ALWAYS sees upcoming main turn clearly!
        for (i in samples.indices step 5) {
            val s = samples[i]
            if (s.zone == RoadZone.TUNNEL || abs(s.curvature) < 0.0055f) continue
            // Sign sits on the OUTSIDE edge of the curve
            val outsideSide = if (s.curvature > 0f) -1f else 1f
            val base = s.position + s.right * (outsideSide * (s.width * 0.5f + 3.4f))
            val yaw = MathUtil.headingFromXZ(s.forward.x, s.forward.z)
            m.addCylinderY(base.x, base.y + 1.4f, base.z, 0.10f, 0.10f, 2.8f, 4, 0.50f, 0.52f, 0.56f)
            // High-visibility black & glowing amber chevron board
            m.addBox(base.x, base.y + 2.8f, base.z, 2.2f, 1.4f, 0.25f, 0.10f, 0.10f, 0.12f, rotY = yaw)
            m.addBox(base.x, base.y + 2.8f, base.z, 1.5f, 0.75f, 0.32f, 1.0f, 0.68f, 0.12f, 2.0f, rotY = yaw)
        }

        // 7. Illuminated Sunset City Towers & Coastal Apartments with Glowing Windows!
        val citySamples = samples.filter { it.zone == RoadZone.CITY }
        for (i in citySamples.indices step 4) {
            val s = citySamples[i]
            val yaw = MathUtil.headingFromXZ(s.forward.x, s.forward.z)
            for (side in listOf(-1f, 1f)) {
                val dist = s.width * 0.5f + 20f + rng.nextFloat() * 14f
                val bx = s.position.x + s.right.x * side * dist
                val bz = s.position.z + s.right.z * side * dist
                if (!net.isClearOfRoads(bx, bz, 14f)) continue
                val bw = 14f + rng.nextFloat() * 14f
                val bd = 14f + rng.nextFloat() * 16f
                val bh = 24f + rng.nextFloat() * 48f
                val groundY = net.getTerrainHeight(bx, bz).coerceAtLeast(1.8f)
                addCityBuilding(m, bx, groundY, bz, bw, bh, bd, yaw, rng)
            }
        }

        // Fill interior coastal plaza skyline clusters (strictly clear of connector & main loop!)
        for (k in 0 until 26) {
            val bx = MathUtil.lerp(-180f, 290f, rng.nextFloat())
            val bz = MathUtil.lerp(-220f, 240f, rng.nextFloat())
            if (!net.isClearOfRoads(bx, bz, 22f)) continue
            val groundY = net.getTerrainHeight(bx, bz).coerceAtLeast(1.8f)
            addCityBuilding(
                m, bx, groundY, bz,
                bw = 16f + rng.nextFloat() * 18f,
                bh = 16f + rng.nextFloat() * 42f,
                bd = 16f + rng.nextFloat() * 18f,
                yaw = rng.nextFloat() * 0.3f,
                rng = rng,
            )
        }

        // 8. Lush Sunset Palm Trees & Coastal Cypress Trees (strictly clear of all roads!)
        for (k in 0 until 150) {
            val tx = MathUtil.lerp(-440f, 520f, rng.nextFloat())
            val tz = MathUtil.lerp(-440f, 430f, rng.nextFloat())
            val ty = net.getTerrainHeight(tx, tz)
            if (ty < 1.2f || ty > 24f) continue
            if (!net.isClearOfRoads(tx, tz, 9.5f)) continue
            if (k % 3 == 0) {
                addCypressTree(m, tx, ty, tz, 7.5f + rng.nextFloat() * 5.0f)
            } else {
                addPalmTree(m, tx, ty, tz, 8.5f + rng.nextFloat() * 5.5f, rng)
            }
        }

        // Guaranteed palms lining the scenic Coastal Sunset Boulevard boardwalk!
        val coastSamples = samples.filter { it.zone == RoadZone.COAST }
        for (i in coastSamples.indices step 5) {
            val s = coastSamples[i]
            val p = s.position + s.right * (s.width * 0.5f + 5.8f)
            if (net.getTerrainHeight(p.x, p.z) > 0.5f && net.isClearOfRoads(p.x, p.z, 3.5f)) {
                addPalmTree(m, p.x, p.y - 0.3f, p.z, 9.5f + rng.nextFloat() * 3.5f, rng)
            }
        }

        return m.build()
    }

    private fun addCityBuilding(
        m: MeshBuilder,
        x: Float, groundY: Float, z: Float,
        bw: Float, bh: Float, bd: Float,
        yaw: Float,
        rng: Random,
    ) {
        val tone = rng.nextInt(4)
        val col = when (tone) {
            0 -> floatArrayOf(0.24f, 0.22f, 0.32f)
            1 -> floatArrayOf(0.32f, 0.26f, 0.34f)
            2 -> floatArrayOf(0.20f, 0.25f, 0.36f)
            else -> floatArrayOf(0.36f, 0.30f, 0.30f)
        }
        m.addBox(x, groundY + bh * 0.5f, z, bw, bh, bd, col[0], col[1], col[2], rotY = yaw)
        // Subtle glowing warm horizontal window bands across building stories!
        val winColor = if (rng.nextBoolean()) floatArrayOf(1.0f, 0.78f, 0.42f) else floatArrayOf(0.95f, 0.68f, 0.46f)
        // Individual lit windows in a grid (not glowing stripes around the tower)
        val floors = (bh / 4.2f).toInt().coerceIn(3, 12)
        val cols = (bw / 3.4f).toInt().coerceIn(3, 7)
        val cosY = cos(yaw); val sinY = sin(yaw)
        for (f in 1..floors) {
            val wy = groundY + f * (bh / (floors + 1))
            for (c in 0 until cols) {
                if (rng.nextFloat() < 0.45f) continue
                val lx = -bw * 0.5f + (c + 0.5f) * (bw / cols)
                for (face in listOf(-1f, 1f)) {
                    val lz = face * (bd * 0.5f + 0.06f)
                    val wx = x + lx * cosY + lz * sinY
                    val wz = z - lx * sinY + lz * cosY
                    m.addBox(wx, wy, wz, 1.5f, 2.0f, 0.12f, winColor[0], winColor[1], winColor[2], 2.0f, rotY = yaw)
                }
            }
        }
        // Sunset rooftop accent lip
        m.addBox(x, groundY + bh + 0.6f, z, bw * 0.88f, 1.2f, bd * 0.88f, 0.16f, 0.16f, 0.22f, rotY = yaw)
    }

    private fun addPalmTree(m: MeshBuilder, x: Float, y: Float, z: Float, height: Float, rng: Random) {
        val leanX = (rng.nextFloat() - 0.5f) * 2.2f
        val leanZ = (rng.nextFloat() - 0.5f) * 2.2f
        val top = Vec3(x + leanX, y + height, z + leanZ)
        val mid = Vec3(x + leanX * 0.35f, y + height * 0.52f, z + leanZ * 0.35f)
        m.addTubeBetween(Vec3(x, y, z), mid, 0.42f, 0.28f, 5, 0.34f, 0.24f, 0.16f)
        m.addTubeBetween(mid, top, 0.28f, 0.18f, 5, 0.38f, 0.27f, 0.18f)
        // Lush arched palm fronds radiating around crown!
        val fronds = 6
        for (f in 0 until fronds) {
            val ang = (f.toFloat() / fronds) * (2f * PI.toFloat()) + rng.nextFloat() * 0.25f
            val tip = top + Vec3(cos(ang) * 4.2f, -1.1f, sin(ang) * 4.2f)
            val frondMid = top + Vec3(cos(ang) * 2.2f, 0.85f, sin(ang) * 2.2f)
            m.addTubeBetween(top, frondMid, 0.14f, 0.42f, 3, 0.18f, 0.38f, 0.16f)
            m.addTubeBetween(frondMid, tip, 0.42f, 0.08f, 3, 0.24f, 0.44f, 0.16f)
        }
    }

    private fun addCypressTree(m: MeshBuilder, x: Float, y: Float, z: Float, height: Float) {
        m.addCylinderY(x, y + 1.4f, z, 0.32f, 0.22f, 2.8f, 5, 0.28f, 0.20f, 0.14f)
        m.addCylinderY(x, y + 2.2f + height * 0.45f, z, 1.8f, 0.18f, height * 0.9f, 6, 0.14f, 0.28f, 0.16f)
    }

    private fun buildCheckpointArch(): GpuMesh {
        val m = MeshBuilder(160)
        // Glowing light gate pillars + overhead beam rendered transparently at active checkpoint!
        m.addBox(-10.4f, 4.5f, 0f, 0.8f, 9.0f, 0.8f, 1f, 1f, 1f, 0.85f)
        m.addBox(10.4f, 4.5f, 0f, 0.8f, 9.0f, 0.8f, 1f, 1f, 1f, 0.85f)
        m.addBox(0f, 8.6f, 0f, 21.6f, 1.2f, 0.8f, 1f, 1f, 1f, 0.90f)
        // Subtle vertical light curtain
        val v0 = m.vertex(-10.0f, 0.2f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 0.26f, 0f, 0f)
        val v1 = m.vertex(10.0f, 0.2f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 0.26f, 1f, 0f)
        val v2 = m.vertex(10.0f, 8.2f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 0.08f, 1f, 1f)
        val v3 = m.vertex(-10.0f, 8.2f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 0.08f, 0f, 1f)
        m.quad(v0, v1, v2, v3)
        return m.build()
    }

    private fun buildShadowQuad(): GpuMesh {
        val m = MeshBuilder(16)
        val v0 = m.vertex(-0.95f, 0.03f, -1.55f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f)
        val v1 = m.vertex(0.95f, 0.03f, -1.55f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 1f, 0f)
        val v2 = m.vertex(0.95f, 0.03f, 1.55f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 1f, 1f)
        val v3 = m.vertex(-0.95f, 0.03f, 1.55f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 1f)
        m.quad(v0, v1, v2, v3)
        return m.build()
    }

    private fun buildFxQuad(): GpuMesh {
        val m = MeshBuilder(16)
        val v0 = m.vertex(-0.5f, -0.5f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 0f, 0f)
        val v1 = m.vertex(0.5f, -0.5f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f, 0f)
        val v2 = m.vertex(0.5f, 0.5f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f, 1f)
        val v3 = m.vertex(-0.5f, 0.5f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 0f, 1f)
        m.quad(v0, v1, v2, v3)
        return m.build()
    }
}
