package com.topentris.ui

import android.content.Context
import android.util.Log
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.geometry.Offset
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.os.SystemClock
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.topentris.audio.Soundtrack
import com.topentris.game.VoidQuality
import com.topentris.game.VoidFps
import kotlinx.coroutines.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal class VoidWorld {
    private val glass = mutableMapOf<Any, GlassBounds>()
    private var cachedPanels: List<GlassBounds>? = null
    var previewingField = false

    fun updatePanel(key: Any, bounds: GlassBounds?) {
        val old = if (bounds == null) glass.remove(key) else glass.put(key, bounds)
        if (old != bounds) cachedPanels = null
    }

    fun panels() = if (previewingField) emptyList() else cachedPanels ?: glass.values.toList().also { cachedPanels = it }
    var origin = Offset.Zero
    var beat by mutableFloatStateOf(0f)
    var playing = false
    var impact = 0f
    var frame by mutableStateOf(voidFrame(null,0,0f,false,0f))
}

internal val LocalWorld = staticCompositionLocalOf<VoidWorld?> { null }

// Keep the fractional cadence across vsyncs (e.g. 45 fps on a 60 Hz display).
internal class VoidFrameLimiter(maxFps: Int) {
    private val interval = 1_000_000_000L / maxFps.coerceIn(VoidFps.range)
    private var next = 0L

    fun due(now: Long): Boolean {
        if (now + 500_000L < next) return false
        if (next == 0L || now - next >= interval) next = now
        next += interval
        return true
    }
}

@Composable
internal fun VoidBackground(world: VoidWorld, soundtrack: Soundtrack, quality: VoidQuality, maxFps: Int) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val renderer = remember { StarRenderer(context) }
    SideEffect { renderer.quality = quality }
    val limiter by rememberUpdatedState(remember(maxFps) { VoidFrameLimiter(maxFps) })
    val gl = remember {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        }
    }
    AndroidView(factory = { gl }, modifier = Modifier.fillMaxSize()
        // The GL surface lives behind the window. Leave a transparent opening under the Compose UI.
        .drawBehind { drawRect(Color.Transparent, blendMode = BlendMode.Clear) }
        .onGloballyPositioned { world.origin = it.positionInRoot() })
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
        val blend = VoidTrackBlend()
        while (isActive) {
            withFrameNanos { frameTime ->
                if (!limiter.due(frameTime)) return@withFrameNanos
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
                world.beat = (score?.get("kick")?.pulse(ms, 165f) ?: 0f).coerceIn(0f, 1f)
                world.frame = frame
                renderer.panels = if (renderer.quality == VoidQuality.MAXIMUM) world.panels() else emptyList()
                renderer.origin = world.origin
                val loading = world.playing && current != null && (job?.isActive == true || playback.durationMs <= 0)
                renderer.state = blend.sample(frame, playback.playId, loading, now, seconds, world.playing, world.impact)
                gl.requestRender()
            }
        }
    }
}

private class StarRenderer(private val context: Context) : GLSurfaceView.Renderer {
    @Volatile var state = VoidStarLayers(FloatArray(20))
    private var aspect = 1f
    private var scale = 1f
    @Volatile var quality = VoidQuality.BALANCED
    private val count = VoidQuality.MAXIMUM.stars

    @Volatile var panels: List<GlassBounds> = emptyList()
    @Volatile var origin = Offset.Zero
    private class StarProgram(val id: Int) {
        val uniforms = listOf("clockData","shape","sound","lens","eventData","rotations","rotationGain")
            .map { glGetUniformLocation(id, it) }.toIntArray()
    }
    private lateinit var normal: StarProgram
    private lateinit var warp: StarProgram
    private var glass: Refraction? = null
    private var width = 0
    private var height = 0

    private fun shader(type: Int, file: String, prefix: String): Int {
        val id = glCreateShader(type)
        glShaderSource(id, prefix + context.assets.open("void/$file").bufferedReader().use { it.readText() })
        glCompileShader(id)
        val status = IntArray(1)
        glGetShaderiv(id, GL_COMPILE_STATUS, status, 0)
        check(status[0]!=0) { glGetShaderInfoLog(id) }
        return id
    }

    private fun link(name: String, prefix: String = ""): Int {
        val program = glCreateProgram()
        for (id in intArrayOf(shader(GL_VERTEX_SHADER,"$name.vert",prefix),shader(GL_FRAGMENT_SHADER,"$name.frag",prefix))) {
            glAttachShader(program,id)
            glDeleteShader(id)
        }
        glBindAttribLocation(program, if (name == "space") 0 else 1, if (name == "space") "seed" else "corner")
        glLinkProgram(program)
        val result = IntArray(1)
        glGetProgramiv(program, GL_LINK_STATUS, result,0)
        check(result[0]!=0) { glGetProgramInfoLog(program) }
        return program
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        glass = null
        normal = StarProgram(link("space"))
        warp = StarProgram(link("space", "#define WARP\n"))
        val result = IntArray(1)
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
        val pos = glGetAttribLocation(normal.id,"seed")
        glEnableVertexAttribArray(pos)
        glVertexAttribPointer(pos,4,GL_FLOAT,false,0,0)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE,GL_ONE)
        glClearColor(0f,0f,0f,1f)
    }
    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        this.width = width
        this.height = height
        glViewport(0,0,width,height)
        aspect = width.toFloat()/height.coerceAtLeast(1)
        scale = width/520f
    }
    private fun drawStars(data: FloatArray, profile: VoidQuality, gain: Float): Int {
        val stars = if (data[17] != 0f) warp else normal
        glUseProgram(stars.id)
        val uniforms = stars.uniforms
        val t = data[0]
        glUniform4f(uniforms[0], t, aspect, scale * profile.sizeScale, data[3])
        for (i in 1..4) {
            val j = i * 4
            glUniform4f(uniforms[i], data[j], data[j+1], data[j+2], data[j+3])
        }
        // These three rotations are identical for every star. Keep the shader's rotation order.
        val xy = .16f*t + data[13]*3f
        val yz = .34f*sin(.25f*t) + .83f*(data[12]-.5f)
        val xz = .25f*cos(t*.21f)
        glUniform4f(uniforms[5], cos(xy), sin(xy), cos(yz), sin(yz))
        glUniform3f(uniforms[6], cos(xz), sin(xz), profile.glowGain * gain)
        glDrawArrays(GL_POINTS, 0, profile.stars)
        return stars.id
    }

    override fun onDrawFrame(gl: GL10?) {
        val layers = state
        val profile = quality
        glClear(GL_COLOR_BUFFER_BIT)
        // Stars use additive blending. Scale their light before the single glass pass.
        val tail = layers.outgoing
        val program = if (tail == null) drawStars(layers.incoming, profile, 1f) else {
            val old = drawStars(tail, profile, 1f - layers.mix)
            if (layers.mix > 0f) drawStars(layers.incoming, profile, layers.mix) else old
        }
        val surfaces = panels
        if (profile != VoidQuality.MAXIMUM || surfaces.isEmpty() || width == 0 || height == 0) return
        if (glass == null) {
            glass = runCatching { Refraction(link("glass")) }.getOrElse {
                Log.w("DigitalVoid", "Glass shader unavailable", it)
                Refraction(0)
            }
        }
        glass?.draw(surfaces, origin, width, height, program)
    }
}
