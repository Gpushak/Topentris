package com.topentris.ui

import android.content.Context
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.os.SystemClock
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.topentris.audio.Soundtrack
import kotlinx.coroutines.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs

internal class VoidWorld {
    var playing = false
    var impact = 0f
    var frame by mutableStateOf(voidFrame(null,0,0f,false,0f))
}

internal val LocalWorld = staticCompositionLocalOf<VoidWorld?> { null }

@Composable
internal fun VoidBackground(world: VoidWorld, soundtrack: Soundtrack, reducedQuality: Boolean) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val renderer = remember { StarRenderer(context) }
    SideEffect { renderer.reducedQuality = reducedQuality }
    val gl = remember {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        }
    }
    AndroidView(factory = { gl }, modifier = Modifier.fillMaxSize())
    var running by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) { running = false; gl.onPause() }
            if (event == Lifecycle.Event.ON_RESUME) { gl.onResume(); running = true }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); gl.onPause() }
    }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var track: String? = null
        var loaded: VoidScore? = null
        var stamp = -1L
        var job: Job? = null
        var checkAt = 0L
        var sampleAt = 0L
        var playback = soundtrack.playback()
        var last = SystemClock.elapsedRealtime()
        var seconds = 0f
        while (isActive) {
            withFrameNanos {
                val now = SystemClock.elapsedRealtime()
                val dt = (now-last).coerceIn(0L,100L)*.001f
                seconds += dt
                last = now
                if (now-sampleAt >= 40) {
                    playback = soundtrack.playback()
                    sampleAt = now
                }
                val current = playback.track
                if (track != current || now >= checkAt) {
                    checkAt = now + 750
                    val file = current?.takeUnless { it.startsWith("packs/") }?.let { previewFile(context, voidScoreId(it)) }
                    val revision = file?.lastModified() ?: 0L
                    if (track != current || revision != stamp) {
                        job?.cancel()
                        track = current
                        stamp = revision
                        loaded = null
                        if (current != null) job = launch {
                            loaded = withContext(Dispatchers.IO) { VoidScore.load(context,current,file) }
                        }
                    }
                }
                val ms = playback.positionMs + (now-sampleAt).toInt()
                val score = loaded?.takeIf { playback.playing && abs(playback.durationMs-it.duration)<1000 }
                world.impact = (world.impact-dt*2).coerceAtLeast(0f)
                val frame = voidFrame(score,ms,seconds,world.playing,world.impact)
                world.frame = frame
                renderer.state = frame.data
                gl.requestRender()
            }
        }
    }
}

private class StarRenderer(private val context: Context) : GLSurfaceView.Renderer {
    @Volatile var state = FloatArray(20)
    private var aspect = 1f
    private var scale = 1f
    private val uniforms = IntArray(5)
    @Volatile var reducedQuality = false
    private val count = 65_536

    private fun shader(type: Int, file: String): Int {
        val id = glCreateShader(type)
        glShaderSource(id, context.assets.open("void/$file").bufferedReader().use { it.readText() })
        glCompileShader(id)
        val status = IntArray(1)
        glGetShaderiv(id, GL_COMPILE_STATUS, status, 0)
        check(status[0]!=0) { glGetShaderInfoLog(id) }
        return id
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val program = glCreateProgram()
        for (id in intArrayOf(shader(GL_VERTEX_SHADER,"space.vert"),shader(GL_FRAGMENT_SHADER,"space.frag"))) {
            glAttachShader(program,id)
            glDeleteShader(id)
        }
        glLinkProgram(program)
        val result = IntArray(1)
        glGetProgramiv(program, GL_LINK_STATUS, result,0)
        check(result[0]!=0) { glGetProgramInfoLog(program) }
        glUseProgram(program)
        listOf("clockData","shape","sound","lens","eventData").forEachIndexed { i,name ->
            uniforms[i] = glGetUniformLocation(program,name)
        }
        val data = ByteBuffer.allocateDirect(count*16).order(ByteOrder.nativeOrder()).asFloatBuffer()
        var seed = 31L
        repeat(count*4) {
            seed = seed*16807%2147483647
            data.put((seed/2147483647.0).toFloat())
        }
        data.position(0)
        glGenBuffers(1,result,0)
        glBindBuffer(GL_ARRAY_BUFFER,result[0])
        glBufferData(GL_ARRAY_BUFFER,count*16,data,GL_STATIC_DRAW)
        val pos = glGetAttribLocation(program,"seed")
        glEnableVertexAttribArray(pos)
        glVertexAttribPointer(pos,4,GL_FLOAT,false,0,0)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE,GL_ONE)
        glClearColor(0f,0f,0f,1f)
    }
    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        glViewport(0,0,width,height)
        aspect = width.toFloat()/height.coerceAtLeast(1)
        scale = width/520f
    }
    override fun onDrawFrame(gl: GL10?) {
        val data = state.copyOf()
        data[1] = aspect
        // Seeds are uniformly distributed. Reuse the same buffer and compensate for lower density.
        val reduced = reducedQuality
        data[2] = if (reduced) scale * 1.1f else scale
        glClear(GL_COLOR_BUFFER_BIT)
        for (i in uniforms.indices) glUniform4fv(uniforms[i],1,data,4*i)
        glDrawArrays(GL_POINTS, 0, if (reduced) count * 3 / 4 else count)
    }
}
