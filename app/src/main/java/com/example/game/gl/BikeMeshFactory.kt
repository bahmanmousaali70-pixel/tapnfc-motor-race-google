package com.example.game.gl

import com.example.game.math.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class BikeMeshes(
    val chassis: GpuMesh,
    val brakeLight: GpuMesh,
    val headLight: GpuMesh,
    val frontFork: GpuMesh,
    val wheel: GpuMesh,
    val riderTorso: GpuMesh,
    val riderHead: GpuMesh,
    val riderArmLeft: GpuMesh,
    val riderArmRight: GpuMesh,
    val riderThighLeft: GpuMesh,
    val riderThighRight: GpuMesh,
    val riderShinLeft: GpuMesh,
    val riderShinRight: GpuMesh,
) {
    fun release() {
        chassis.release()
        brakeLight.release()
        headLight.release()
        frontFork.release()
        wheel.release()
        riderTorso.release()
        riderHead.release()
        riderArmLeft.release()
        riderArmRight.release()
        riderThighLeft.release()
        riderThighRight.release()
        riderShinLeft.release()
        riderShinRight.release()
    }
}

/**
 * Procedurally crafts a detailed, sleek modern liter-class sportbike (+Z forward, +Y up)
 * and an anatomically proportioned, articulated human racing rider.
 * Vertices marked with uTag = 1.0f receive the active livery color tint via uTint!
 */
object BikeMeshFactory {
    // Key physical anchor coordinates (meters, local to bike ground contact center)
    const val REAR_WHEEL_Z = -0.70f
    const val FRONT_WHEEL_Z = 0.72f
    const val WHEEL_Y = 0.31f
    const val STEER_PIVOT_Y = 0.86f
    const val STEER_PIVOT_Z = 0.44f

    fun build(): BikeMeshes = BikeMeshes(
        chassis = buildChassis(),
        brakeLight = buildBrakeLight(),
        headLight = buildHeadLight(),
        frontFork = buildFrontFork(),
        wheel = buildWheel(),
        riderTorso = buildRiderTorso(),
        riderHead = buildRiderHead(),
        riderArmLeft = buildRiderArm(side = -1f),
        riderArmRight = buildRiderArm(side = 1f),
        riderThighLeft = buildRiderThigh(side = -1f),
        riderThighRight = buildRiderThigh(side = 1f),
        riderShinLeft = buildRiderShin(side = -1f),
        riderShinRight = buildRiderShin(side = 1f),
    )

