package com.topentris.ui

import android.media.MediaPlayer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.topentris.audio.*
import com.topentris.game.MusicSet
import com.topentris.game.Settings
import kotlinx.coroutines.*
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryScreen(store: PackStore, settings: Settings, back: () -> Unit,
                           select: (String, MusicSet?) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = LocalVisuals.current
    val scope = rememberCoroutineScope()
    var help by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(emptyList<Pack>()) }
    var draft by remember { mutableStateOf<Pack?>(null) }
    var exporting by remember { mutableStateOf<Pack?>(null) }
    var removing by remember { mutableStateOf<Pack?>(null) }
    var discard by remember { mutableStateOf(false) }
    var task by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf("") }
    var progress by remember { mutableIntStateOf(-1) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var preview by remember { mutableStateOf("") }
    fun stop() {
        player?.release()
        player=null
        preview=""
    }
    DisposableEffect(Unit) { onDispose { stop() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { stop() }
    fun listen(file: File) {
        val same = preview==file.path
        stop()
        if (same) return
        runCatching {
            val p=MediaPlayer()
            player=p
            preview=file.path
            p.setOnPreparedListener {
                if (it===player) {
                    val volume=settings.musicVolume/100f
                    it.setVolume(volume,volume)
                    it.start()
                }
            }
            p.setOnCompletionListener { if (it===player) stop() }
            p.setOnErrorListener { mp,_,_ ->
                if (mp===player) { stop(); message="Не удалось воспроизвести запись" }
                true
            }
            p.setDataSource(file.path)
            p.prepareAsync()
        }.onFailure { stop(); message="Не удалось открыть запись" }
    }

    suspend fun refresh() { saved=withContext(Dispatchers.IO) { store.list() } }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { store.cleanAbandonedDrafts() }
        refresh()
    }
    fun work(label:String, action:suspend () -> Unit) {
        if (task!=null) return
        stop()
        message=label
        task=scope.launch(start=CoroutineStart.LAZY) {
            try { action() }
            catch (e: CancellationException) { message="Операция отменена"; throw e }
            catch (e: Exception) { message=e.message ?: "Не удалось выполнить операцию" }
            finally { progress=-1; task=null }
        }
        task?.start()
    }
    fun leave() {
        if (task!=null) return
        stop()
        if (draft!=null) discard=true else back()
    }
    BackHandler { leave() }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) work("Добавление треков…") {
            for ((i,uri) in uris.withIndex()) {
                val current=draft ?: break
                message="Добавление · ${i+1} / ${uris.size}"
                draft=withContext(Dispatchers.IO) { store.add(current,uri) }
            }
            message="Добавлено · ${uris.size}"
        }
    }
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri!=null) work("Чтение набора…") {
            draft=withContext(Dispatchers.IO) { store.importPack(uri) }
            message="Проверьте набор и сохраните его"
        }
    }
    val exporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val pack=exporting
        if (uri!=null && pack!=null) work("Экспорт…") {
            withContext(Dispatchers.IO) { store.export(pack,uri) }
            message="Набор экспортирован"
        }
    }
    fun duplicate(folder: String, title: String) = work("Копирование записей и сценариев…") {
        draft=withContext(Dispatchers.IO) { store.duplicateAssets(folder,title) }
        message="Копия · оригинал останется без изменений"
    }
    fun analyze(pack: Pack, names: List<String>) = work("Подготовка…") {
        for ((i,name) in names.withIndex()) {
            progress=0
            message="Анализ · ${i+1} / ${names.size} · $name"
            withContext(Dispatchers.Default) {
                MobileAnalyzer.analyze(context, File(pack.dir,name)) { progress=it }
            }
        }
        message="Анализ завершён · ${names.size}"
    }
    val pack=draft
    val enabled=task==null
    @Composable fun action(title:String, allowed:Boolean=true, click:()->Unit) {
        TextButton(enabled=enabled && allowed,onClick=click) {
            Text(title,color=colors.text.copy(alpha=if (allowed && enabled) 1f else .4f))
        }
    }
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal=16.dp,vertical=10.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            action("‹ Назад") { leave() }
            Text(if(pack==null) "Музыкальная библиотека" else "Редактор набора",
                color=colors.text,fontFamily=if(colors.simple) colors.displayFont else null,
                fontWeight=FontWeight.Bold,fontSize=18.sp,modifier=Modifier.weight(1f))
            IconButton(onClick={help=true}) {
                Text("?", Modifier.clearAndSetSemantics { contentDescription = "Справка по наборам" },
                    color=colors.text,fontSize=22.sp)
            }
        }
        if (help) AlertDialog(
            onDismissRequest={ help=false },
            title={ Text("Как работать с наборами") },
            text={
                LazyColumn(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    item { Text("1. Создание",fontWeight=FontWeight.Bold)
                        Text("Выберите «Создать набор», введите название и нажмите «＋ Треки». Чтобы изменить встроенный набор, сначала создайте его копию.") }
                    item { Text("2. Порядок и звук",fontWeight=FontWeight.Bold)
                        Text("Прослушайте треки, переместите их стрелками или уберите крестиком. Отключите случайный порядок, чтобы играть по списку.") }
                    item { Text("3. Digital Void",fontWeight=FontWeight.Bold)
                        Text("Для реакции на музыку запустите «Анализ» у трека или «Анализировать всё». Галочка означает, что сценарий уже есть. Повторный анализ в игре заменит его, включая правки Studio. Можно сохранить набор и без анализа.") }
                    item { Text("4. Сохранение и выбор",fontWeight=FontWeight.Bold)
                        Text("Нажмите «Сохранить набор», затем его название в библиотеке. Галочка рядом с названием отмечает активный набор.") }
                    item { Text("5. Перенос и резервная копия",fontWeight=FontWeight.Bold)
                        Text("«Экспорт» создаёт ZIP с музыкой и сценариями. Откройте его в Digital Void Studio на ПК или через «Импорт ZIP» в игре. Проверьте название и сохраните копию. Обычный ZIP с музыкой не подходит. Перед удалением сохраните архив.") }
                    item { Text("До 200 треков, 512 МиБ на трек и 2 ГиБ на набор. Для анализа выбирайте записи от 1 секунды до 60 минут.") }
                }
            },
            confirmButton={ TextButton(onClick={help=false}) { Text("Понятно") } })

        if (message.isNotEmpty()) Text(message,color=colors.text,maxLines=3)
        if (!enabled) {
            if(progress<0) LinearProgressIndicator(Modifier.fillMaxWidth())
            else {
                LinearProgressIndicator(progress={progress/100f},modifier=Modifier.fillMaxWidth())
                TextButton(onClick={ task?.cancel() }) { Text("Отменить анализ",color=colors.text) }
            }
        }
        if (pack==null) {
            FlowRow {
                action("＋ Создать набор") { work("") { draft=store.draft() } }
                action("Импорт ZIP") { importer.launch(arrayOf("application/zip","application/x-zip-compressed","application/octet-stream")) }
            }
            LazyColumn(Modifier.weight(1f).then(if(colors.simple) Modifier.monolithPanel().padding(8.dp) else Modifier),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                item { Text("Мои наборы",color=colors.muted) }
                if(saved.isEmpty()) item {
                    Text("Добавьте музыку с устройства или откройте ZIP из Topentris.",color=colors.text)
                }
                items(saved,key={it.id}) { item ->
                    val active=item.id==settings.customPack
                    Plate((if(active) "✓ " else "")+item.title+" · "+item.songs.size,accent=active) {
                        if(enabled) { select(item.id,null); back() }
                    }
                    FlowRow {
                        action("Изменить") { work("") { draft=withContext(Dispatchers.IO) { store.edit(item) } } }
                        action("Экспорт") { exporting=item; exporter.launch(item.title+".zip") }
                        action("Удалить") { removing=item }
                    }
                }
                item { Text("Встроенные",color=colors.muted) }
                items(MusicSet.entries.toList()) { set ->
                    val active=settings.customPack.isEmpty() && settings.musicSet==set
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Plate((if(active) "✓ " else "")+set.title,modifier=Modifier.weight(1f),accent=active) {
                            if(enabled) { select("",set); back() }
                        }
                        action("Копия") {
                            val folder = when(set) {
                                MusicSet.TECHNO -> "techno"
                                MusicSet.CLASSIC -> "music"
                                MusicSet.ULTRAKILL -> "ultrakill"
                            }
                            duplicate(folder,set.title)
                        }
                    }
                }
                item {
                    action("Копия Metal · режим приколов") { duplicate("prikol/MetalOst","Metal") }
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f).voidGlass(panel=true), contentPadding=PaddingValues(if(colors.digital) 8.dp else 0.dp)) {
                item {
                    OutlinedTextField(pack.title,{draft=pack.copy(title=it.take(80))},enabled=enabled,
                        label={Text("Название набора")},singleLine=true,modifier=Modifier.fillMaxWidth(),
                        colors=OutlinedTextFieldDefaults.colors(focusedTextColor=colors.text,unfocusedTextColor=colors.text,
                            focusedLabelColor=colors.text,unfocusedLabelColor=colors.muted,cursorColor=colors.text))
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        if (colors.digital) VoidCapsule("В случайном порядке",pack.shuffle,enabled) { draft=pack.copy(shuffle=it) }
                        else Checkbox(pack.shuffle,{draft=pack.copy(shuffle=it)},enabled=enabled)
                        Text("В случайном порядке",color=colors.text)
                    }
                    FlowRow {
                        action("＋ Треки") { picker.launch(arrayOf("audio/*")) }
                        action("Анализировать всё",pack.songs.isNotEmpty()) { analyze(pack,pack.songs) }
                    }
                    Text("Треков · ${pack.songs.size}   /   Анализ для Digital Void по желанию",color=colors.muted,fontSize=12.sp)
                }
                itemsIndexed(pack.songs,key={_,s->s}) { i,name ->
                    val file=File(pack.dir,name)
                    val ready=File(file.path+".json").exists()
                    Text("${i+1}. $name",color=colors.text,fontWeight=FontWeight.Bold)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
                        action(if(preview==file.path) "Стоп" else "Слушать") { listen(file) }
                        action(if(ready) "✓ Анализ" else "Анализ") { analyze(pack,listOf(name)) }
                        fun move(to:Int) {
                            val songs=pack.songs.toMutableList()
                            songs.add(to,songs.removeAt(i))
                            draft=pack.copy(songs=songs)
                        }
                        Row {
                            IconButton(enabled=enabled && i>0,onClick={move(i-1)}) {
                                Text("↑", Modifier.clearAndSetSemantics { contentDescription = "Поднять трек $name" },
                                    color=colors.text.copy(alpha=if(i>0) 1f else .3f),fontSize=21.sp)
                            }
                            IconButton(enabled=enabled && i<pack.songs.lastIndex,onClick={move(i+1)}) {
                                Text("↓", Modifier.clearAndSetSemantics { contentDescription = "Опустить трек $name" },
                                    color=colors.text.copy(alpha=if(i<pack.songs.lastIndex) 1f else .3f),fontSize=21.sp)
                            }
                            IconButton(enabled=enabled,onClick={stop(); draft=pack.copy(songs=pack.songs-name)}) {
                                Text("×", Modifier.clearAndSetSemantics { contentDescription = "Убрать трек $name из набора" },
                                    color=colors.text,fontSize=21.sp)
                            }
                        }
                    }
                }
            }
            Button(modifier=Modifier.fillMaxWidth(),enabled=enabled && pack.title.isNotBlank() && pack.songs.isNotEmpty(),onClick={
                work("Сохранение…") {
                    val result=pack.copy(title=pack.title.trim())
                    withContext(Dispatchers.IO) { store.save(result) }
                    draft=null
                    refresh()
                    if(settings.customPack==result.id) select(result.id,null)
                    message="Сохранено · ${result.title}. Нажмите на набор для выбора."
                }
            }) { Text("Сохранить набор") }
        }
    }
    if(discard || removing!=null) {
        AlertDialog(onDismissRequest={discard=false;removing=null},
            title={ Text(if(discard) "Закрыть без сохранения?" else "Удалить «${removing?.title}»?") },
            text={Text("Исходные аудиофайлы на устройстве останутся.")},
            dismissButton={ TextButton(onClick={discard=false;removing=null}) { Text("Отмена") }},
            confirmButton={ TextButton(onClick={
                val target=removing
                removing=null
                discard=false
                work("") {
                    if(target!=null) {
                        withContext(Dispatchers.IO) { store.delete(target) }
                        if(settings.customPack==target.id) select("",settings.musicSet)
                        refresh()
                    } else {
                        draft=null
                        withContext(Dispatchers.IO) { pack?.dir?.deleteRecursively() }
                    }
                }
            }) { Text(if(discard) "Закрыть" else "Удалить") } })
    }
}
