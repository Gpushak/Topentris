package com.topentris.audio

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import com.topentris.ui.VoidScore
import com.topentris.ui.voidScoreId
import kotlinx.coroutines.ensureActive
import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.*
import kotlin.coroutines.coroutineContext
import org.json.JSONArray
import org.json.JSONObject

internal data class Pack(val id: String, val title: String, val dir: File, val songs: List<String>, val shuffle: Boolean) {
    fun paths() = songs.map { "packs/${dir.name}/$it" }
    fun manifest() = JSONObject().put("format","Topentris/1").put("title",title)
        .put("version",dir.name).put("songs",JSONArray(songs)).put("shuffle",shuffle)
        .put("scores",JSONArray(songs.map { File(dir,"$it.json").isFile }))
}

internal fun File.audioHash(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().use { input ->
        val buf = ByteArray(65536)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            digest.update(buf,0,n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

internal class PackStore(private val context: Context) {
    private val root = File(context.filesDir,"packs").apply { mkdirs() }
    private fun uuid() = UUID.randomUUID().toString()
    private fun manifest(id: String) = File(root, UUID.fromString(id).toString()+".json")
    fun draft(): Pack {
        val id = uuid()
        val dir = File(root,uuid())
        check(dir.mkdir())
        File(dir,".draft").writeText(id)
        return Pack(id,"",dir,emptyList(),true)
    }

    // A process death can interrupt copying. Never collect an active manifest's directory.
    fun cleanAbandonedDrafts() {
        val cutoff = System.currentTimeMillis()-24*60*60*1000L
        root.listFiles().orEmpty().filter { it.isDirectory }.forEach { folder ->
            val flag = File(folder,".draft")
            if (flag.isFile && flag.lastModified()<cutoff) {
                runCatching {
                    val id = flag.readText()
                    if (!manifest(id).exists() || JSONObject(manifest(id).readText()).getString("version") != folder.name)
                        folder.deleteRecursively()
                }
            }
        }
    }

    fun list() = root.listFiles().orEmpty().filter { it.isFile && it.extension=="json" }
        .mapNotNull { load(it.nameWithoutExtension) }.sortedBy { it.title.lowercase() }

    fun load(id: String): Pack? = runCatching {
        val data = JSONObject(manifest(id).readText())
        val folder = File(root,UUID.fromString(data.getString("version")).toString())
        val songs = names(data)
        require(songs.all { File(folder,it).isFile })
        Pack(id,data.getString("title"),folder,songs,data.getBoolean("shuffle"))
    }.getOrNull()

    private fun names(data: JSONObject): List<String> {
        require(data.getString("format")=="Topentris/1") { "Неизвестный формат набора" }
        val songs = data.getJSONArray("songs")
        require(songs.length() in 1..200)
        val result = List(songs.length()) { songs.getString(it) }
        require(result.distinct().size == result.size && result.all { it == clean(it) })
        return result
    }

    private fun clean(name: String) = name.filter { it >= ' ' && it !in "/\\:" }
        .trim().trimStart('.').take(120).ifBlank { "Track" }.let {
            if (it.endsWith(".json", true) || it.toByteArray().size > 230) "Track-"+it.hashCode() else it
        }

    suspend fun duplicateAssets(folder: String, title: String): Pack {
        val result = draft()
        try {
            val songs = context.assets.list(folder).orEmpty()
                .filter { it.substringAfterLast('.').lowercase() in setOf("mp3","flac","ogg") }.sorted()
            require(songs.isNotEmpty()) { "В этом наборе нет записей" }
            for (name in songs) {
                val path = "$folder/$name"
                context.assets.open(path).use { src ->
                    File(result.dir,name).outputStream().use { copy(src,it,512L shl 20) }
                }
                val score = try {
                    context.assets.open("void/"+voidScoreId(path)+".json")
                } catch (_: FileNotFoundException) { null }
                score?.use { src ->
                    File(result.dir,"$name.json").outputStream().use { copy(src,it,4_000_000L) }
                }
            }
            return result.copy(title="$title · копия",songs=songs)
        } catch (e: Exception) { result.dir.deleteRecursively(); throw e }
    }

    fun edit(old: Pack): Pack {
        val copy = draft().copy(id=old.id,title=old.title,songs=old.songs,shuffle=old.shuffle)
        try {
            old.dir.listFiles().orEmpty().filter { it.name != ".draft" }.forEach {
                val target = File(copy.dir,it.name)
                runCatching { Files.createLink(target.toPath(),it.toPath()) }.getOrElse { _ -> it.copyTo(target) }
            }
            return copy
        } catch (e: Exception) { copy.dir.deleteRecursively(); throw e }
    }

    fun save(pack: Pack) {
        require(pack.title.isNotBlank() && pack.title.length <= 80)
        names(pack.manifest())
        require(pack.songs.sumOf { File(pack.dir,it).length()+File(pack.dir,"$it.json").length() } <= (2L shl 30)) {
            "Набор превышает 2 ГБ"
        }
        val old = load(pack.id)
        val keep = pack.songs.flatMap { listOf(it,"$it.json") }.toSet()
        pack.dir.listFiles().orEmpty().filter { it.name != ".draft" && it.name !in keep }.forEach { it.delete() }
        val temp = File(root,pack.id+".tmp")
        temp.writeText(pack.manifest().toString())
        Files.move(temp.toPath(),manifest(pack.id).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        File(pack.dir,".draft").delete()
        if (old != null && old.dir != pack.dir) old.dir.deleteRecursively()
    }

    fun delete(pack: Pack) {
        check(manifest(pack.id).delete())
        pack.dir.deleteRecursively()
    }

    private suspend fun copy(input: InputStream, out: OutputStream, limit: Long): Long {
        val buf = ByteArray(65536)
        var size = 0L
        while (true) {
            coroutineContext.ensureActive()
            val n = input.read(buf)
            if (n < 0) return size
            size += n
            require(size <= limit) { "Превышен размер файла или набора" }
            out.write(buf,0,n)
        }
    }

    private fun checkAudio(file: File) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            require((0 until extractor.trackCount).any {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true
            })
        } catch (e: Exception) { throw IOException("Не удалось прочитать аудио «${file.name}»",e) }
        finally { extractor.release() }
    }

    suspend fun add(pack: Pack, uri: Uri): Pack {
        require(pack.songs.size < 200) { "В наборе уже 200 треков" }
        val resolver = context.contentResolver
        val title = resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "Track"
        var name = clean(title)
        var i = 2
        while (File(pack.dir,name).exists()) name = clean("${i++} - $title")
        val target = File(pack.dir,name)
        try {
            requireNotNull(resolver.openInputStream(uri)).use { src ->
                target.outputStream().use { copy(src,it,512L shl 20) }
            }
            checkAudio(target)
        } catch (e: Exception) { target.delete(); throw e }
        return pack.copy(songs=pack.songs+name)
    }

    suspend fun export(pack: Pack, uri: Uri) {
        ZipOutputStream(requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).buffered()).use { zip ->
            zip.setLevel(0)
            zip.putNextEntry(ZipEntry("pack.json"))
            zip.write(pack.manifest().toString().toByteArray())
            zip.closeEntry()
            var left = 2L shl 30
            pack.songs.forEachIndexed { i, name ->
                for (suffix in listOf("",".json")) {
                    val file = File(pack.dir,name+suffix)
                    if (suffix.isNotEmpty() && !file.exists()) continue
                    zip.putNextEntry(ZipEntry("tracks/$i$suffix"))
                    left -= file.inputStream().use { copy(it,zip,left) }
                    zip.closeEntry()
                }
            }
        }
    }

    suspend fun importPack(uri: Uri): Pack {
        val pack = draft()
        try {
            ZipInputStream(requireNotNull(context.contentResolver.openInputStream(uri)).buffered()).use { zip ->
                fun entry(name: String) {
                    require(zip.nextEntry?.name == name) { "Ожидался набор Topentris ZIP · $name" }
                }
                entry("pack.json")
                val bytes = ByteArrayOutputStream()
                copy(zip,bytes,128*1024L)
                val data = JSONObject(bytes.toString("UTF-8"))
                val songs = names(data)
                var left = 2L shl 30
                songs.forEachIndexed { i, name ->
                    entry("tracks/$i")
                    val file = File(pack.dir,name)
                    left -= file.outputStream().use { copy(zip,it,minOf(left,512L shl 20)) }
                    checkAudio(file)
                    if (data.getJSONArray("scores").getBoolean(i)) {
                        entry("tracks/$i.json")
                        val score = File(pack.dir,"$name.json")
                        left -= score.outputStream().use { copy(zip,it,minOf(left,4_000_000L)) }
                        VoidScore.read(score.readText(),name,file.audioHash())
                    }
                }
                require(zip.nextEntry == null)
                return pack.copy(title=data.getString("title").take(80),songs=songs,shuffle=data.getBoolean("shuffle"))
            }
        } catch (e: Exception) { pack.dir.deleteRecursively(); throw e }
    }
}