    private fun buildChassis(): GpuMesh {
        val m = MeshBuilder(1200)
        val darkMetal = floatArrayOf(0.14f, 0.15f, 0.18f)
        val carbon = floatArrayOf(0.09f, 0.10f, 0.12f)
        val alloy = floatArrayOf(0.62f, 0.64f, 0.68f)
        val titanium = floatArrayOf(0.56f, 0.52f, 0.48f)
        val glass = floatArrayOf(0.10f, 0.14f, 0.22f)
        val white = floatArrayOf(0.95f, 0.94f, 0.92f)
        val gold = floatArrayOf(0.88f, 0.66f, 0.20f)

        // Engine block & crankcase
        m.addBox(0f, 0.42f, 0.04f, 0.36f, 0.34f, 0.48f, darkMetal[0], darkMetal[1], darkMetal[2])
        // Aluminum twin-spar frame beams
        for (s in listOf(-1f, 1f)) {
            m.addTubeBetween(
                Vec3(s * 0.18f, 0.54f, -0.18f),
                Vec3(s * 0.15f, 0.78f, 0.38f),
                0.032f, 0.028f, 6, alloy[0], alloy[1], alloy[2],
            )
            // Sculpted aerodynamic side fairing (livery primary!)
            m.addBox(
                s * 0.22f, 0.58f, 0.16f,
                0.08f, 0.38f, 0.74f,
                1f, 1f, 1f, 1f, uTag = 1f,
                rotX = 0.14f, rotY = s * 0.08f,
            )
            // Racing side aero winglet
            m.addBox(
                s * 0.28f, 0.64f, 0.44f,
                0.10f, 0.025f, 0.18f,
                carbon[0], carbon[1], carbon[2],
                rotX = -0.22f, rotZ = s * 0.14f,
            )
            // White racing belly stripe
            m.addBox(
                s * 0.23f, 0.42f, 0.12f,
                0.06f, 0.10f, 0.58f,
                white[0], white[1], white[2],
                rotX = 0.06f,
            )
            // Lower belly pan
            m.addBox(
                s * 0.13f, 0.24f, 0.06f,
                0.14f, 0.09f, 0.64f,
                carbon[0], carbon[1], carbon[2],
            )
            // Swingarm beam connecting frame to rear wheel axle
            m.addTubeBetween(
                Vec3(s * 0.15f, 0.34f, -0.18f),
                Vec3(s * 0.14f, WHEEL_Y, REAR_WHEEL_Z),
                0.035f, 0.028f, 6, alloy[0], alloy[1], alloy[2],
            )
            // Rider footpegs
            m.addTubeBetween(
                Vec3(s * 0.15f, 0.35f, -0.26f),
                Vec3(s * 0.29f, 0.35f, -0.26f),
                0.014f, 0.012f, 5, alloy[0], alloy[1], alloy[2],
            )
            // Rear-view aero mirror stalks
            m.addTubeBetween(
                Vec3(s * 0.16f, 0.90f, 0.50f),
                Vec3(s * 0.34f, 0.98f, 0.52f),
                0.012f, 0.010f, 5, carbon[0], carbon[1], carbon[2],
            )
            m.addBox(s * 0.36f, 0.99f, 0.51f, 0.10f, 0.055f, 0.035f, carbon[0], carbon[1], carbon[2])
        }

        // Front nose cone cowl (livery tinted!)
        m.addBox(0f, 0.78f, 0.56f, 0.34f, 0.24f, 0.42f, 1f, 1f, 1f, 1f, uTag = 1f, rotX = 0.28f)
        // Ram-air intake recess
        m.addBox(0f, 0.72f, 0.74f, 0.13f, 0.08f, 0.08f, carbon[0], carbon[1], carbon[2], rotX = 0.1f)
        // Dark tinted curved bubble windscreen
        m.addBox(0f, 0.94f, 0.50f, 0.28f, 0.04f, 0.38f, glass[0], glass[1], glass[2], rotX = 0.62f)
        // Subtle instrument TFT dash behind windscreen
        m.addBox(0f, 0.88f, 0.44f, 0.18f, 0.09f, 0.03f, 0.10f, 0.78f, 0.96f, 1.8f, rotX = -0.35f)

        // Sculpted muscular fuel tank (livery tinted!)
        m.addSphere(0f, 0.81f, 0.10f, 0.20f, 0.16f, 0.32f, 16, 24, 1f, 1f, 1f, 1f, uTag = 1f)
        // Dark knee grip pads on fuel tank
        m.addBox(-0.18f, 0.77f, 0.00f, 0.035f, 0.12f, 0.24f, carbon[0], carbon[1], carbon[2])
        m.addBox(0.18f, 0.77f, 0.00f, 0.035f, 0.12f, 0.24f, carbon[0], carbon[1], carbon[2])
        // Center racing tank stripe
        m.addBox(0f, 0.96f, 0.12f, 0.08f, 0.03f, 0.42f, white[0], white[1], white[2])

        // Contoured black Alcantara rider seat
        m.addBox(0f, 0.72f, -0.25f, 0.24f, 0.06f, 0.38f, carbon[0], carbon[1], carbon[2], rotX = -0.05f)

        // Sharp upward-swept supersport tail cowl (livery tinted!)
        m.addBox(0f, 0.84f, -0.58f, 0.26f, 0.14f, 0.46f, 1f, 1f, 1f, 1f, uTag = 1f, rotX = -0.28f)
        m.addBox(0f, 0.90f, -0.78f, 0.16f, 0.08f, 0.20f, 1f, 1f, 1f, 1f, uTag = 1f, rotX = -0.32f)
        // Rear subframe struts
        m.addTubeBetween(Vec3(-0.11f, 0.62f, -0.18f), Vec3(-0.08f, 0.82f, -0.68f), 0.02f, 0.016f, 5, alloy[0], alloy[1], alloy[2])
        m.addTubeBetween(Vec3(0.11f, 0.62f, -0.18f), Vec3(0.08f, 0.82f, -0.68f), 0.02f, 0.016f, 5, alloy[0], alloy[1], alloy[2])

        // Rear gold monoshock spring
        m.addCylinderY(0f, 0.44f, -0.34f, 0.042f, 0.042f, 0.24f, 8, gold[0], gold[1], gold[2])

        // Iconic side-mounted titanium racing exhaust pipe + angled canister!
        m.addTubeBetween(
            Vec3(0.14f, 0.24f, 0.04f),
            Vec3(0.24f, 0.34f, -0.36f),
            0.032f, 0.036f, 8, alloy[0], alloy[1], alloy[2],
        )
        m.addTubeBetween(
            Vec3(0.24f, 0.34f, -0.36f),
            Vec3(0.26f, 0.54f, -0.82f),
            0.056f, 0.062f, 10, titanium[0], titanium[1], titanium[2],
        )
        // Heat-blued exhaust end cap
        m.addTubeBetween(
            Vec3(0.26f, 0.54f, -0.82f),
            Vec3(0.265f, 0.56f, -0.88f),
            0.058f, 0.044f, 10, 0.22f, 0.36f, 0.82f,
        )
        // Dark hollow exhaust outlet bore
        m.addTubeBetween(
            Vec3(0.265f, 0.56f, -0.87f),
            Vec3(0.267f, 0.565f, -0.895f),
            0.034f, 0.034f, 8, 0.03f, 0.03f, 0.04f,
        )

        // Rear short license plate bracket
        m.addBox(0f, 0.72f, -0.92f, 0.14f, 0.025f, 0.22f, carbon[0], carbon[1], carbon[2], rotX = 0.65f)

        // STEP 6 detail pass: layered sculpted fairing panels, radiator, chain drive,
        // rear sprocket, brake discs, engine covers and tail undertray.
        for (s in listOf(-1f, 1f)) {
            // Upper + lower fairing blades with a dark intake slit between them
            m.addBox(s * 0.235f, 0.68f, 0.30f, 0.055f, 0.20f, 0.52f, 1f, 1f, 1f, 1f, uTag = 1f, rotX = 0.30f, rotY = s * 0.10f)
            m.addBox(s * 0.245f, 0.52f, 0.02f, 0.05f, 0.16f, 0.46f, carbon[0], carbon[1], carbon[2], rotX = 0.08f)
            m.addBox(s * 0.25f, 0.60f, 0.18f, 0.03f, 0.045f, 0.34f, 0.05f, 0.05f, 0.07f, rotX = 0.18f)
            // Engine side cover + frame pivot plate
            m.addSphere(s * 0.19f, 0.40f, -0.02f, 0.045f, 0.13f, 0.16f, 10, 14, alloy[0], alloy[1], alloy[2])
            // Rear-set footpeg bracket
            m.addBox(s * 0.20f, 0.38f, -0.26f, 0.03f, 0.12f, 0.16f, darkMetal[0], darkMetal[1], darkMetal[2])
        }
        // Radiator core behind the front wheel
        m.addBox(0f, 0.52f, 0.42f, 0.30f, 0.34f, 0.05f, 0.16f, 0.17f, 0.20f, rotX = 0.18f)
        for (i in -2..2) {
            m.addBox(i * 0.055f, 0.52f, 0.45f, 0.018f, 0.32f, 0.02f, 0.30f, 0.31f, 0.35f, rotX = 0.18f)
        }
        // Chain run + rear sprocket (left side)
        m.addTubeBetween(Vec3(-0.13f, 0.38f, -0.10f), Vec3(-0.13f, WHEEL_Y + 0.09f, REAR_WHEEL_Z), 0.016f, 0.016f, 6, 0.20f, 0.20f, 0.22f)
        m.addTubeBetween(Vec3(-0.13f, 0.30f, -0.10f), Vec3(-0.13f, WHEEL_Y - 0.09f, REAR_WHEEL_Z), 0.016f, 0.016f, 6, 0.20f, 0.20f, 0.22f)
        m.addWheelTorusX(-0.13f, WHEEL_Y, REAR_WHEEL_Z, majorR = 0.095f, minorR = 0.018f, majorSegs = 24, minorSegs = 6, gold[0], gold[1], gold[2])
        // Tail undertray + hugger over rear tire
        m.addBox(0f, 0.74f, -0.62f, 0.20f, 0.04f, 0.44f, carbon[0], carbon[1], carbon[2], rotX = -0.30f)
        m.addBox(0f, 0.60f, -0.72f, 0.20f, 0.035f, 0.34f, carbon[0], carbon[1], carbon[2], rotX = 0.35f)
        // Fuel cap + tank pad
        m.addCylinderY(0f, 0.965f, 0.16f, 0.045f, 0.045f, 0.018f, 14, alloy[0], alloy[1], alloy[2])
        m.addBox(0f, 0.93f, -0.02f, 0.09f, 0.02f, 0.20f, carbon[0], carbon[1], carbon[2], rotX = -0.12f)

        return m.build()
    }

