package com.jurisgames.toma.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.model.ProjectFile
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Accent = Color(0xFFFF7A45)
private val ClipColor = Color(0xFF3A4F7A)
private val TextColor = Color(0xFF7A5A3A)
private val SoundColor = Color(0xFF3A7A5A)
val COLORS = listOf(0xFFFFFF, 0x000000, 0xFFD60A, 0xFF453A, 0x32D74B, 0x0A84FF, 0xBF5AF2, 0xFF9F0A)

@Composable
fun AppTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, secondary = Accent)) { Surface(Modifier.fillMaxSize()) { content() } }

/** time on the video as m:ss.t */
fun clock(ms: Long): String {
    val t = ms / 100
    return "%d:%02d.%d".format(t / 600, (t / 10) % 60, t % 10)
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun TomaApp(host: Host, editor: Editor, projects: Projects? = null) {
    val scope = rememberCoroutineScope()
    val store = projects ?: remember { Projects(host.appFiles) }
    var showList by remember { mutableStateOf(false) }
    val p = editor.project
    var playing by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf<ImageBitmap?>(null) }
    var exporting by remember { mutableStateOf<Double?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    var exportJob by remember { mutableStateOf(0) }
    var failed by remember { mutableStateOf<Pair<ExportErrors.Why, String>?>(null) }
    var details by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var frameDialog by remember { mutableStateOf(false) }
    var exportSize by remember { mutableStateOf(1080) }
    var exportAsk by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    androidx.compose.runtime.SideEffect { editor.exporting = exporting != null; editor.names = host::name }

    fun stop() { host.player.stop(); playing = false }
    fun play() {
        if (p.clips.isEmpty()) return
        if (editor.playhead >= p.length() - 100) editor.playhead = 0
        playing = true
        host.player.play(p, editor.playhead, onFrame = { img, ms -> if (img != null) shown = img; editor.playhead = ms }, onEnd = { playing = false })
    }
    editor.togglePlay = { if (playing) stop() else play() }
    // the still frame under the playhead (text included), redrawn shortly after anything changes
    LaunchedEffect(p, editor.playhead, playing) {
        if (playing) return@LaunchedEffect
        delay(120)
        val img = if (p.clips.isEmpty()) null else withContext(Dispatchers.IO) { host.frame(p, editor.playhead, PREVIEW) }
        shown = img
    }

    fun probeAll(q: Project) = scope.launch(Dispatchers.IO) { (q.clips.map { it.source } + q.sounds.map { it.source }).distinct().forEach { s -> host.probe(s)?.let { editor.media[s] = it } } }
    // every project is kept in the list: New and Open never lose the one being edited (U-M1/U-M2)
    val newProject = { stop(); showList = false; editor.load(store.startNew()) }
    val openListed = { f: File -> stop(); showList = false; store.open(f)?.let { q -> editor.load(q); probeAll(q) } ?: run { message = tr("That file isn't a Toma project.") }; Unit }
    val openProject = { stop(); host.pickProject { f -> f?.let { path ->
        runCatching { File(path).also { require(it.length() <= ProjectFile.MAX_BYTES) }.let { ProjectFile.readChecked(it.readText()) } }.onSuccess { r ->
            showList = false
            val q = store.add(r.project) // a file handed over becomes a new project of the list
            editor.load(q)
            if (r.leftOut > 0) message = tr("Left out of this project (not files on this device):") + " ${r.leftOut}"
            probeAll(q)
        }.onFailure { message = tr("That file isn't a Toma project.") }
    } } }
    val saveCopy = {
        stop()
        host.saveCopy("toma-${java.text.SimpleDateFormat("yyyy-MM-dd-HHmm").format(java.util.Date())}.toma", ProjectFile.write(p)) { ok ->
            if (ok == true) message = tr(SAVED_COPY)
            else if (ok == false) message = tr("It couldn't be saved there. Try another folder.")
        }
    }
    val exportVideo = {
        stop(); exportAsk = false
        // APP-RULES 220: the saved name is a noun and the date ("Video 2026-11-24.mp4"), not "toma-video.mp4" every time
        host.pickExport("Video ${java.time.LocalDate.now()}.mp4") { out -> out ?: return@pickExport
            exporting = 0.0
            val me = ++exportJob
            // 720p: the same video with a long side of 1280 (texts are sized by the frame, so they scale with it)
            val q = if (exportSize == 720) p.scaledTo(1280) else p
            host.export(q, out, high = true, progress = { if (me == exportJob) exporting = it }) { err ->
                if (me != exportJob) return@export // cancelled: the person already has the editor back
                exporting = null
                if (err == null) { done = out; AppInfo.lastExportError = "" }
                else ExportErrors.why(err).let { w -> AppInfo.lastExportError = w.key; failed = w to err.takeLast(600) }
            }
        }
    }
    val cancelExport = { exportJob++; host.cancelExport(); exporting = null }
    fun addPicked(paths: List<String>, sounds: Boolean) {
        if (paths.isEmpty()) return
        adding = true
        scope.launch {
            val read = withContext(Dispatchers.IO) { paths.map { it to host.probe(it) } }
            adding = false
            val ok = read.mapNotNull { it.second }
            if (sounds) editor.addSounds(ok) else editor.addMedia(ok)
            val bad = read.filter { it.second == null }.map { host.name(it.first) }
            if (bad.isNotEmpty()) message = tr("This device can't read these, so they weren't added:") + "\n" + bad.joinToString("\n")
        }
    }
    // APP-RULES 285: picked while Android recreated the app (the editor itself is saved on disk)
    LaunchedEffect(Incoming.media.size) { addPicked(Incoming.take(Incoming.media), sounds = false) }
    LaunchedEffect(Incoming.sounds.size) { addPicked(Incoming.take(Incoming.sounds), sounds = true) }
    val addMedia = { stop(); host.pickMedia { addPicked(it, sounds = false) } }
    val addSounds = { stop(); host.pickSounds { addPicked(it, sounds = true) } }
    /** a button that needs a clip says so instead of doing nothing (U-M15, APP-RULES 212) */
    fun needsClip(go: () -> Unit) { if (p.clips.isEmpty()) message = tr("Add a video or photo first.") else go() }
    val ratios: @Composable () -> Unit = {
        Project.RATIOS.forEach { (name, wh) ->
            FilterChip(selected = p.width == wh.first && p.height == wh.second, onClick = { editor.change { it.copy(width = wh.first, height = wh.second) } }, label = { Text(name) })
        }
    }
    // "Send feedback" in the main bar, like every Juris Games app (feedback_test.mjs looks for its tag)
    val feedbackButton: @Composable () -> Unit = {
        TextButton(onClick = { stop(); feedback = true }, modifier = Modifier.testTag("feedbackMenu")) { Text(tr("Send feedback")) }
    }
    val exportButton: @Composable () -> Unit = {
        Button(onClick = { needsClip { stop(); exportAsk = true } }, enabled = exporting == null, modifier = Modifier.testTag("export")) { Text(tr("Export video")) }
    }
    val preview: @Composable (Modifier) -> Unit = { m ->
        Box(m.testTag("previewArea"), contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(p.width.toFloat() / p.height).testTag("preview").background(Color(0xFF000000 or p.background.toLong())).border(1.dp, Color(0x33FFFFFF)),
                contentAlignment = Alignment.Center) {
                val surface = host.surfaceView
                if (surface != null && p.clips.isNotEmpty()) {
                    surface(Modifier.fillMaxSize())
                    val over = remember(p, editor.playhead / 100) { host.textOver(p, editor.playhead, PREVIEW) }
                    over?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                } else shown?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                (editor.pick as? Pick.TextAt)?.let { k ->
                    // over the video (a phone's video view is not Compose): the finger places the picked text, a drag moves it
                    fun place(x: Float, y: Float, w: Int, h: Int, merge: Boolean) =
                        editor.setText(k.i, merge) { it.copy(x = (x / w).toDouble().coerceIn(0.0, 1.0), y = (y / h).toDouble().coerceIn(0.0, 1.0)) }
                    Box(Modifier.matchParentSize().testTag("placeText")
                        .pointerInput(k.i) { detectTapGestures { o -> place(o.x, o.y, size.width, size.height, false); editor.endDrag() } }
                        .pointerInput(k.i) {
                            var at = androidx.compose.ui.geometry.Offset.Zero
                            detectDragGestures(onDragStart = { o -> at = o; place(o.x, o.y, size.width, size.height, true) },
                                onDragEnd = editor::endDrag, onDragCancel = editor::endDrag) { ch, d -> ch.consume(); at += d; place(at.x, at.y, size.width, size.height, true) }
                        })
                }
                if (p.clips.isEmpty()) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                    Text(tr("Add videos or photos to start"), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = addMedia) { Text(tr("+ Video or photo")) }
                }
            }
        }
    }
    val controls: @Composable () -> Unit = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Button(onClick = { if (playing) stop() else play() }, enabled = p.clips.isNotEmpty(), contentPadding = Tight) { Text(if (playing) tr("Pause") else tr("Play")) }
            val frameMs = 1000L / p.fps
            TextButton(onClick = { stop(); editor.playhead = (editor.playhead - frameMs).coerceAtLeast(0) }, enabled = p.clips.isNotEmpty(), contentPadding = Tight,
                modifier = Modifier.semantics { contentDescription = tr("Back one frame") }) { Text("‹ 1") }
            Text("${clock(editor.playhead)} / ${clock(p.length())}", fontSize = 15.sp)
            TextButton(onClick = { stop(); editor.playhead = (editor.playhead + frameMs).coerceAtMost(maxOf(0, p.length() - 1)) }, enabled = p.clips.isNotEmpty(), contentPadding = Tight,
                modifier = Modifier.semantics { contentDescription = tr("Forward one frame") }) { Text("1 ›") }
            OutlinedButton(onClick = { needsClip { stop(); editor.split() } }, contentPadding = Tight) { Text(tr("Split here")) }
            // zoom: smaller / bigger (U-M18's alternative to a pinch); here, so the timeline needs no row of its own
            TextButton(onClick = { editor.zoomOut() }, enabled = editor.zoom > 0.011f, contentPadding = Tight,
                modifier = Modifier.testTag("zoomOut").semantics { contentDescription = tr("Zoom out") }) { Text("−") }
            TextButton(onClick = { editor.zoomIn() }, enabled = editor.zoom < 0.39f, contentPadding = Tight,
                modifier = Modifier.testTag("zoomIn").semantics { contentDescription = tr("Zoom in") }) { Text("+") }
            deleteLabel(editor.pick)?.let { label -> OutlinedButton(onClick = { stop(); editor.deletePicked() }, contentPadding = Tight, modifier = Modifier.testTag("delete")) { Text(label) } }
        }
    }
    val addRow: @Composable () -> Unit = {
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = addMedia, enabled = !adding, contentPadding = Tight, modifier = Modifier.testTag("addMedia")) { Text(if (adding) tr("Adding...") else tr("+ Video or photo")) }
            OutlinedButton(onClick = { needsClip { stop(); editor.addText() } }, contentPadding = Tight, modifier = Modifier.testTag("addText")) { Text(tr("+ Text")) }
            OutlinedButton(onClick = { needsClip { addSounds() } }, enabled = !adding, contentPadding = Tight, modifier = Modifier.testTag("addSound")) { Text(tr("+ Music or sound")) }
        }
    }
    val menuButton: @Composable () -> Unit = {
        // the phone's less used actions, so the video gets the room (U-M7)
        Box {
            TextButton(onClick = { stop(); menu = true }, modifier = Modifier.testTag("menu").semantics { contentDescription = tr("More") }) { Text("⋮", fontSize = 20.sp) }
            androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                androidx.compose.material3.DropdownMenuItem(text = { Text(tr("My videos")) }, onClick = { menu = false; showList = true }, modifier = Modifier.testTag("myVideos"))
                androidx.compose.material3.DropdownMenuItem(text = { Text(tr("Frame shape and background")) }, onClick = { menu = false; frameDialog = true }, modifier = Modifier.testTag("frameMenu"))
                androidx.compose.material3.DropdownMenuItem(text = { Text(tr("Send feedback")) }, onClick = { menu = false; feedback = true }, modifier = Modifier.testTag("feedbackMenu"))
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val panelMax = maxHeight * 0.24f // the picked thing's panel on a phone: the video keeps the room (rule 211)
        if (maxWidth >= 900.dp) {
            // wide (a computer): preview and the picked thing's panel side by side, the timeline under both
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Toma", style = MaterialTheme.typography.titleLarge, color = Accent)
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { stop(); showList = true }, modifier = Modifier.testTag("myVideos")) { Text(tr("My videos")) }
                    TextButton(onClick = editor::undo, enabled = editor.canUndo) { Text(tr("Undo")) }
                    TextButton(onClick = editor::redo, enabled = editor.canRedo) { Text(tr("Redo")) }
                    feedbackButton()
                    Spacer(Modifier.weight(1f))
                    ratios()
                    Spacer(Modifier.width(8.dp))
                    exportButton()
                }
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Column(Modifier.weight(1f).fillMaxHeight().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        preview(Modifier.weight(1f).fillMaxWidth())
                        controls()
                    }
                    Column(Modifier.width(320.dp).fillMaxHeight().background(Color(0xFF1C1C1E)).verticalScroll(rememberScrollState()).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Inspector(editor, keys = true)
                    }
                }
                addRow()
                Timeline(host, editor, onSeek = { stop(); editor.playhead = it })
            }
        } else {
            // narrow (a phone): one column. The video gets the room (U-M7, APP-RULES 211): the less used actions are in the
            // ⋮ menu, and the picked thing's panel takes the add buttons' place only while something is picked
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = editor::undo, enabled = editor.canUndo, contentPadding = Tight) { Text(tr("Undo")) }
                    TextButton(onClick = editor::redo, enabled = editor.canRedo, contentPadding = Tight) { Text(tr("Redo")) }
                    Spacer(Modifier.weight(1f))
                    menuButton()
                    Button(onClick = { needsClip { stop(); exportAsk = true } }, enabled = exporting == null, contentPadding = Tight, modifier = Modifier.testTag("export")) { Text(tr("Export")) }
                }
                Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    preview(Modifier.weight(1f).fillMaxWidth())
                    controls()
                }
                if (editor.pick == null) addRow()
                Timeline(host, editor, phone = true, onSeek = { stop(); editor.playhead = it })
                if (editor.pick != null) Column(Modifier.fillMaxWidth().heightIn(max = panelMax).background(Color(0xFF1C1C1E)).verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp).testTag("panel"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { editor.pick = null }, modifier = Modifier.align(Alignment.End).testTag("panelDone")) { Text(tr("Done")) }
                    Inspector(editor, keys = false)
                }
            }
        }
    }

    exporting?.let { k ->
        // never a dialog without a way out: Cancel stops the export and deletes its half-made file (U-M3, APP-RULES 205)
        AlertDialog(onDismissRequest = {}, title = { Text(tr("Making the video")) }, modifier = Modifier.testTag("exporting"),
            confirmButton = { TextButton(onClick = cancelExport, modifier = Modifier.testTag("cancelExport")) { Text(tr("Cancel")) } },
            text = {
                Column {
                    if (k <= 0.0) LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) // the engine hasn't said how far it is yet
                    else LinearProgressIndicator(progress = { k.toFloat() }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text(if (k <= 0.0) tr("Starting...") else "${(k * 100).roundToInt()}%")
                    Spacer(Modifier.height(8.dp))
                    Text(tr("Keep Toma open until it's done."), fontSize = 13.sp, color = Color.LightGray)
                }
            })
    }
    done?.let { out ->
        // where it is in the person's words, and what they came for: Share (a phone) / Show in folder (a computer) (U-M6)
        AlertDialog(onDismissRequest = { done = null }, title = { Text(tr("Your video is ready")) }, modifier = Modifier.testTag("ready"),
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Saved") + ": " + host.whereSaved(out))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (host.canShare) Button(onClick = { host.share(out) }, modifier = Modifier.testTag("share")) { Text(tr("Share")) }
                        OutlinedButton(onClick = { host.open(out) }) { Text(tr("Watch it")) }
                        if (host.canShowInFolder) OutlinedButton(onClick = { host.showInFolder(out) }) { Text(tr("Show in folder")) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { done = null }) { Text(tr("Close")) } })
    }
    failed?.let { (why, raw) ->
        // plain words and what to do; the engine's own text only behind "Technical details" (U-M5)
        AlertDialog(onDismissRequest = { failed = null; details = false }, title = { Text(tr("The video couldn't be made")) }, modifier = Modifier.testTag("failed"),
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr(why.words))
                    TextButton(onClick = { details = !details }) { Text(if (details) tr("Hide technical details") else tr("Technical details")) }
                    if (details) Text(raw, fontSize = 11.sp, color = Color.Gray)
                }
            },
            dismissButton = { TextButton(onClick = { failed = null; details = false; stop(); feedback = true }) { Text(tr("Send feedback")) } },
            confirmButton = { TextButton(onClick = { failed = null; details = false }) { Text(tr("OK")) } })
    }
    if (exportAsk) AlertDialog(onDismissRequest = { exportAsk = false }, title = { Text(tr("Export video")) }, modifier = Modifier.testTag("exportAsk"),
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Size"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(720 to "720p", 1080 to "1080p").forEach { (v, n) -> FilterChip(exportSize == v, { exportSize = v }, label = { Text(n) }, modifier = Modifier.testTag("size$v")) }
                }
                Text(if (exportSize == 720) tr("A smaller file: quick to send on WhatsApp.") else tr("Sharp on any phone or computer."), fontSize = 13.sp, color = Color.LightGray)
            }
        },
        dismissButton = { TextButton(onClick = { exportAsk = false }) { Text(tr("Cancel")) } },
        confirmButton = { Button(onClick = exportVideo, modifier = Modifier.testTag("exportGo")) { Text(tr("Export")) } })
    if (frameDialog) AlertDialog(onDismissRequest = { frameDialog = false }, title = { Text(tr("Frame shape and background")) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { ratios() }; Inspector(editor, keys = false, settingsOnly = true) } },
        confirmButton = { TextButton(onClick = { frameDialog = false }) { Text(tr("Close")) } })
    if (showList) ProjectsDialog(host, store, editor, onNew = newProject, onOpen = openListed, onOpenFile = openProject, onCopy = saveCopy, onClose = { showList = false })
    if (feedback) FeedbackDialog(onSent = { feedback = false; message = tr("Thanks! It was sent.") }, onClose = { feedback = false })
    message?.let { m ->
        AlertDialog(onDismissRequest = { message = null }, text = { Text(m) }, confirmButton = { TextButton(onClick = { message = null }) { Text(tr("OK")) } })
    }
}

