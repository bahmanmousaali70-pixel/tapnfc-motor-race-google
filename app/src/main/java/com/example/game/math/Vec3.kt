package com.example.game.math

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    operator fun div(s: Float) = Vec3(x / s, y / s, z / s)
    operator fun unaryMinus() = Vec3(-x, -y, -z)

    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x,
    )

    fun lengthSq(): Float = x * x + y * y + z * z
    fun length(): Float = sqrt(lengthSq())
    fun lengthXZ(): Float = sqrt(x * x + z * z)

    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Vec3(0f, 0f, 1f)
    }

    fun normalizedXZ(): Vec3 {
        val len = lengthXZ()
        return if (len > 1e-6f) Vec3(x / len, 0f, z / len) else Vec3(0f, 0f, 1f)
    }

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
        val UP = Vec3(0f, 1f, 0f)
    }
}

object MathUtil {
    const val PI_F = PI.toFloat()
    const val TWO_PI = (PI * 2.0).toFloat()
    const val DEG_TO_RAD = (PI / 180.0).toFloat()
    const val RAD_TO_DEG = (180.0 / PI).toFloat()

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun lerpVec(a: Vec3, b: Vec3, t: Float): Vec3 = Vec3(
        lerp(a.x, b.x, t),
        lerp(a.y, b.y, t),
        lerp(a.z, b.z, t),
    )

    fun clamp(v: Float, min: Float, max: Float): Float =
        when {
            v < min -> min
            v > max -> max
            else -> v
        }

    fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = clamp((x - edge0) / (edge1 - edge0).coerceAtLeast(1e-5f), 0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun wrapAngle(rad: Float): Float {
        var a = rad
        while (a > PI_F) a -= TWO_PI
        while (a < -PI_F) a += TWO_PI
        return a
    }

    fun lerpAngle(a: Float, b: Float, t: Float): Float = a + wrapAngle(b - a) * t

    fun approach(current: Float, target: Float, maxDelta: Float): Float {
        val diff = target - current
        return if (abs(diff) <= maxDelta) target else current + if (diff > 0f) maxDelta else -maxDelta
    }

    fun headingFromXZ(dx: Float, dz: Float): Float = atan2(dx, dz)

    fun catmullRom(p0: Vec3, p1: Vec3, p2: Vec3, p3: Vec3, t: Float): Vec3 {
        val t2 = t * t
        val t3 = t2 * t
        val x = 0.5f * ((2f * p1.x) +
            (-p0.x + p2.x) * t +
            (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t2 +
            (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t3)
        val y = 0.5f * ((2f * p1.y) +
            (-p0.y + p2.y) * t +
            (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 +
            (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3)
        val z = 0.5f * ((2f * p1.z) +
            (-p0.z + p2.z) * t +
            (2f * p0.z - 5f * p1.z + 4f * p2.z - p3.z) * t2 +
            (-p0.z + 3f * p1.z - 3f * p2.z + p3.z) * t3)
        return Vec3(x, y, z)
    }

    fun angleBetweenXZ(a: Vec3, b: Vec3): Float {
        val dot = clamp(a.normalizedXZ().dot(b.normalizedXZ()), -1f, 1f)
        return acos(dot)
    }

    fun sinCos(rad: Float): Pair<Float, Float> = sin(rad) to cos(rad)
}
