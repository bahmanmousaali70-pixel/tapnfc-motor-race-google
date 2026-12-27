package com.example.game.gl

import android.content.Context
import android.opengl.GLSurfaceView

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
        // Crisp 8-8-8-8 color + 24-bit depth buffer
        setEGLConfigChooser(8, 8, 8, 8, 24, 0)
        setRenderer(gameRenderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        // Prevent any accidental selection or focus highlight during touch driving
        isFocusable = false
        isFocusableInTouchMode = false
    }
}