const val SAVED_COPY = "Saved. Open it with \"Open a Toma file\" on this or another device; the videos and photos it uses must be there too."

/** "My videos": every project, newest first, with a new one, a .toma file and a copy of the open one */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ProjectsDialog(host: Host, store: Projects, editor: Editor, onNew: () -> Unit, onOpen: (File) -> Unit, onOpenFile: () -> Unit, onCopy: () -> Unit, onClose: () -> Unit) {
    var entries by remember { mutableStateOf(store.list()) }
    var asking by remember { mutableStateOf<File?>(null) }
    val thumbs = remember { mutableStateMapOf<File, ImageBitmap?>() }
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("My videos")) }, modifier = Modifier.testTag("projectList"),
        confirmButton = { TextButton(onClick = onClose) { Text(tr("Close")) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onNew, modifier = Modifier.fillMaxWidth().testTag("newVideo")) { Text(tr("+ New video")) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = onOpenFile, contentPadding = Tight) { Text(tr("Open a Toma file")) }
                    OutlinedButton(onClick = onCopy, enabled = !editor.project.empty(), contentPadding = Tight) { Text(tr("Save a copy")) }
                }
                entries.forEach { e ->
                    val q = e.project
                    val now = e.file == store.current
                    q.clips.firstOrNull()?.let { c -> LaunchedEffect(e.file) { if (e.file !in thumbs) thumbs[e.file] = withContext(ThumbLane) { host.thumb(c.source, c.sourceIn, c.still, 120) } } }
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (now) Color(0x33FF7A45) else Color(0xFF2C2C2E))
                        .clickable(enabled = !now) { onOpen(e.file) }.padding(8.dp).testTag("project"), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)).background(ClipColor)) {
                            thumbs[e.file]?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(e.modified)), fontSize = 14.sp)
                            Text(if (q.empty()) tr("Nothing added yet") else "${q.clips.size} ${tr("videos or photos")}, ${clock(q.length()).substringBeforeLast('.')}", fontSize = 12.sp, color = Color.LightGray)
                            if (now) Text(tr("Open now"), fontSize = 12.sp, color = Accent)
                        }
                        if (!now) {
                            if (asking == e.file) Column {
                                TextButton(onClick = { store.delete(e.file); asking = null; entries = store.list() }) { Text(tr("Delete it")) }
                                TextButton(onClick = { asking = null }) { Text(tr("Keep")) }
                            } else TextButton(onClick = { asking = e.file }) { Text(tr("Delete")) }
                        }
                    }
                }
                Text(tr("Every video you make here is kept and saved as you go. Deleting one never deletes the videos you exported."), fontSize = 12.sp, color = Color.Gray)
            }
        })
}