    private fun buildBrakeLight(): GpuMesh {
        val m = MeshBuilder(64)
        // Crisp modern split V-shaped LED taillight bar at tail edge
        m.addBox(0f, 0.89f, -0.87f, 0.19f, 0.042f, 0.05f, 1.0f, 0.08f, 0.06f, 1.0f, rotX = -0.25f)
        m.addBox(-0.09f, 0.87f, -0.83f, 0.035f, 0.06f, 0.09f, 1.0f, 0.08f, 0.06f, 1.0f)
        m.addBox(0.09f, 0.87f, -0.83f, 0.035f, 0.06f, 0.09f, 1.0f, 0.08f, 0.06f, 1.0f)
        return m.build()
    }

    private fun buildHeadLight(): GpuMesh {
        val m = MeshBuilder(64)
        // Twin sharp LED eyes on nose fairing
        m.addBox(-0.105f, 0.77f, 0.75f, 0.095f, 0.038f, 0.04f, 1.0f, 0.96f, 0.86f, 2.0f, rotY = -0.18f)
        m.addBox(0.105f, 0.77f, 0.75f, 0.095f, 0.038f, 0.04f, 1.0f, 0.96f, 0.86f, 2.0f, rotY = 0.18f)
        return m.build()
    }

    /** Steering assembly origin at (0, STEER_PIVOT_Y, STEER_PIVOT_Z) so handlebar & forks turn smoothly! */
    private fun buildFrontFork(): GpuMesh {
        val m = MeshBuilder(320)
        val gold = floatArrayOf(0.92f, 0.68f, 0.16f)
        val chrome = floatArrayOf(0.84f, 0.86f, 0.90f)
        val dark = floatArrayOf(0.12f, 0.13f, 0.16f)

        val wheelLocalY = WHEEL_Y - STEER_PIVOT_Y
        val wheelLocalZ = FRONT_WHEEL_Z - STEER_PIVOT_Z

        for (s in listOf(-1f, 1f)) {
            // Gold USD upper fork tube
            m.addTubeBetween(
                Vec3(s * 0.125f, 0.04f, 0f),
                Vec3(s * 0.125f, wheelLocalY * 0.62f, wheelLocalZ * 0.62f),
                0.028f, 0.026f, 8, gold[0], gold[1], gold[2],
            )
            // Chrome lower stanchion slider down to axle
            m.addTubeBetween(
                Vec3(s * 0.125f, wheelLocalY * 0.56f, wheelLocalZ * 0.56f),
                Vec3(s * 0.125f, wheelLocalY, wheelLocalZ),
                0.022f, 0.022f, 8, chrome[0], chrome[1], chrome[2],
            )
            // Radial Brembo-style brake caliper
            m.addBox(s * 0.115f, wheelLocalY + 0.03f, wheelLocalZ - 0.12f, 0.045f, 0.09f, 0.06f, gold[0], gold[1], gold[2])
            // Clip-on handlebar + rubber grip
            m.addTubeBetween(
                Vec3(s * 0.11f, 0.05f, -0.02f),
                Vec3(s * 0.34f, 0.01f, -0.10f),
                0.018f, 0.020f, 6, dark[0], dark[1], dark[2],
            )
            // Brake / clutch lever
            m.addTubeBetween(
                Vec3(s * 0.22f, 0.02f, -0.01f),
                Vec3(s * 0.33f, 0.00f, -0.02f),
                0.008f, 0.007f, 4, chrome[0], chrome[1], chrome[2],
            )
        }
        // Upper & lower triple clamps
        m.addBox(0f, 0.04f, 0.0f, 0.29f, 0.03f, 0.08f, dark[0], dark[1], dark[2])
        m.addBox(0f, -0.14f, 0.07f, 0.29f, 0.035f, 0.08f, dark[0], dark[1], dark[2])
        // Front aerodynamic fender hugging top of tire
        m.addBox(0f, wheelLocalY + 0.33f, wheelLocalZ + 0.02f, 0.18f, 0.04f, 0.42f, 1f, 1f, 1f, 1f, uTag = 1f, rotX = 0.18f)

        return m.build()
    }

