package com.pokedaisy.app

import android.opengl.GLSurfaceView
import android.util.Log
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay

/**
 * The game screen's GL context, ahead of the app's own drawing on the GPU (EGL_IMG_context_priority): the companion opening
 * drew several heavy pictures at once on an Adreno 610, and the game's waited behind them. DS RESOLUTION's context
 * (pk_nds_gl.cpp) asks for the same: with that one alone ahead, this one missed its refreshes instead.
 * A hint only: a driver without it, or one that turns it down, gives the plain context GLSurfaceView would have made.
 */
internal class GamePriorityContext(private val glVersion: Int) : GLSurfaceView.EGLContextFactory {
    override fun createContext(egl: EGL10, display: EGLDisplay, config: EGLConfig): EGLContext? {
        if (egl.eglQueryString(display, EGL10.EGL_EXTENSIONS)?.split(' ')?.contains("EGL_IMG_context_priority") == true) {
            val first = egl.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT, intArrayOf(
                EGL_CONTEXT_CLIENT_VERSION, glVersion, EGL_CONTEXT_PRIORITY_LEVEL_IMG, EGL_CONTEXT_PRIORITY_HIGH_IMG, EGL10.EGL_NONE))
            if (first != null && first != EGL10.EGL_NO_CONTEXT) return first
            egl.eglGetError()   // the refusal's, else GLSurfaceView's next check reads it as its own
        }
        return egl.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT,
            intArrayOf(EGL_CONTEXT_CLIENT_VERSION, glVersion, EGL10.EGL_NONE))
    }

    override fun destroyContext(egl: EGL10, display: EGLDisplay, context: EGLContext) {
        if (!egl.eglDestroyContext(display, context)) Log.w("pokedaisy", "eglDestroyContext: 0x%X".format(egl.eglGetError()))
    }

    private companion object {
        const val EGL_CONTEXT_CLIENT_VERSION = 0x3098
        const val EGL_CONTEXT_PRIORITY_LEVEL_IMG = 0x3100
        const val EGL_CONTEXT_PRIORITY_HIGH_IMG = 0x3101
    }
}