/** timeline pictures are made one at a time, so they never hold up the preview's frame */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val ThumbLane = Dispatchers.IO.limitedParallelism(1)

/** button padding: tighter than Material's 24 dp sides, so a phone's rows fit */
private val Tight = PaddingValues(horizontal = 14.dp, vertical = 8.dp)

/** how big the preview frame is drawn (its longer side, pixels) */
const val PREVIEW = 720

/** what Delete deletes, by what is picked (U-M17); null: nothing picked, no Delete */
fun deleteLabel(k: Pick?): String? = when (k) {
    is Pick.ClipAt -> tr("Delete clip")
    is Pick.TextAt -> tr("Delete text")
    is Pick.SoundAt -> tr("Delete sound")
    null -> null
}

/** the colours' names, for TalkBack (same order as COLORS) */
val COLOR_NAMES = listOf("White", "Black", "Yellow", "Red", "Green", "Blue", "Purple", "Orange")

/** a colour choice: a 48 dp target around the dot, named, a radio button to TalkBack (U-M11/U-M12, APP-RULES 140/209) */
@Composable
private fun Swatch(col: Int, selected: Boolean, onPick: () -> Unit) {
    Box(Modifier.size(48.dp).selectable(selected, role = Role.RadioButton, onClick = onPick)
        .semantics { contentDescription = tr(COLOR_NAMES[COLORS.indexOf(col).coerceAtLeast(0)]) }.testTag("color-$col"), contentAlignment = Alignment.Center) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF000000 or col.toLong()))
            .border(if (selected) 3.dp else 1.dp, if (selected) Accent else Color.Gray, CircleShape))
    }
}

