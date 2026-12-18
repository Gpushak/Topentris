package com.topentris.ui

import android.content.Context
import com.topentris.audio.audioHash
import android.util.Log
import org.json.JSONObject
import java.security.MessageDigest
import kotlin.math.*

// Matches score_id in Studio. Preserve legacy Techno exports and USB overrides.
internal fun voidScoreId(track: String): String {
    val name = track.substringAfterLast('/')
    return when (track.substringBefore('/')) {
        "techno" -> name.removeSuffix(".mp3")
        "prikol" -> "metal--$name"
        else -> track.substringBefore('/') + "--" + name
    }
}

internal data class Cue(val ms: Int, val value: Float, val curve: String)

internal class Lane(val keys: List<Cue>) {
    fun index(ms: Int): Int {
        val i = keys.binarySearchBy(ms) { it.ms }
        return if (i < 0) -i - 2 else i
    }

    fun sample(ms: Int): Float {
        val i = index(ms)
        val a = keys.getOrNull(i) ?: return 0f
        val b = keys.getOrNull(i + 1) ?: return a.value
        val t = (ms - a.ms).toFloat() / (b.ms - a.ms)
        val k = when (a.curve) {
            "hold" -> 0f
            "smooth" -> t*t*(3-2*t)
            "in" -> t*t
            "out" -> t*(2-t)
            else -> t
        }
        return a.value + k * (b.value - a.value)
    }

    fun pulse(ms: Int, decay: Float): Float {
        val hit = keys.getOrNull(index(ms)) ?: return 0f
        return hit.value * exp((hit.ms - ms) / decay)
    }
}

internal class VoidScore(val seed: Int, val duration: Int, val lanes: Map<String, Lane>) {
    operator fun get(name: String) = lanes.getValue(name)

    companion object {
        private val names = "kick snare hat bass melody energy scene drop camera rotation zoom density light rim blocks".split(" ")
        fun read(text: String, name: String, hash: String): VoidScore {
            val obj = JSONObject(text)
            require(obj.getInt("version") == 1 && obj.getString("track") == name && obj.getString("sha256") == hash)
            val duration = obj.getInt("duration")
            require(duration in 1..3600000)
            val data = obj.getJSONObject("lanes")
            val curves = setOf("hold", "linear", "smooth", "in", "out")
            return VoidScore(obj.getInt("seed"), duration, names.associateWith { key ->
                val list = data.getJSONArray(key)
                var last = -1
                Lane(List(list.length()) { i ->
                    val item = list.getJSONArray(i)
                    val t = item.getInt(0)
                    val v = item.getDouble(1).toFloat()
                    val c = item.getString(2)
                    val max = when (key) { "scene" -> 5f; "drop" -> 2f; else -> 1f }
                    require(t > last && t <= duration && v in 0f..max && (max == 1f || v % 1f == 0f) && c in curves)
                    last = t
                    Cue(t, v, c)
                })
            })
        }

        fun load(context: Context, track: String, preview: java.io.File?): VoidScore? = runCatching {
            val name = track.substringAfterLast('/')
            if (track.startsWith("packs/")) {
                val file = java.io.File(context.filesDir,track)
                val score = java.io.File(file.path+".json")
                if (!score.isFile) return null
                return read(score.readText(), name, file.audioHash())
            }
            val digest = MessageDigest.getInstance("SHA-256")
            context.assets.open(track).use { stream ->
                val bytes = ByteArray(65536)
                while (true) {
                    val n = stream.read(bytes)
                    if (n < 0) break
                    digest.update(bytes, 0, n)
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            val text = preview?.readText() ?: context.assets.open("void/" + voidScoreId(track) + ".json")
                .bufferedReader().use { it.readText() }
            read(text, name, hash)
        }.onFailure { Log.w("DigitalVoid", "Cannot load $track", it) }.getOrNull()
    }
}

internal class VoidFrame(
    val data: FloatArray,
    val ms: Int,
    val score: VoidScore?,
    val rim: Float,
    val blocks: Float,
)

internal fun voidFrame(score: VoidScore?, ms: Int, seconds: Float, active: Boolean, impact: Float): VoidFrame {
    val d = FloatArray(20)
    val music = if (active) score else null
    if (music == null) {
        val phase = seconds / 14f
        d[0] = seconds * .22f
        d[4] = floor(phase) % 6
        d[5] = (d[4]+1)%6
        d[6] = ((phase%1-.73f)/.27f).coerceIn(0f,1f)
        d[7] = .88f
        d[8] = impact + (score?.get("kick")?.pulse(ms,150f) ?: 0f)*.18f
        d[12] = .5f
        d[13] = .4f
        d[14] = .5f
        d[15] = if (active) .7f else .18f
        return VoidFrame(d,ms,null,0f,0f)
    }
    val scenes = music["scene"]
    val i = scenes.index(ms)
    val current = scenes.keys.getOrNull(i)
    val drops = music["drop"]
    val j = drops.index(ms)
    val drop = drops.keys.getOrNull(j)
    val next = drops.keys.getOrNull(j+1)
    val age = ms - (drop?.ms ?: -10000)
    val peak = max(0f,1-age/1450f)
    val rise = if (next?.value == 2f) max(0f,1-(next.ms-ms)/1600f) else 0f
    d[0] = ms*.001f
    d[3] = music.seed.toFloat()
    d[5] = current?.value ?: 0f
    d[4] = scenes.keys.getOrNull(i-1)?.value ?: d[5]
    val t = ((ms-(current?.ms ?: 0))/1400f).coerceIn(0f,1f)
    d[6] = t*t*(3-2*t)
    d[7] = music["density"].sample(ms)
    d[8] = music["kick"].pulse(ms,125f)
    d[9] = music["bass"].sample(ms)
    d[10] = music["snare"].pulse(ms,90f)
    d[11] = music["hat"].pulse(ms,55f)
    d[12] = music["camera"].sample(ms)
    d[13] = music["rotation"].sample(ms)
    d[14] = music["zoom"].sample(ms)+rise*.21f
    d[15] = music["light"].sample(ms)*(.4f+.8f*music["energy"].sample(ms))
    d[16] = if (drop?.value == 0f) peak else if (drop?.value == 2f) peak*min(1f,age/210f) else 0f
    d[17] = if (drop?.value == 1f) peak else 0f
    d[18] = max(rise, if (drop?.value == 2f) max(0f,1-age/210f) else 0f)
    d[19] = music["melody"].sample(ms)
    return VoidFrame(d,ms,music,music["rim"].sample(ms),music["blocks"].sample(ms)*d[8])
}
