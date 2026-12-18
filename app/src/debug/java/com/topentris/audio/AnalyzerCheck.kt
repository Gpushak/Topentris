package com.topentris.audio

import android.app.Instrumentation
import android.os.Bundle
import android.util.Log
import java.io.File
import kotlinx.coroutines.runBlocking

/** Debug only. Decode the packaged audio, without ever reading the bundled scenario. */
class AnalyzerCheck : Instrumentation() {
    private var filter: String? = null
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        filter = arguments?.getString("track")
        start()
    }

    override fun onStart() {
        val folder = File(targetContext.filesDir, "parity").apply { mkdirs() }
        val choices = listOf("ultrakill", "techno", "prikol/MetalOst", "music").flatMap { dir ->
            targetContext.assets.list(dir).orEmpty()
                .filter { it.substringAfterLast('.').lowercase() in setOf("mp3", "flac", "ogg") }
                .map { "$dir/$it" }
        }
        val result = Bundle()
        try {
            for (path in choices.filter { filter == null || it.contains(filter!!) }) {
                val file = File(folder, path.substringAfterLast('/'))
                targetContext.assets.open(path).use { src -> file.outputStream().use { src.copyTo(it) } }
                val start = System.currentTimeMillis()
                try {
                    runBlocking {
                        var last = -1
                        MobileAnalyzer.analyze(targetContext,file) {
                            if (it/20 != last) { last = it/20; Log.i("AnalyzerCheck", "$path $it%") }
                        }
                    }
                } finally { file.delete() }
                result.putLong(path,System.currentTimeMillis()-start)
            }
            finish(-1,result)
        } catch (e: Throwable) {
            Log.e("AnalyzerCheck","Failure",e)
            result.putString("error",e.toString())
            finish(0,result)
        }
    }
}