@Composable
private fun Timeline(host: Host, editor: Editor, phone: Boolean = false, onSeek: (Long) -> Unit) {
    val p = editor.project
    val zoom = editor.zoom // dp per ms
    val total = maxOf(p.length(), 1000L)
    val widthDp = (total * zoom).dp + 200.dp
    val thumbs = remember { mutableStateMapOf<String, ImageBitmap?>() }
    val density = LocalDensity.current
    val scroll = rememberScrollState()
    // a pinch keeps the moment under the fingers where it is: the scroll it needs, applied once the wider/narrower
    // timeline is laid out (a scroll before that is clamped to the old width)
    var pinchTo by remember { mutableStateOf<Int?>(null) }
    var pinching by remember { mutableStateOf(false) }
    LaunchedEffect(zoom, pinchTo) { pinchTo?.let { withFrameNanos { }; scroll.scrollTo(it.coerceAtLeast(0)); pinchTo = null } }
    // the playhead stays in view: while playing, and after a seek that moved it out of view (U-M10, APP-RULES 213)
    LaunchedEffect(editor.playhead, zoom) {
        if (pinching) return@LaunchedEffect // a pinch chose what is in view
        val x = with(density) { (editor.playhead * zoom).dp.toPx() }.toInt()
        val view = scroll.viewportSize
        if (view > 0 && (x < scroll.value || x > scroll.value + view * 0.85)) scroll.scrollTo((x - view / 4).coerceAtLeast(0))
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        // pinch to zoom (U-M18; the − / + buttons stay): two fingers only, seen before the scroll, so one finger still
        // scrolls, taps, scrubs and drags clips as before
        Box(Modifier.fillMaxWidth().testTag("timelineView").pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                do {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    if (ev.changes.count { it.pressed } >= 2) {
                        pinching = true
                        val f = ev.calculateZoom()
                        val old = editor.zoom
                        val new = (old * f).coerceIn(0.01f, 0.4f)
                        if (new != old) {
                            val cx = ev.calculateCentroid(useCurrent = true).x
                            editor.zoom = new
                            pinchTo = ((scroll.value + cx) * new / old - cx).toInt()
                        }
                        ev.changes.forEach { it.consume() }
                    }
                } while (ev.changes.any { it.pressed })
                pinching = false
            }
        }.horizontalScroll(scroll)) {
            Box(Modifier.width(widthDp).height((Lanes.BOTTOM + 2).dp).testTag("timeline").pointerInput(zoom, total) {
                // a tap anywhere seeks to the finger, and on a clip, text or sound also picks it (U-M4, APP-RULES 210)
                detectTapGestures { o ->
                    val q = editor.project
                    val ms = (o.x / density.density / zoom).toLong().coerceIn(0, maxOf(0, q.length() - 1))
                    val y = o.y / density.density
                    val under: Pick? = when {
                        y >= Lanes.CLIPS_TOP && y < Lanes.CLIPS_TOP + Lanes.CLIPS_H -> q.at(ms)?.let { Pick.ClipAt(it.first) }
                        y >= Lanes.TEXT_TOP && y < Lanes.TEXT_TOP + Lanes.LANE_H ->
                            q.texts.indices.lastOrNull { i -> ms in q.texts[i].start until q.texts[i].start + q.texts[i].duration }?.let { Pick.TextAt(it) }
                        y >= Lanes.SOUND_TOP && y < Lanes.SOUND_TOP + Lanes.LANE_H ->
                            q.sounds.indices.lastOrNull { i -> ms in q.sounds[i].start until q.sounds[i].start + q.sounds[i].duration }?.let { Pick.SoundAt(it) }
                        else -> null
                    }
                    if (under != null) editor.pick = under
                    onSeek(ms)
                }
            }) {
                Column(verticalArrangement = Arrangement.spacedBy(Lanes.GAP.dp)) {
                    // the ruler: dragging along it moves the playhead (scrubbing)
                    Box(Modifier.height(Lanes.RULER_H.dp).width(widthDp).testTag("ruler").pointerInput(zoom) {
                        detectDragGestures { ch, _ -> ch.consume(); onSeek((ch.position.x / density.density / zoom).toLong().coerceIn(0, maxOf(0, editor.project.length() - 1))) }
                    }) {
                        val step = listOf(500L, 1000L, 2000L, 5000L, 10000L, 30000L, 60000L).first { it * zoom >= 60 }
                        for (t in 0..total step step) Text(clock(t).substringBeforeLast('.'), fontSize = 10.sp, color = Color.Gray, modifier = Modifier.offset(x = (t * zoom).dp))
                    }
                    // clips
                    Box(Modifier.height(Lanes.CLIPS_H.dp).width(widthDp)) {
                        val starts = p.starts()
                        // hold a clip and drag it to reorder (U-M19): a plain drag still scrolls, a tap still seeks
                        var dragging by remember { mutableStateOf(-1) }
                        var dragDp by remember { mutableStateOf(0f) }
                        fun dropAt(): Int { val q = editor.project; return q.dropIndex(dragging, q.starts()[dragging] + q.clips[dragging].length() / 2 + (dragDp / zoom).toLong()) }
                        p.clips.forEachIndexed { i, c ->
                            val picked = editor.pick == Pick.ClipAt(i)
                            val boxDp = maxOf(4f, c.length() * zoom - 2)
                            val tiles = maxOf(1, kotlin.math.ceil(boxDp / 56f).toInt())
                            val frames = if (c.still) 1 else minOf(tiles, 6)
                            val keys = List(frames) { f -> val at = if (c.still) c.sourceIn else c.sourceIn + ((f + 0.5) / frames * (c.sourceOut - c.sourceIn)).toLong(); "${c.source}@$at" to at }
                            keys.forEach { (key, at) -> LaunchedEffect(key) { if (key !in thumbs) thumbs[key] = withContext(ThumbLane) { host.thumb(c.source, at, c.still, 160) } } }
                            Box(Modifier.offset(x = (starts[i] * zoom).dp)
                                .offset { IntOffset(if (dragging == i) (dragDp * density.density).toInt() else 0, 0) }
                                .zIndex(if (dragging == i) 1f else 0f).alpha(if (dragging == i) 0.8f else 1f)
                                .width(maxOf(4f, c.length() * zoom - 2).dp).fillMaxHeight()
                                .testTag("clip$i")
                                .pointerInput(i, zoom) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { dragging = i; dragDp = 0f; editor.pick = Pick.ClipAt(i) },
                                        onDragEnd = { if (dragging in editor.project.clips.indices) editor.moveClipTo(dragging, dropAt()); dragging = -1; dragDp = 0f },
                                        onDragCancel = { dragging = -1; dragDp = 0f }) { ch, d -> ch.consume(); dragDp += d.x / density.density }
                                }
                                .clip(RoundedCornerShape(6.dp)).background(ClipColor)
                                .border(if (picked) 2.dp else 0.dp, if (picked) Accent else Color.Transparent, RoundedCornerShape(6.dp))
                                // TalkBack's tap (the handler above takes only a long press: a finger's tap reaches the timeline, which seeks to it)
                                .semantics { role = Role.Button; selected = picked
                                    contentDescription = tr("Clip") + " ${i + 1}, " + (if (c.still) tr("Photo") else tr("Video clip")) + ", " + clock(c.length())
                                    onClick { editor.pick = Pick.ClipAt(i); onSeek(starts[i]); true } }) {
                                Row(Modifier.fillMaxSize()) {
                                    for (t in 0 until tiles) thumbs[keys[t * frames / tiles].first]?.let { Image(it, null, Modifier.fillMaxHeight().aspectRatio(1f), contentScale = ContentScale.Crop) }
                                }
                                Text((if (c.speed != 1.0) "${num(c.speed)}x  " else "") + clock(c.length()), fontSize = 10.sp, color = Color.White,
                                    modifier = Modifier.align(Alignment.BottomEnd).background(Color(0x88000000)).padding(horizontal = 3.dp))
                            }
                        }
                        // where the held clip will land
                        if (dragging in p.clips.indices) {
                            val to = dropAt()
                            val x = p.moveClip(dragging, to).starts()[to]
                            Box(Modifier.offset(x = (x * zoom).dp - 2.dp).width(3.dp).fillMaxHeight().zIndex(2f).background(Color.White).testTag("dropMarker"))
                        }
                    }
                    // text
                    Lane(widthDp, p.texts.mapIndexed { i, t -> Bar(t.start, t.duration, t.text, editor.pick == Pick.TextAt(i)) }, TextColor, zoom, tr("Text"),
                        onPick = { i -> editor.pick = Pick.TextAt(i); onSeek(p.texts[i].start) },
                        onDrag = { i, ms -> editor.setText(i, merge = true) { it.copy(start = (it.start + ms).coerceIn(0, maxOf(0, editor.project.length() - 100))) } },
                        onDragEnd = editor::endDrag)
                    // sound
                    Lane(widthDp, p.sounds.mapIndexed { i, s -> Bar(s.start, s.duration, host.name(s.source), editor.pick == Pick.SoundAt(i)) }, SoundColor, zoom, tr("Music or sound"),
                        onPick = { i -> editor.pick = Pick.SoundAt(i) },
                        onDrag = { i, ms -> editor.setSound(i, merge = true) { it.copy(start = (it.start + ms).coerceIn(0, maxOf(0, editor.project.length() - 100))) } },
                        onDragEnd = editor::endDrag, empty = tr("Music, a sound, or the sound of a video"))
                }
                // the playhead
                Box(Modifier.offset(x = (editor.playhead * zoom).dp).width(2.dp).height(Lanes.BOTTOM.dp).background(Accent))
                // its knob can be dragged (a wide touch area around the 12 dp dot)
                Box(Modifier.offset { IntOffset(((editor.playhead * zoom - 18) * density.density).toInt(), 0) }.size(36.dp, Lanes.RULER_H.dp).testTag("playhead")
                    .pointerInput(zoom) {
                        detectDragGestures { ch, d -> ch.consume(); onSeek((editor.playhead + (d.x / density.density / zoom).toLong()).coerceIn(0, maxOf(0, editor.project.length() - 1))) }
                    }, contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(Accent))
                }
            }
        }
    }
}

