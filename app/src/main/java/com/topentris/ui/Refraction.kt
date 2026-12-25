package com.topentris.ui

import android.opengl.GLES20.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal data class GlassBounds(val rect: Rect, val radius: Float)

// Owned by the GL thread, recreated with the EGL context. Keep the particle
// buffer at attribute 0 intact while drawing the glass quads at attribute 1.
internal class Refraction(private val program: Int) {
    private val box = location("box")
    private val radius = location("radius")
    private val viewport = location("viewport")
    private var width = 0
    private var height = 0

    private fun location(name: String) = if (program == 0) -1 else glGetUniformLocation(program, name)

    init {
        if (program != 0) {
            val ids = IntArray(1)
            glGenTextures(1, ids, 0)
            glBindTexture(GL_TEXTURE_2D, ids[0])
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            val quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer()
            quad.put(floatArrayOf(-1f,-1f, 1f,-1f, -1f,1f, 1f,1f)).position(0)
            glGenBuffers(1, ids, 0)
            glBindBuffer(GL_ARRAY_BUFFER, ids[0])
            glBufferData(GL_ARRAY_BUFFER, 32, quad, GL_STATIC_DRAW)
            glVertexAttribPointer(1, 2, GL_FLOAT, false, 0, 0)
        }
    }

    fun draw(panels: List<GlassBounds>, origin: Offset, w: Int, h: Int, stars: Int) {
        if (program == 0) return
        if (width != w || height != h) {
            width = w
            height = h
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGB, w, h, 0, GL_RGB, GL_UNSIGNED_BYTE, null)
        }
        // Copy once on GPU before drawing any panels, never read pixels back to the CPU.
        glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h)
        glDisable(GL_BLEND)
        glUseProgram(program)
        glEnableVertexAttribArray(1)
        glUniform2f(viewport, w.toFloat(), h.toFloat())
        for ((rect, r) in panels) {
            val center = rect.center - origin
            glUniform4f(box, center.x, h - center.y, rect.width / 2, rect.height / 2)
            glUniform1f(radius, minOf(r, rect.width / 2, rect.height / 2))
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        }
        glDisableVertexAttribArray(1)
        glUseProgram(stars)
        glEnable(GL_BLEND)
    }
}