    private fun buildWheel(): GpuMesh {
        val m = MeshBuilder(640)
        val rubber = floatArrayOf(0.08f, 0.08f, 0.10f)
        val rimDark = floatArrayOf(0.14f, 0.15f, 0.19f)
        val rotor = floatArrayOf(0.72f, 0.74f, 0.78f)

        // Chunky curved sportbike tire torus
        m.addWheelTorusX(0f, 0f, 0f, majorR = 0.235f, minorR = 0.078f, majorSegs = 40, minorSegs = 16, rubber[0], rubber[1], rubber[2])
        // Colored rim lip ring (livery tinted!)
        m.addWheelTorusX(0f, 0f, 0f, majorR = 0.175f, minorR = 0.015f, majorSegs = 36, minorSegs = 8, 1f, 1f, 1f, 1f, uTag = 1f)
        // Central hub
        m.addTubeBetween(Vec3(-0.085f, 0f, 0f), Vec3(0.085f, 0f, 0f), 0.055f, 0.055f, 10, rimDark[0], rimDark[1], rimDark[2])

        // 6 bold alloy spokes so wheel rotation is super legible!
        for (k in 0 until 6) {
            val th = (k.toFloat() / 6f) * (2f * PI.toFloat())
            val pOut = Vec3(0f, cos(th) * 0.18f, sin(th) * 0.18f)
            m.addTubeBetween(Vec3(0f, 0f, 0f), pOut, 0.018f, 0.013f, 5, rimDark[0], rimDark[1], rimDark[2])
        }
        // Twin steel brake rotors
        for (s in listOf(-1f, 1f)) {
            m.addWheelTorusX(s * 0.078f, 0f, 0f, majorR = 0.125f, minorR = 0.014f, majorSegs = 32, minorSegs = 6, rotor[0], rotor[1], rotor[2])
        }
        // STEP 6: tread sipes around the tire so rotation and rubber read as real
        for (k in 0 until 30) {
            val th = (k.toFloat() / 30f) * (2f * PI.toFloat())
            m.addBox(
                0f, cos(th) * 0.308f, sin(th) * 0.308f,
                0.13f, 0.018f, 0.045f,
                0.05f, 0.05f, 0.06f,
                rotX = -th,
            )
        }
        return m.build()
    }

