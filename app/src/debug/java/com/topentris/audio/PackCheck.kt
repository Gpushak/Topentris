package com.topentris.audio

import android.app.Instrumentation
import android.net.Uri
import android.os.Bundle
import java.io.File
import kotlinx.coroutines.runBlocking

/** Debug-only interoperability check. The input and output are private test files. */
class PackCheck : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val result = Bundle()
        try {
            val store = PackStore(targetContext)
            fun uri(name: String) = Uri.fromFile(File(targetContext.filesDir, name))
            runBlocking {
                val draft = store.importPack(uri("studio-test.zip"))
                try {
                    store.export(draft, uri("android-test.zip"))
                    result.putString("manifest", draft.manifest().toString())
                } finally { draft.dir.deleteRecursively() }
            }
            finish(-1, result)
        } catch (e: Exception) {
            result.putString("error", e.toString())
            finish(0, result)
        }
    }
}
