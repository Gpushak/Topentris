package com.topentris.audio

import android.media.*
import com.topentris.ui.VoidScore
import kotlinx.coroutines.ensureActive
import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class ProgressBridge(private val job: Job, private val progress: (Int) -> Unit) {
    fun update(value: Int): Boolean {
        if (job.isActive) progress(value)
        return job.isActive
    }
}

internal object MobileAnalyzer {
    private val lock = Mutex()

    suspend fun analyze(context: Context, file: File, progress: (Int) -> Unit) = lock.withLock {
        val hash = file.audioHash()
        val profile = listOf("audio-profiles.txt", "classic-profiles.txt").firstNotNullOfOrNull { asset ->
            context.assets.open(asset).bufferedReader().useLines { lines ->
                lines.firstOrNull { it.startsWith("$hash ") }?.substringAfter(' ')
            }
        } ?: "mixed"
        if (!Python.isStarted()) Python.start(AndroidPlatform(context.applicationContext))
        val bridge = ProgressBridge(coroutineContext[Job]!!, progress)
        val scratch = File.createTempFile("analyzer", ".pcm", context.cacheDir)
        try {
            val opus = file.inputStream().use { input ->
                val header = ByteArray(36)
                input.read(header) == 36 && String(header, 28, 8, Charsets.US_ASCII) == "OpusHead"
            }
            val native = !opus && file.extension.lowercase() !in setOf("mp3", "wav", "flac")
            val rate = if (native) DataOutputStream(scratch.outputStream().buffered(65536)).use {
                decode(file, it, progress)
            } else 0
            val module = Python.getInstance().getModule("portable")
            val text = module.callAttr("run", file.path, profile, bridge,
                if (native) scratch.path else null, rate).toString()
            coroutineContext.ensureActive()
            progress(97)
            require(text.toByteArray().size <= 3900000) { "Сценарий слишком большой" }
            VoidScore.read(text,file.name,hash)
            coroutineContext.ensureActive()
            val tmp = File.createTempFile("analysis", ".tmp", file.parentFile)
            try {
                tmp.writeText(text)
                Files.move(tmp.toPath(),File(file.path+".json").toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            } finally { tmp.delete() }
            progress(100)
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            throw e
        } finally { scratch.delete() }
    }

    private suspend fun decode(file: File, out: DataOutputStream, progress: (Int) -> Unit): Int {
        val extractor = MediaExtractor()
        var outputRate = 0
        var duration = 0
        try {
            extractor.setDataSource(file.path)
            val index = (0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true
            }
            extractor.selectTrack(index)
            val format = extractor.getTrackFormat(index)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val length = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION)/1000 else 0L
            require(length in 0..3600000) { "Для анализа выберите запись до 60 минут" }
            val codec = MediaCodec.createDecoderByType(mime)
            try {
                codec.configure(format,null,null,0)
                codec.start()
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                var floating = false
                outputRate = rate
                var samples = 0L
                var idle = 0
                while (true) {
                    coroutineContext.ensureActive()
                    if (!inputDone) {
                        val i = codec.dequeueInputBuffer(0)
                        if (i >= 0) {
                            val buffer = codec.getInputBuffer(i)!!
                            buffer.clear()
                            val size = extractor.readSampleData(buffer,0)
                            inputDone = size < 0
                            if (inputDone) codec.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            else {
                                codec.queueInputBuffer(i,0,size,extractor.sampleTime,0)
                                extractor.advance()
                            }
                        }
                    }
                    val i = codec.dequeueOutputBuffer(info,if (inputDone) 5000 else 1000)
                    if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val pcm = codec.outputFormat
                        channels = pcm.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        rate = pcm.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        outputRate = rate
                        floating = pcm.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            pcm.getInteger(MediaFormat.KEY_PCM_ENCODING)==AudioFormat.ENCODING_PCM_FLOAT
                    }
                    if (i < 0) {
                        check(++idle < 3000) { "Декодер не отвечает" }
                        continue
                    }
                    idle = 0
                    if (info.size > 0) {
                        val buffer = codec.getOutputBuffer(i)!!.order(ByteOrder.nativeOrder())
                        buffer.limit(info.offset+info.size)
                        buffer.position(info.offset)
                        require(channels in 1..32)
                        while (buffer.remaining() >= channels*(if (floating) 4 else 2)) {
                            var sum = 0f
                            repeat(channels) { sum += if (floating) buffer.float else buffer.short/32768f }
                            out.writeInt(Integer.reverseBytes((sum/channels).toRawBits()))
                            samples++
                        }
                        duration = (samples*1000/rate).toInt()
                        require(duration<=3600000)
                        if (length>0) progress((duration*22L/length).toInt().coerceAtMost(90))
                    }
                    codec.releaseOutputBuffer(i,false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            } finally { codec.release() }

        } finally { extractor.release() }
        return outputRate
    }
}