    // =========================================================================
    // ARTICULATED HUMAN RACING RIDER
    // =========================================================================

    /** Rider torso origin sits at hip joint (pelvis) above seat */
    private fun buildRiderTorso(): GpuMesh {
        val m = MeshBuilder(420)
        val leather = floatArrayOf(0.14f, 0.15f, 0.20f)
        val white = floatArrayOf(0.95f, 0.94f, 0.92f)

        // Pelvis / hips seated in leather suit
        m.addSphere(0f, 0.02f, -0.02f, 0.16f, 0.11f, 0.14f, 12, 18, leather[0], leather[1], leather[2])
        // Broad athletic torso tilted forward in race posture (livery chest accent!)
        m.addSphere(0f, 0.27f, 0.05f, 0.165f, 0.23f, 0.125f, 16, 22, leather[0], leather[1], leather[2])
        // Livery chest/shoulder racing panels
        m.addBox(0f, 0.34f, 0.13f, 0.28f, 0.16f, 0.14f, 1f, 1f, 1f, 1f, uTag = 1f, rotX = 0.34f)
        // Iconic MotoGP aerodynamic speed hump along the back!
        m.addSphere(0f, 0.36f, -0.06f, 0.10f, 0.15f, 0.11f, 12, 16, 1f, 1f, 1f, 1f, uTag = 1f)
        // White collar/shoulder stripes
        for (s in listOf(-1f, 1f)) {
            m.addSphere(s * 0.19f, 0.42f, 0.12f, 0.085f, 0.078f, 0.085f, 10, 14, white[0], white[1], white[2])
        }
        // Neck brace / leather neck
        m.addCylinderY(0f, 0.49f, 0.17f, 0.065f, 0.058f, 0.09f, 8, leather[0], leather[1], leather[2])
        return m.build()
    }

