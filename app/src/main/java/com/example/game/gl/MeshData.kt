package com.example.game.gl

import android.opengl.GLES30
import com.example.game.math.Vec3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Interleaved vertex layout:
 * pos (3) + normal (3) + color (4) + uv (2) = 12 floats = 48 bytes per vertex.
 */
class GpuMesh(
    val vao: Int,
    val vbo: Int,
    val ebo: Int,
    val indexCount: Int,
) {
    fun draw(mode: Int = GLES30.GL_TRIANGLES) {
        if (indexCount <= 0) return
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawElements(mode, indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        val arr = intArrayOf(vbo, ebo)
        GLES30.glDeleteBuffers(2, arr, 0)
        GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
    }
}

class MeshBuilder(initialVertices: Int = 256) {
    private var verts = FloatArray(initialVertices * 12)
    private var vertCount = 0
    private var indices = IntArray(initialVertices * 3)
    private var idxCount = 0

    private fun ensureVerts(extra: Int) {
        val needed = (vertCount + extra) * 12
        if (needed > verts.size) {
            verts = verts.copyOf(maxOf(needed, verts.size * 2))
        }
    }

    private fun ensureIdx(extra: Int) {
        val needed = idxCount + extra
        if (needed > indices.size) {
            indices = indices.copyOf(maxOf(needed, indices.size * 2))
        }
    }

    fun vertex(
        px: Float, py: Float, pz: Float,
        nx: Float, ny: Float, nz: Float,
        r: Float, g: Float, b: Float, a: Float = 1f,
        u: Float = 0f, v: Float = 0f,
    ): Int {
        ensureVerts(1)
        val o = vertCount * 12
        verts[o] = px; verts[o + 1] = py; verts[o + 2] = pz
        verts[o + 3] = nx; verts[o + 4] = ny; verts[o + 5] = nz
        verts[o + 6] = r; verts[o + 7] = g; verts[o + 8] = b; verts[o + 9] = a
        verts[o + 10] = u; verts[o + 11] = v
        return vertCount++
    }

    fun tri(a: Int, b: Int, c: Int) {
        ensureIdx(3)
        indices[idxCount++] = a
        indices[idxCount++] = b
        indices[idxCount++] = c
    }

    fun quad(a: Int, b: Int, c: Int, d: Int) {
        tri(a, b, c)
        tri(a, c, d)
    }

    fun addBox(
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float, a: Float = 1f,
        uTag: Float = 0f,
        rotX: Float = 0f,
        rotY: Float = 0f,
        rotZ: Float = 0f,
    ) {
        val hx = sx * 0.5f
        val hy = sy * 0.5f
        val hz = sz * 0.5f

        val cxr = cos(rotX); val sxr = sin(rotX)
        val cyr = cos(rotY); val syr = sin(rotY)
        val czr = cos(rotZ); val szr = sin(rotZ)

        fun xf(x: Float, y: Float, z: Float): Vec3 {
            // Rotate X, then Z, then Y
            val y1 = y * cxr - z * sxr
            val z1 = y * sxr + z * cxr
            val x2 = x * czr - y1 * szr
            val y2 = x * szr + y1 * czr
            val x3 = x2 * cyr + z1 * syr
            val z3 = -x2 * syr + z1 * cyr
            return Vec3(x3, y2, z3)
        }

        val faces = arrayOf(
            // normal, 4 corners
            Pair(Vec3(0f, 0f, 1f), arrayOf(Vec3(-hx, -hy, hz), Vec3(hx, -hy, hz), Vec3(hx, hy, hz), Vec3(-hx, hy, hz))),
            Pair(Vec3(0f, 0f, -1f), arrayOf(Vec3(hx, -hy, -hz), Vec3(-hx, -hy, -hz), Vec3(-hx, hy, -hz), Vec3(hx, hy, -hz))),
            Pair(Vec3(1f, 0f, 0f), arrayOf(Vec3(hx, -hy, hz), Vec3(hx, -hy, -hz), Vec3(hx, hy, -hz), Vec3(hx, hy, hz))),
            Pair(Vec3(-1f, 0f, 0f), arrayOf(Vec3(-hx, -hy, -hz), Vec3(-hx, -hy, hz), Vec3(-hx, hy, hz), Vec3(-hx, hy, -hz))),
            Pair(Vec3(0f, 1f, 0f), arrayOf(Vec3(-hx, hy, hz), Vec3(hx, hy, hz), Vec3(hx, hy, -hz), Vec3(-hx, hy, -hz))),
            Pair(Vec3(0f, -1f, 0f), arrayOf(Vec3(-hx, -hy, -hz), Vec3(hx, -hy, -hz), Vec3(hx, -hy, hz), Vec3(-hx, -hy, hz))),
        )
        for ((n, cs) in faces) {
            val rn = xf(n.x, n.y, n.z)
            val i0 = xf(cs[0].x, cs[0].y, cs[0].z)
            val i1 = xf(cs[1].x, cs[1].y, cs[1].z)
            val i2 = xf(cs[2].x, cs[2].y, cs[2].z)
            val i3 = xf(cs[3].x, cs[3].y, cs[3].z)
            val v0 = vertex(cx + i0.x, cy + i0.y, cz + i0.z, rn.x, rn.y, rn.z, r, g, b, a, uTag, 0f)
            val v1 = vertex(cx + i1.x, cy + i1.y, cz + i1.z, rn.x, rn.y, rn.z, r, g, b, a, uTag, 0f)
            val v2 = vertex(cx + i2.x, cy + i2.y, cz + i2.z, rn.x, rn.y, rn.z, r, g, b, a, uTag, 1f)
            val v3 = vertex(cx + i3.x, cy + i3.y, cz + i3.z, rn.x, rn.y, rn.z, r, g, b, a, uTag, 1f)
            quad(v0, v1, v2, v3)
        }
    }

    /** Vertical cylinder aligned along Y, or along X/Z if axis specified */
    fun addCylinderY(
        cx: Float, cy: Float, cz: Float,
        radiusBottom: Float, radiusTop: Float, height: Float,
        segments: Int,
        r: Float, g: Float, b: Float, a: Float = 1f,
        uTag: Float = 0f,
        capTop: Boolean = true,
    ) {
        val y0 = cy - height * 0.5f
        val y1 = cy + height * 0.5f
        val base = vertCount
        for (i in 0..segments) {
            val th = (i.toFloat() / segments) * (2f * PI.toFloat())
            val c = cos(th)
            val s = sin(th)
            vertex(cx + c * radiusBottom, y0, cz + s * radiusBottom, c, 0f, s, r, g, b, a, uTag, 0f)
            vertex(cx + c * radiusTop, y1, cz + s * radiusTop, c, 0f, s, r, g, b, a, uTag, 1f)
        }
        for (i in 0 until segments) {
            val i0 = base + i * 2
            quad(i0, i0 + 2, i0 + 3, i0 + 1)
        }
        if (capTop && radiusTop > 0.001f) {
            val center = vertex(cx, y1, cz, 0f, 1f, 0f, r, g, b, a, uTag, 0.5f)
            val ringStart = vertCount
            for (i in 0..segments) {
                val th = (i.toFloat() / segments) * (2f * PI.toFloat())
                vertex(cx + cos(th) * radiusTop, y1, cz + sin(th) * radiusTop, 0f, 1f, 0f, r, g, b, a, uTag, 0.5f)
            }
            for (i in 0 until segments) {
                tri(center, ringStart + i + 1, ringStart + i)
            }
        }
    }

    /** Cylinder oriented between arbitrary 3D points p0 and p1 (awesome for limbs, forks, cables, exhaust!) */
    fun addTubeBetween(
        p0: Vec3, p1: Vec3,
        r0: Float, r1: Float,
        segments: Int,
        r: Float, g: Float, b: Float, a: Float = 1f,
        uTag: Float = 0f,
    ) {
        val dir = (p1 - p0)
        val len = dir.length()
        if (len < 1e-4f) return
        val axis = dir / len
        val ref = if (kotlin.math.abs(axis.y) < 0.9f) Vec3(0f, 1f, 0f) else Vec3(1f, 0f, 0f)
        val u = axis.cross(ref).normalized()
        val v = axis.cross(u).normalized()

        val base = vertCount
        for (i in 0..segments) {
            val th = (i.toFloat() / segments) * (2f * PI.toFloat())
            val c = cos(th)
            val s = sin(th)
            val n = u * c + v * s
            val q0 = p0 + n * r0
            val q1 = p1 + n * r1
            vertex(q0.x, q0.y, q0.z, n.x, n.y, n.z, r, g, b, a, uTag, 0f)
            vertex(q1.x, q1.y, q1.z, n.x, n.y, n.z, r, g, b, a, uTag, 1f)
        }
        for (i in 0 until segments) {
            val i0 = base + i * 2
            quad(i0, i0 + 2, i0 + 3, i0 + 1)
        }
    }

    /** Wheel torus aligned in YZ plane (axle along X, forward along +Z) */
    fun addWheelTorusX(
        cx: Float, cy: Float, cz: Float,
        majorR: Float, minorR: Float,
        majorSegs: Int, minorSegs: Int,
        r: Float, g: Float, b: Float, a: Float = 1f,
        uTag: Float = 0f,
    ) {
        val base = vertCount
        for (i in 0..majorSegs) {
            val u = (i.toFloat() / majorSegs) * (2f * PI.toFloat())
            val cu = cos(u)
            val su = sin(u)
            for (j in 0..minorSegs) {
                val v = (j.toFloat() / minorSegs) * (2f * PI.toFloat())
                val cv = cos(v)
                val sv = sin(v)
                val ring = majorR + minorR * cv
                val x = cx + minorR * sv
                val y = cy + ring * cu
                val z = cz + ring * su
                val nx = sv
                val ny = cv * cu
                val nz = cv * su
                vertex(x, y, z, nx, ny, nz, r, g, b, a, uTag, 0f)
            }
        }
        val stride = minorSegs + 1
        for (i in 0 until majorSegs) {
            for (j in 0 until minorSegs) {
                val a0 = base + i * stride + j
                val b0 = base + (i + 1) * stride + j
                quad(a0, b0, b0 + 1, a0 + 1)
            }
        }
    }

    fun addSphere(
        cx: Float, cy: Float, cz: Float,
        rx: Float, ry: Float, rz: Float,
        stacks: Int, slices: Int,
        r: Float, g: Float, b: Float, a: Float = 1f,
        uTag: Float = 0f,
    ) {
        val base = vertCount
        for (i in 0..stacks) {
            val phi = (i.toFloat() / stacks) * PI.toFloat()
            val sp = sin(phi)
            val cp = cos(phi)
            for (j in 0..slices) {
                val th = (j.toFloat() / slices) * (2f * PI.toFloat())
                val st = sin(th)
                val ct = cos(th)
                val nx = ct * sp
                val ny = cp
                val nz = st * sp
                vertex(cx + nx * rx, cy + ny * ry, cz + nz * rz, nx, ny, nz, r, g, b, a, uTag, 0f)
            }
        }
        val stride = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a0 = base + i * stride + j
                val b0 = base + (i + 1) * stride + j
                quad(a0, a0 + 1, b0 + 1, b0)
            }
        }
    }

    fun build(): GpuMesh {
        val vaoArr = IntArray(1)
        GLES30.glGenVertexArrays(1, vaoArr, 0)
        val vao = vaoArr[0]
        val bufs = IntArray(2)
        GLES30.glGenBuffers(2, bufs, 0)
        val vbo = bufs[0]
        val ebo = bufs[1]

        val vBuf: FloatBuffer = ByteBuffer.allocateDirect(vertCount * 12 * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(verts, 0, vertCount * 12)
                position(0)
            }

        val iBuf: IntBuffer = ByteBuffer.allocateDirect(idxCount * 4)
            .order(ByteOrder.nativeOrder())
            .asIntBuffer()
            .apply {
                put(indices, 0, idxCount)
                position(0)
            }

        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertCount * 12 * 4, vBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ebo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, idxCount * 4, iBuf, GLES30.GL_STATIC_DRAW)

        val stride = 12 * 4
        // aPos
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        // aNormal
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        // aColor
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, stride, 6 * 4)
        // aUV
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 2, GLES30.GL_FLOAT, false, stride, 10 * 4)

        GLES30.glBindVertexArray(0)
        return GpuMesh(vao, vbo, ebo, idxCount)
    }
}
