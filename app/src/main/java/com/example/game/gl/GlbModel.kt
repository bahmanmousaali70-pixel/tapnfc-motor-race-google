package com.example.game.gl

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLUtils
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Minimal, allocation-conscious GLB 2.0 loader for the bundled CC0 models.
 *
 * The shipped bike/rider assets are intentionally single-mesh, single-material
 * PBR models (POSITION + NORMAL + TEXCOORD_0, uint indices, embedded
 * baseColor/ORM/normal JPEGs). Supporting exactly that subset keeps the APK
 * native and offline without pulling a whole engine into the game, while still
 * replacing the old procedural toy geometry with real textured models.
 */
class GlbModel private constructor(
    private val vao: Int,
    private val vbo: Int,
    private val ebo: Int,
    private val indexCount: Int,
    private val textures: IntArray,
    val minY: Float,
    val maxY: Float,
    val minZ: Float,
    val maxZ: Float,
) {
    fun draw() {
        for (i in textures.indices) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + i)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[i])
        }
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    fun release() {
        GLES30.glDeleteBuffers(2, intArrayOf(vbo, ebo), 0)
        GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
        if (textures.isNotEmpty()) GLES30.glDeleteTextures(textures.size, textures, 0)
    }

    companion object {
        fun load(assets: AssetManager, path: String, poseRider: Boolean = false): GlbModel {
            val bytes = assets.open(path).use { it.readBytes() }
            require(bytes.size > 20) { "GLB too small: $path" }
            val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(header.getInt(0) == 0x46546C67) { "Not a GLB file: $path" } // glTF
            val jsonLength = header.getInt(12)
            val json = JSONObject(String(bytes, 20, jsonLength, Charsets.UTF_8))
            var offset = 20 + jsonLength
            var binOffset = -1
            var binLength = 0
            while (offset + 8 <= bytes.size) {
                val chunkLength = header.getInt(offset)
                val chunkType = header.getInt(offset + 4)
                if (chunkType == 0x004E4942) { // BIN\0
                    binOffset = offset + 8
                    binLength = chunkLength
                    break
                }
                offset += 8 + chunkLength
            }
            require(binOffset >= 0) { "GLB has no binary chunk: $path" }
            val bin = ByteBuffer.wrap(bytes, binOffset, binLength).order(ByteOrder.LITTLE_ENDIAN)

            val primitive = json.getJSONArray("meshes").getJSONObject(0)
                .getJSONArray("primitives").getJSONObject(0)
            val attributes = primitive.getJSONObject("attributes")
            val positions = readFloatAccessor(json, bin, attributes.getInt("POSITION"), 3)
            var normals = readFloatAccessor(json, bin, attributes.getInt("NORMAL"), 3)
            val uvs = readFloatAccessor(json, bin, attributes.getInt("TEXCOORD_0"), 2)
            val indices = readIndexAccessor(json, bin, primitive.getInt("indices"))

            if (poseRider) {
                poseRiderVertices(positions)
                normals = computeNormals(positions, indices)
            }

            var minY = Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            var minZ = Float.MAX_VALUE
            var maxZ = -Float.MAX_VALUE
            var i = 0
            while (i < positions.size) {
                minY = min(minY, positions[i + 1]); maxY = max(maxY, positions[i + 1])
                minZ = min(minZ, positions[i + 2]); maxZ = max(maxZ, positions[i + 2])
                i += 3
            }

            val vertexCount = positions.size / 3
            val interleaved = FloatArray(vertexCount * 8)
            for (v in 0 until vertexCount) {
                val o = v * 8
                interleaved[o] = positions[v * 3]
                interleaved[o + 1] = positions[v * 3 + 1]
                interleaved[o + 2] = positions[v * 3 + 2]
                interleaved[o + 3] = normals[v * 3]
                interleaved[o + 4] = normals[v * 3 + 1]
                interleaved[o + 5] = normals[v * 3 + 2]
                interleaved[o + 6] = uvs[v * 2]
                interleaved[o + 7] = uvs[v * 2 + 1]
            }

            val vaoArr = IntArray(1)
            GLES30.glGenVertexArrays(1, vaoArr, 0)
            val buffers = IntArray(2)
            GLES30.glGenBuffers(2, buffers, 0)
            GLES30.glBindVertexArray(vaoArr[0])
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffers[0])
            val vertexBuffer = ByteBuffer.allocateDirect(interleaved.size * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer()
                .apply { put(interleaved); position(0) }
            GLES30.glBufferData(
                GLES30.GL_ARRAY_BUFFER, interleaved.size * 4, vertexBuffer, GLES30.GL_STATIC_DRAW,
            )
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, buffers[1])
            val indexBuffer = ByteBuffer.allocateDirect(indices.size * 4)
                .order(ByteOrder.nativeOrder()).asIntBuffer()
                .apply { put(indices); position(0) }
            GLES30.glBufferData(
                GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, indexBuffer, GLES30.GL_STATIC_DRAW,
            )
            val stride = 8 * 4
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
            GLES30.glEnableVertexAttribArray(3)
            GLES30.glVertexAttribPointer(3, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)
            GLES30.glBindVertexArray(0)

            val textures = loadEmbeddedTextures(json, bytes, binOffset)
            return GlbModel(
                vaoArr[0], buffers[0], buffers[1], indices.size, textures,
                minY, maxY, minZ, maxZ,
            )
        }

        private fun accessorView(json: JSONObject, accessorIndex: Int): Triple<Int, Int, Int> {
            val accessor = json.getJSONArray("accessors").getJSONObject(accessorIndex)
            val view = json.getJSONArray("bufferViews").getJSONObject(accessor.getInt("bufferView"))
            val byteOffset = view.optInt("byteOffset", 0) + accessor.optInt("byteOffset", 0)
            return Triple(byteOffset, accessor.getInt("count"), view.optInt("byteStride", 0))
        }

        private fun readFloatAccessor(
            json: JSONObject, bin: ByteBuffer, accessorIndex: Int, components: Int,
        ): FloatArray {
            val (byteOffset, count, byteStride) = accessorView(json, accessorIndex)
            val stride = if (byteStride == 0) components * 4 else byteStride
            val out = FloatArray(count * components)
            for (v in 0 until count) {
                val base = byteOffset + v * stride
                for (c in 0 until components) out[v * components + c] = bin.getFloat(base + c * 4)
            }
            return out
        }

        private fun readIndexAccessor(json: JSONObject, bin: ByteBuffer, accessorIndex: Int): IntArray {
            val accessor = json.getJSONArray("accessors").getJSONObject(accessorIndex)
            val (byteOffset, count, _) = accessorView(json, accessorIndex)
            val out = IntArray(count)
            when (accessor.getInt("componentType")) {
                5125 -> for (i in 0 until count) out[i] = bin.getInt(byteOffset + i * 4)
                5123 -> for (i in 0 until count) out[i] = bin.getShort(byteOffset + i * 2).toInt() and 0xFFFF
                5121 -> for (i in 0 until count) out[i] = bin.get(byteOffset + i).toInt() and 0xFF
                else -> error("Unsupported GLB index component type")
            }
            return out
        }

        private fun loadEmbeddedTextures(json: JSONObject, bytes: ByteArray, binOffset: Int): IntArray {
            if (!json.has("images")) return IntArray(0)
            val images = json.getJSONArray("images")
            val views = json.getJSONArray("bufferViews")
            val count = min(images.length(), 3)
            val textures = IntArray(count)
            GLES30.glGenTextures(count, textures, 0)
            val extensions = GLES30.glGetString(GLES30.GL_EXTENSIONS) ?: ""
            val maxAnisotropy = if (extensions.contains("GL_EXT_texture_filter_anisotropic")) {
                val value = FloatArray(1)
                GLES30.glGetFloatv(0x84FF, value, 0) // GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT
                min(value[0], 8f)
            } else 1f
            for (i in 0 until count) {
                val image = images.getJSONObject(i)
                val view = views.getJSONObject(image.getInt("bufferView"))
                val start = binOffset + view.optInt("byteOffset", 0)
                val length = view.getInt("byteLength")
                val bitmap = BitmapFactory.decodeByteArray(bytes, start, length)
                    ?: error("Could not decode embedded GLB texture $i")
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[i])
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
                if (maxAnisotropy > 1f) {
                    GLES30.glTexParameterf(GLES30.GL_TEXTURE_2D, 0x84FE, maxAnisotropy)
                }
                // Base color is sRGB; ORM/normal are linear data.
                val internalFormat = if (i == 0) 0x8C43 else GLES30.GL_RGBA // GL_SRGB8_ALPHA8
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, internalFormat, bitmap, 0)
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
                bitmap.recycle()
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            return textures
        }

        /** Bends the standing CC0 racer into a tucked riding pose (smooth weights). */
        private fun poseRiderVertices(p: FloatArray) {
            val hip = 0.98f
            val knee = 0.55f
            fun rotX(y: Float, z: Float, cy: Float, cz: Float, deg: Float): Pair<Float, Float> {
                val a = deg * (Math.PI / 180.0).toFloat()
                val c = cos(a); val s = sin(a)
                val dy = y - cy; val dz = z - cz
                return Pair(cy + dy * c - dz * s, cz + dy * s + dz * c)
            }
            fun smooth(a: Float, b: Float, v: Float): Float {
                val t = ((v - a) / (b - a)).coerceIn(0f, 1f)
                return t * t * (3f - 2f * t)
            }
            var i = 0
            while (i < p.size) {
                val x = p[i]
                val y0 = p[i + 1] + 0.96f
                val z0 = p[i + 2]
                val (thighY, thighZ) = rotX(y0, z0, hip, 0f, -72f)
                val kneeY = hip + (knee - hip) * cos(72f * (Math.PI / 180.0).toFloat())
                val kneeZ = -(knee - hip) * sin(72f * (Math.PI / 180.0).toFloat())
                var (shinY, shinZ) = rotX(y0, z0, knee, 0f, 48f)
                shinY += kneeY - knee; shinZ += kneeZ
                val wShin = 1f - smooth(0.46f, 0.64f, y0)
                val legY = thighY * (1f - wShin) + shinY * wShin
                val legZ = thighZ * (1f - wShin) + shinZ * wShin
                var (upperY, upperZ) = rotX(y0, z0, hip, 0f, 46f)
                val armW = smooth(0.22f, 0.34f, kotlin.math.abs(x)) *
                    (1f - smooth(1.42f, 1.56f, y0)) * smooth(0.55f, 0.75f, y0)
                if (armW > 0f) {
                    val (armY, armZ) = rotX(upperY, upperZ, 1.35f, 0.33f, -34f)
                    upperY = upperY * (1f - armW) + armY * armW
                    upperZ = upperZ * (1f - armW) + armZ * armW
                }
                // Lift the helmet slightly so the rider looks ahead, not down at the tank
                val headW = smooth(1.50f, 1.62f, y0)
                if (headW > 0f) {
                    val (headY, headZ) = rotX(upperY, upperZ, 1.52f, 0.30f, -9f)
                    upperY = upperY * (1f - headW) + headY * headW
                    upperZ = upperZ * (1f - headW) + headZ * headW
                }
                val wUpper = smooth(0.88f, 1.08f, y0)
                p[i + 1] = (legY * (1f - wUpper) + upperY * wUpper) - 0.96f
                p[i + 2] = legZ * (1f - wUpper) + upperZ * wUpper
                i += 3
            }
        }

        private fun computeNormals(positions: FloatArray, indices: IntArray): FloatArray {
            val normals = FloatArray(positions.size)
            var i = 0
            while (i < indices.size) {
                val a = indices[i] * 3; val b = indices[i + 1] * 3; val c = indices[i + 2] * 3
                val abx = positions[b] - positions[a]
                val aby = positions[b + 1] - positions[a + 1]
                val abz = positions[b + 2] - positions[a + 2]
                val acx = positions[c] - positions[a]
                val acy = positions[c + 1] - positions[a + 1]
                val acz = positions[c + 2] - positions[a + 2]
                val nx = aby * acz - abz * acy
                val ny = abz * acx - abx * acz
                val nz = abx * acy - aby * acx
                for (v in intArrayOf(a, b, c)) {
                    normals[v] += nx; normals[v + 1] += ny; normals[v + 2] += nz
                }
                i += 3
            }
            var v = 0
            while (v < normals.size) {
                val len = sqrt(
                    normals[v] * normals[v] + normals[v + 1] * normals[v + 1] +
                        normals[v + 2] * normals[v + 2],
                ).coerceAtLeast(1e-6f)
                normals[v] /= len; normals[v + 1] /= len; normals[v + 2] /= len
                v += 3
            }
            return normals
        }
    }
}

/** Loads a standalone PBR texture (asphalt/grass) from assets. */
object AssetTextures {
    fun load(assets: AssetManager, path: String, srgb: Boolean): Int {
        val bitmap = assets.open(path).use { BitmapFactory.decodeStream(it) }
            ?: error("Could not decode texture $path")
        val texture = IntArray(1)
        GLES30.glGenTextures(1, texture, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
        val extensions = GLES30.glGetString(GLES30.GL_EXTENSIONS) ?: ""
        if (extensions.contains("GL_EXT_texture_filter_anisotropic")) {
            val value = FloatArray(1)
            GLES30.glGetFloatv(0x84FF, value, 0)
            GLES30.glTexParameterf(GLES30.GL_TEXTURE_2D, 0x84FE, min(value[0], 8f))
        }
        GLUtils.texImage2D(
            GLES30.GL_TEXTURE_2D, 0, if (srgb) 0x8C43 else GLES30.GL_RGBA, bitmap, 0,
        )
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        bitmap.recycle()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return texture[0]
    }
}