    /** Full-face aerodynamic racing helmet origin at neck joint so it turns smoothly into turn exit! */
    private fun buildRiderHead(): GpuMesh {
        val m = MeshBuilder(280)
        // Livery helmet shell!
        m.addSphere(0f, 0.11f, 0.03f, 0.135f, 0.145f, 0.165f, 18, 26, 1f, 1f, 1f, 1f, uTag = 1f)
        // Aerodynamic rear helmet spoiler fin
        m.addBox(0f, 0.14f, -0.13f, 0.13f, 0.045f, 0.10f, 0.12f, 0.13f, 0.16f, rotX = 0.25f)
        // Dark reflective sunset visor across front face!
        m.addSphere(0f, 0.11f, 0.115f, 0.118f, 0.065f, 0.082f, 12, 20, 0.06f, 0.08f, 0.14f)
        // Crisp white racing chin stripe
        m.addBox(0f, 0.03f, 0.14f, 0.10f, 0.03f, 0.06f, 0.96f, 0.95f, 0.92f)
        return m.build()
    }

    /** Origin at shoulder; stretches down/forward to handlebar grip */
    private fun buildRiderArm(side: Float): GpuMesh {
        val m = MeshBuilder(140)
        val suit = floatArrayOf(0.14f, 0.15f, 0.20f)
        val glove = floatArrayOf(0.92f, 0.90f, 0.88f)
        val shoulder = Vec3(0f, 0f, 0f)
        val elbow = Vec3(side * 0.13f, -0.16f, 0.10f)
        val wrist = Vec3(side * 0.14f, -0.18f, 0.34f)
        m.addTubeBetween(shoulder, elbow, 0.062f, 0.052f, 12, suit[0], suit[1], suit[2])
        m.addSphere(elbow.x, elbow.y, elbow.z, 0.052f, 0.052f, 0.052f, 5, 7, 0.96f, 0.94f, 0.92f) // Elbow slider!
        m.addTubeBetween(elbow, wrist, 0.050f, 0.038f, 12, 1f, 1f, 1f, 1f, uTag = 1f)
        // Armored glove on grip
        m.addSphere(wrist.x, wrist.y, wrist.z + 0.03f, 0.042f, 0.035f, 0.052f, 5, 7, glove[0], glove[1], glove[2])
        return m.build()
    }

    /** Origin at hip joint; bends forward to knee slider (rotates out on inside turn!) */
    private fun buildRiderThigh(side: Float): GpuMesh {
        val m = MeshBuilder(120)
        val suit = floatArrayOf(0.14f, 0.15f, 0.20f)
        val hip = Vec3(0f, 0f, 0f)
        val knee = Vec3(side * 0.14f, -0.16f, 0.32f)
        m.addTubeBetween(hip, knee, 0.082f, 0.066f, 12, suit[0], suit[1], suit[2])
        // Knee puck / slider!
        m.addSphere(knee.x + side * 0.045f, knee.y, knee.z + 0.02f, 0.038f, 0.055f, 0.055f, 5, 7, 0.96f, 0.94f, 0.90f)
        return m.build()
    }

    /** Origin at knee joint; goes down/back to footpeg + racing boot */
    private fun buildRiderShin(side: Float): GpuMesh {
        val m = MeshBuilder(120)
        val boot = floatArrayOf(0.08f, 0.09f, 0.12f)
        val knee = Vec3(0f, 0f, 0f)
        val ankle = Vec3(side * 0.01f, -0.27f, -0.18f)
        m.addTubeBetween(knee, ankle, 0.060f, 0.044f, 12, 1f, 1f, 1f, 1f, uTag = 1f)
        // Racing boot planted on footpeg
        m.addBox(ankle.x, ankle.y - 0.02f, ankle.z + 0.05f, 0.085f, 0.065f, 0.22f, boot[0], boot[1], boot[2], rotX = 0.15f)
        return m.build()
    }
}
