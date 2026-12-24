import java.util.Properties
import java.security.MessageDigest
import javax.inject.Inject
import org.gradle.api.file.FileSystemOperations
import org.gradle.process.ExecOperations

plugins {
    id("com.chaquo.python") version "16.1.0"
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    sourceSets["main"].jniLibs.srcDir(rootProject.file("build/dv/jni"))
    namespace = "com.topentris"
    compileSdk = 34

    defaultConfig {
        ndk { abiFilters += listOf("arm64-v8a", "x86_64", "armeabi-v7a", "x86") }
        applicationId = "com.topentris"
        manifestPlaceholders["appLabel"] = "@string/app_name"
        minSdk = 26
        targetSdk = 34
        versionCode = 12
        versionName = "2.2.1"
    }

    buildTypes {
        debug {
            if (providers.gradleProperty("voidPreview").isPresent) {
                applicationIdSuffix = ".preview"
                manifestPlaceholders["appLabel"] = "Digital Void Preview"
            }
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        noCompress += listOf("flac", "ogg", "mp3", "mp4")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

val analyzerPython = rootProject.file("build/dv/py310/Scripts/python.exe")
val buildDecoder by tasks.registering(Exec::class) {
    workingDir(rootProject.projectDir)
    inputs.files(rootProject.file("studio/build_decoder.py"), rootProject.file("studio/decoder.c"))
    outputs.dir(rootProject.file("build/dv/jni"))
    commandLine(if (analyzerPython.isFile) analyzerPython.absolutePath else "python",
        "studio/build_decoder.py", "arm64-v8a", "x86_64", "armeabi-v7a", "x86")
}
tasks.named("preBuild") { dependsOn(buildDecoder) }

val syncAnalyzer by tasks.registering(Sync::class) {
    from(rootProject.file("studio")) { include("analyze.py", "direction.py", "hybrid.py", "portable.py", "pcm.py") }
    into(layout.buildDirectory.dir("generated/analyzer"))
}

chaquopy {
    defaultConfig {
        version = "3.10"
        if (analyzerPython.isFile) buildPython(analyzerPython.absolutePath)
        pip {
            install("numpy==1.26.2")
            install("miniaudio==1.59")
        }
    }
    sourceSets.getByName("main") {
        srcDir(layout.buildDirectory.dir("generated/analyzer").get().asFile)
    }
}
tasks.matching { it.name.contains("Python") }.configureEach { dependsOn(syncAnalyzer) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
}

val localSettings = Properties().apply {
    providers.fileContents(rootProject.layout.projectDirectory.file("local.properties"))
        .asText.orNull?.reader()?.use { load(it) }
}
val configuredEncoder = providers.gradleProperty("ffmpegExecutable").orNull
    ?: providers.environmentVariable("FFMPEG_EXECUTABLE").orNull
    ?: localSettings.getProperty("ffmpegExecutable")
val ffmpeg = configuredEncoder?.takeIf { it.isNotBlank() }
    ?.let { rootProject.file(it).takeIf { file -> file.isFile } }
    ?: providers.environmentVariable("PATH").orNull.orEmpty().split(File.pathSeparator)
        .filter { it.isNotBlank() }
        .asSequence()
        .flatMap { dir -> sequenceOf(File(dir, "ffmpeg"), File(dir, "ffmpeg.exe")) }
        .firstOrNull { it.isFile && it.canExecute() }

val stageSoundtrack = tasks.register<StageSoundtrack>("stageSoundtrack") {
    tracks.from(fileTree(rootProject.file("Soundtrek")) { include("**/*.flac") })
    if (ffmpeg != null) encoder.set(ffmpeg)
}

val stagePrikolAssets = tasks.register<StagePrikolAssets>("stagePrikolAssets") {
    assets.from(fileTree(rootProject.file("PrikolFiles")) {
        include("MetalOst/*.mp3", "SFX/*/*.mp3", "VisualMemes/*.gif", "VisualMemes/*.jpg", "VisualMemes/*.mp4")
    })
}

androidComponents.onVariants { variant ->
    variant.sources.assets?.apply {
        addGeneratedSourceDirectory(stageSoundtrack, StageSoundtrack::destination)
        addGeneratedSourceDirectory(stagePrikolAssets, StagePrikolAssets::destination)
    }
}

abstract class StagePrikolAssets : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val assets: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val destination: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun stage() {
        files.sync {
            from(assets)
            into(destination.dir("prikol"))
            includeEmptyDirs = false
        }
    }
}

abstract class StageSoundtrack : DefaultTask() {
    // FFmpeg chooses a random Ogg serial. Preserve the published container IDs
    // and page checksums so unchanged audio keeps its Studio fingerprint.
    private fun stabilizeSerial(file: File) {
        val serial = mapOf(
            "01-hawker-s-song.ogg" to 1514109554L,
            "02-original-version-medley-8-tunes.ogg" to 2530724996L,
            "03-karinka.ogg" to 3449969522L,
            "04-northern-countries-mambo.ogg" to 1198790778L,
            "07-first-division.ogg" to 3438244958L,
            "10-hero-s-competition.ogg" to 2137608059L,
            "11-ode.ogg" to 262013259L
        )[file.name] ?: 0L
        val crcTable = IntArray(256) { index ->
            var value = index shl 24
            repeat(8) { value = (value shl 1) xor if (value < 0) 0x04c11db7 else 0 }
            value
        }
        val data = file.readBytes()
        var page = 0
        while (page < data.size) {
            check(String(data, page, 4, Charsets.US_ASCII) == "OggS")
            val count = data[page+26].toInt() and 255
            var end = page + 27 + count
            repeat(count) { end += data[page+27+it].toInt() and 255 }
            repeat(4) {
                data[page+14+it] = (serial ushr (8*it)).toByte()
                data[page+22+it] = 0
            }
            var crc = 0
            for (i in page until end) {
                crc = (crc shl 8) xor crcTable[((crc ushr 24) xor data[i].toInt()) and 255]
            }
            repeat(4) { data[page+22+it] = (crc ushr (8*it)).toByte() }
            page = end
        }
        file.writeBytes(data)
    }

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val tracks: ConfigurableFileCollection

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val encoder: RegularFileProperty

    @get:OutputDirectory
    abstract val destination: DirectoryProperty

    @get:Inject
    abstract val processes: ExecOperations

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun stage() {
        val originals = tracks.files
        val ffmpeg = encoder.orNull?.asFile
        if (ffmpeg == null && originals.isNotEmpty()) {
            logger.lifecycle("Packaging FLAC soundtrack. Set ffmpegExecutable for a smaller Opus soundtrack.")
        }
        val packaged = if (ffmpeg == null) originals else originals.map { track ->
            val output = temporaryDir.resolve(assetName(track.name, "ogg"))
            processes.exec {
                commandLine(
                    ffmpeg, "-nostdin", "-v", "error", "-xerror", "-y", "-i", track,
                    "-map", "0:a:0", "-map_metadata", "-1", "-c:a", "libopus",
                    "-b:a", "160k", "-vbr", "on", "-application", "audio", output,
                )
            }.assertNormalExitValue()
            stabilizeSerial(output)
            output
        }
        files.sync {
            from(packaged)
            if (ffmpeg == null) rename { assetName(it, "flac") }
            into(destination.dir("music"))
        }
        val output = destination.get().asFile
        output.resolve("classic-profiles.txt").writeText(
            output.resolve("music").listFiles().orEmpty().sortedBy { it.name }.joinToString("\n") {
                val digest = MessageDigest.getInstance("SHA-256")
                it.inputStream().buffered().use { input ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val length = input.read(buffer)
                        if (length < 0) break
                        digest.update(buffer, 0, length)
                    }
                }
                digest.digest().joinToString("") { byte -> "%02x".format(byte) } + " music"
            }
        )
    }

    private fun assetName(filename: String, extension: String): String {
        val slug = filename.substringBeforeLast('.').lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
        return "$slug.$extension"
    }
}