/** the timeline's rows, top to bottom (dp): the tap on the timeline finds what is under the finger from these */
private object Lanes {
    const val RULER_H = 24f
    const val GAP = 4f
    const val CLIPS_TOP = RULER_H + GAP
    const val CLIPS_H = 56f
    const val TEXT_TOP = CLIPS_TOP + CLIPS_H + GAP
    const val LANE_H = 36f
    const val SOUND_TOP = TEXT_TOP + LANE_H + GAP
    const val BOTTOM = SOUND_TOP + LANE_H
}

private data class Bar(val start: Long, val length: Long, val label: String, val picked: Boolean)

@Composable
private fun Lane(widthDp: androidx.compose.ui.unit.Dp, bars: List<Bar>, color: Color, zoom: Float, kind: String, onPick: (Int) -> Unit, onDrag: (Int, Long) -> Unit, onDragEnd: () -> Unit,
                 empty: String? = null) {
    val density = LocalDensity.current
    Box(Modifier.height(Lanes.LANE_H.dp).width(widthDp)) {
        // what an empty lane takes (U-M22: Android's file picker has no title, so nobody knew a video's sound counts)
        if (bars.isEmpty() && empty != null)
            Text(empty, fontSize = 11.sp, color = color.copy(alpha = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp).align(Alignment.CenterStart).testTag("laneHint"))
        bars.forEachIndexed { i, b ->
            Box(Modifier.offset(x = (b.start * zoom).dp).width(maxOf(6f, b.length * zoom).dp).fillMaxHeight()
                .clip(RoundedCornerShape(5.dp)).background(color)
                .border(if (b.picked) 2.dp else 0.dp, if (b.picked) Accent else Color.Transparent, RoundedCornerShape(5.dp))
                .pointerInput(i, zoom) {
                    detectDragGestures(onDragStart = { onPick(i) }, onDragEnd = onDragEnd, onDragCancel = onDragEnd) { ch, d ->
                        ch.consume(); onDrag(i, (d.x / density.density / zoom).toLong())
                    }
                }
                .semantics { role = Role.Button; selected = b.picked; contentDescription = "$kind: ${b.label}, ${clock(b.start)}"; onClick { onPick(i); true } }) {
                Text(b.label, fontSize = 11.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp).align(Alignment.CenterStart))
            }
        }
    }
}

