package com.example.game.gl

import android.content.Context
import android.opengl.GLSurfaceView
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

/**
 * Hardware-accelerated OpenGL ES 3.0 GLSurfaceView wrapper for smooth 60 FPS gameplay
 * on Xiaomi Mi 10T Pro (Adreno 650) and wide Android device support.
 */
class MotoSurfaceView(
    context: Context,
    val gameRenderer: GameRenderer,
) : GLSurfaceView(context) {
    init {
        setEGLContextClientVersion(3)
        // Preserve EGL context across transient pauses for instant resume
        preserveEGLContextOnPause = true
        // 4x MSAA anti-aliasing (falls back to plain 8888/24 if unsupported)
        setEGLConfigChooser(object : GLSurfaceView.EGLConfigChooser {
            override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
                val attribs = intArrayOf(
                    EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 24,
                    EGL10.EGL_SAMPLE_BUFFERS, 1, EGL10.EGL_SAMPLES, 4,
                    0x3038, 4, // EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT
                    EGL10.EGL_NONE,
                )
                val configs = arrayOfNulls<EGLConfig>(1)
                val num = IntArray(1)
                val ok = egl.eglChooseConfig(display, attribs, configs, 1, num)
                if (ok && num[0] > 0 && configs[0] != null) return configs[0]!!
                val fallback = intArrayOf(
                    EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 24, 0x3038, 4, EGL10.EGL_NONE,
                )
                egl.eglChooseConfig(display, fallback, configs, 1, num)
                return configs[0]!!
            }
        })
        setRenderer(gameRenderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        // Prevent any accidental selection or focus highlight during touch driving
        isFocusable = false
        isFocusableInTouchMode = false
    }
}