/** a text's size in words, not a bare number (U-M26) */
fun sizeWords(v: Double): String = tr(when { v < 0.045 -> "Small"; v < 0.075 -> "Medium"; v < 0.12 -> "Large"; else -> "Very large" })

fun num(d: Double) = String.format(java.util.Locale.ROOT, "%.2f", d).trimEnd('0').trimEnd('.')

@Composable
private fun Labeled(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, onChange: (Float) -> Unit, onEnd: () -> Unit) {
    Column {
        Row { Text(label, fontSize = 13.sp, modifier = Modifier.weight(1f)); Text(value, fontSize = 13.sp, color = Color.LightGray) }
        Slider(v, onChange, valueRange = range, steps = steps, onValueChangeFinished = onEnd,
            modifier = Modifier.semantics { contentDescription = label; stateDescription = value })
    }
}

@Composable
private fun Inspector(editor: Editor, keys: Boolean, settingsOnly: Boolean = false) {
    val p = editor.project
    when (val k = if (settingsOnly) null else editor.pick) {
        is Pick.ClipAt -> {
            val i = k.i
            val c = p.clips[i]
            Text(if (c.still) tr("Photo") else tr("Video clip"), style = MaterialTheme.typography.titleMedium)
            Text(editor.names(c.source), fontSize = 12.sp, color = Color.Gray, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (c.still) {
                Labeled(tr("Shows for"), clock(c.length()), (c.sourceOut - c.sourceIn) / 1000f, 0.5f..20f, onChange = { s ->
                    editor.setClip(i, true) { it.copy(sourceOut = it.sourceIn + (s * 1000).toLong()) } }, onEnd = editor::endDrag)
            } else {
                val full = editor.media[c.source]?.ms ?: c.sourceOut
                Labeled(tr("Starts at"), clock(c.sourceIn), c.sourceIn.toFloat(), 0f..maxOf(1f, full.toFloat()), onChange = { v ->
                    editor.setClip(i, true) { it.copy(sourceIn = v.toLong().coerceAtMost(it.sourceOut - Project.MIN_CLIP)) } }, onEnd = editor::endDrag)
                Labeled(tr("Ends at"), clock(c.sourceOut), c.sourceOut.toFloat(), 0f..maxOf(1f, full.toFloat()), onChange = { v ->
                    editor.setClip(i, true) { it.copy(sourceOut = v.toLong().coerceAtLeast(it.sourceIn + Project.MIN_CLIP)) } }, onEnd = editor::endDrag)
            }
            val si = Editor.SPEEDS.indexOfFirst { it >= c.speed - 1e-6 }.coerceAtLeast(0)
            Labeled(tr("Speed"), "${num(c.speed)}x", si.toFloat(), 0f..(Editor.SPEEDS.size - 1).toFloat(), steps = Editor.SPEEDS.size - 2, onChange = { v ->
                editor.setClip(i, true) { it.copy(speed = Editor.SPEEDS[v.roundToInt()]) } }, onEnd = editor::endDrag)
            if (c.hasAudio) Labeled(tr("Volume"), "${(c.volume * 100).roundToInt()}%", c.volume.toFloat(), 0f..2f, onChange = { v ->
                editor.setClip(i, true) { it.copy(volume = v.toDouble()) } }, onEnd = editor::endDrag)
            // trim to the playhead: precise where a slider over the whole file isn't (U-M8)
            val inClip = editor.playhead - p.starts()[i]
            if (inClip in 0 until c.length()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!c.still) OutlinedButton(onClick = { editor.trimHere(i, start = true) }, contentPadding = Tight, modifier = Modifier.testTag("trimStart")) { Text(tr("Start here")) }
                OutlinedButton(onClick = { editor.trimHere(i, start = false) }, contentPadding = Tight, modifier = Modifier.testTag("trimEnd")) { Text(tr("End here")) }
            } else Text(tr("Put the playhead on this clip to trim it there."), fontSize = 12.sp, color = Color.Gray)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { editor.moveClip(i, -1) }, enabled = i > 0) { Text(tr("Earlier")) }
                OutlinedButton(onClick = { editor.moveClip(i, 1) }, enabled = i < p.clips.size - 1) { Text(tr("Later")) }
            }
            if (p.clips.size > 1) Text(tr("Or hold a clip on the timeline and drag it."), fontSize = 12.sp, color = Color.Gray)
            OutlinedButton(onClick = { editor.duplicateClip(i) }) { Text(tr("Duplicate")) }
        }
        is Pick.TextAt -> {
            val i = k.i
            val t = p.texts[i]
            Text(tr("Text"), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(t.text, { s -> editor.setText(i, true) { it.copy(text = s) } }, modifier = Modifier.fillMaxWidth().onFocusChanged { editor.typing = it.isFocused }, minLines = 2)
            Labeled(tr("Size"), sizeWords(t.size), t.size.toFloat(), 0.02f..0.2f, onChange = { v -> editor.setText(i, true) { it.copy(size = v.toDouble()) } }, onEnd = editor::endDrag)
            FlowRow {
                COLORS.forEach { col -> Swatch(col, t.color == col) { editor.setText(i, false) { it.copy(color = col) } } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(t.outline, { b -> editor.setText(i, false) { it.copy(outline = b) } }); Text(tr("Dark outline"))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(tr("Top") to 0.15, tr("Middle") to 0.5, tr("Bottom") to 0.82).forEach { (n, y) ->
                    OutlinedButton(onClick = { editor.setText(i, false) { it.copy(x = 0.5, y = y) } }) { Text(n) }
                }
            }
            Labeled(tr("Across"), "${(t.x * 100).roundToInt()}%", t.x.toFloat(), 0f..1f, onChange = { v -> editor.setText(i, true) { it.copy(x = v.toDouble()) } }, onEnd = editor::endDrag)
            Labeled(tr("Up and down"), "${(t.y * 100).roundToInt()}%", t.y.toFloat(), 0f..1f, onChange = { v -> editor.setText(i, true) { it.copy(y = v.toDouble()) } }, onEnd = editor::endDrag)
            Labeled(tr("Shows for"), clock(t.duration), t.duration / 1000f, 0.3f..maxOf(0.5f, p.length() / 1000f), onChange = { v ->
                editor.setText(i, true) { it.copy(duration = (v * 1000).toLong()) } }, onEnd = editor::endDrag)
            Text(tr("Drag its bar on the timeline to change when it shows. Drag it on the video to move it."), fontSize = 12.sp, color = Color.Gray)
        }
        is Pick.SoundAt -> {
            val i = k.i
            val s = p.sounds[i]
            Text(tr("Music or sound"), style = MaterialTheme.typography.titleMedium)
            Text(editor.names(s.source), fontSize = 12.sp, color = Color.Gray)
            Labeled(tr("Volume"), "${(s.volume * 100).roundToInt()}%", s.volume.toFloat(), 0f..2f, onChange = { v -> editor.setSound(i, true) { it.copy(volume = v.toDouble()) } }, onEnd = editor::endDrag)
            val full = editor.media[s.source]?.ms ?: (s.sourceIn + s.duration)
            Labeled(tr("Starts in the file at"), clock(s.sourceIn), s.sourceIn.toFloat(), 0f..maxOf(1f, full.toFloat() - 500), onChange = { v ->
                editor.setSound(i, true) { it.copy(sourceIn = v.toLong(), duration = minOf(it.duration, full - v.toLong())) } }, onEnd = editor::endDrag)
            Labeled(tr("Plays for"), clock(s.duration), s.duration / 1000f, 0.5f..maxOf(1f, (full - s.sourceIn) / 1000f), onChange = { v ->
                editor.setSound(i, true) { it.copy(duration = (v * 1000).toLong()) } }, onEnd = editor::endDrag)
            Labeled(tr("Fade in and out"), clock(s.fade), s.fade / 1000f, 0f..5f, onChange = { v -> editor.setSound(i, true) { it.copy(fade = (v * 1000).toLong()) } }, onEnd = editor::endDrag)
            Text(tr("Drag its bar on the timeline to change when it starts."), fontSize = 12.sp, color = Color.Gray)
        }
        null -> {
            Text(tr("Video"), style = MaterialTheme.typography.titleMedium)
            Text("${p.width} x ${p.height}, ${p.fps} fps, ${clock(p.length())}", fontSize = 13.sp, color = Color.LightGray)
            Text(tr("Background (where a clip doesn't fill the frame)"), fontSize = 13.sp)
            FlowRow {
                COLORS.forEach { col -> Swatch(col, p.background == col) { editor.change { it.copy(background = col) } } }
            }
            if (!settingsOnly) Text(tr("Pick a clip, text or sound on the timeline to change it."), fontSize = 12.sp, color = Color.Gray)
            if (keys && !settingsOnly) Text(tr("Keys: Space plays, S splits, Delete removes, Ctrl+Z undoes, Ctrl + and Ctrl − zoom."), fontSize = 12.sp, color = Color.Gray)
        }
    }
}
