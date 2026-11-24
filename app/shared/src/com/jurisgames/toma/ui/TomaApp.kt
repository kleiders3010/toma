package com.jurisgames.toma.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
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

/** Where the project being edited lives: one file, saved after every change, opened again at the next start. */
class Autosave(dir: File) {
    val file = File(dir, "current.toma")
    // checked like any opened file (ProjectFile.readChecked), so a bad project can't break every start
    fun read(): Project? = runCatching { require(file.length() <= ProjectFile.MAX_BYTES); ProjectFile.read(file.readText()) }.getOrNull()
    fun write(p: Project) = runCatching {
        file.parentFile.mkdirs()
        val tmp = File(file.parentFile, file.name + ".part")
        tmp.writeText(ProjectFile.write(p))
        java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun TomaApp(host: Host, editor: Editor) {
    val scope = rememberCoroutineScope()
    val p = editor.project
    var playing by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf<ImageBitmap?>(null) }
    var exporting by remember { mutableStateOf<Double?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf(false) }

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

    val newProject = { stop(); editor.load(Project()) }
    val openProject = { stop(); host.pickProject { f -> f?.let { path ->
        runCatching { File(path).also { require(it.length() <= ProjectFile.MAX_BYTES) }.let { ProjectFile.readChecked(it.readText()) } }.onSuccess { r ->
            val q = r.project
            editor.load(q)
            if (r.leftOut > 0) message = tr("Left out of this project (not files on this device):") + " ${r.leftOut}"
            scope.launch(Dispatchers.IO) { (q.clips.map { it.source } + q.sounds.map { it.source }).distinct().forEach { s -> host.probe(s)?.let { editor.media[s] = it } } }
        }.onFailure { message = tr("That file isn't a Toma project.") }
    } } }
    val exportVideo = {
        stop()
        host.pickExport("toma-video.mp4") { out -> out ?: return@pickExport
            exporting = 0.0
            host.export(p, out, high = true, progress = { exporting = it }) { err ->
                exporting = null
                if (err == null) done = out else message = tr("The video couldn't be made:") + "\n" + err.takeLast(600)
            }
        }
    }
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
        Button(onClick = exportVideo, enabled = p.clips.isNotEmpty() && exporting == null) { Text(tr("Export video")) }
    }
    val preview: @Composable (Modifier) -> Unit = { m ->
        Box(m, contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(p.width.toFloat() / p.height).background(Color(0xFF000000 or p.background.toLong())).border(1.dp, Color(0x33FFFFFF)),
                contentAlignment = Alignment.Center) {
                val surface = host.surfaceView
                if (surface != null && p.clips.isNotEmpty()) {
                    surface(Modifier.fillMaxSize())
                    val over = remember(p, editor.playhead / 100) { host.textOver(p, editor.playhead, PREVIEW) }
                    over?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                } else shown?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                if (p.clips.isEmpty()) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                    Text(tr("Add videos or photos to start"), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { addMedia(host, editor, scope) }) { Text(tr("+ Video or photo")) }
                }
            }
        }
    }
    val controls: @Composable () -> Unit = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Button(onClick = { if (playing) stop() else play() }, enabled = p.clips.isNotEmpty(), contentPadding = Tight) { Text(if (playing) tr("Pause") else tr("Play")) }
            Text("${clock(editor.playhead)} / ${clock(p.length())}", fontSize = 15.sp)
            OutlinedButton(onClick = { stop(); editor.split() }, enabled = p.at(editor.playhead) != null, contentPadding = Tight) { Text(tr("Split here")) }
            OutlinedButton(onClick = { stop(); editor.deletePicked() }, enabled = editor.pick != null, contentPadding = Tight) { Text(tr("Delete")) }
        }
    }
    val addRow: @Composable () -> Unit = {
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(onClick = { stop(); addMedia(host, editor, scope) }, contentPadding = Tight) { Text(tr("+ Video or photo")) }
            OutlinedButton(onClick = { stop(); editor.addText() }, enabled = p.clips.isNotEmpty(), contentPadding = Tight) { Text(tr("+ Text")) }
            OutlinedButton(onClick = { stop(); host.pickSounds { l -> scope.launch { editor.addSounds(withContext(Dispatchers.IO) { l.mapNotNull(host::probe) }) } } },
                enabled = p.clips.isNotEmpty(), contentPadding = Tight) { Text(tr("+ Music or sound")) }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val panelMax = maxHeight * 0.3f
        if (maxWidth >= 900.dp) {
            // wide (a computer): preview and the picked thing's panel side by side, the timeline under both
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Toma", style = MaterialTheme.typography.titleLarge, color = Accent)
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = newProject) { Text(tr("New")) }
                    OutlinedButton(onClick = openProject) { Text(tr("Open")) }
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
            // narrow (a phone): everything in one column; the picked thing's panel under the timeline
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Toma", style = MaterialTheme.typography.titleLarge, color = Accent)
                    TextButton(onClick = editor::undo, enabled = editor.canUndo) { Text(tr("Undo")) }
                    TextButton(onClick = editor::redo, enabled = editor.canRedo) { Text(tr("Redo")) }
                    Spacer(Modifier.weight(1f))
                    exportButton()
                }
                // wraps instead of scrolling: nothing hides past a small phone's edge (PhoneFitTest)
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = newProject, contentPadding = Tight) { Text(tr("New")) }
                    OutlinedButton(onClick = openProject, contentPadding = Tight) { Text(tr("Open")) }
                    ratios()
                    feedbackButton()
                }
                Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    preview(Modifier.weight(1f).fillMaxWidth())
                    controls()
                }
                addRow()
                Timeline(host, editor, onSeek = { stop(); editor.playhead = it })
                Column(Modifier.fillMaxWidth().heightIn(max = panelMax).background(Color(0xFF1C1C1E)).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Inspector(editor, keys = false)
                }
            }
        }
    }

    exporting?.let { k ->
        AlertDialog(onDismissRequest = {}, confirmButton = {}, title = { Text(tr("Making the video")) }, text = {
            Column { LinearProgressIndicator(progress = { k.toFloat() }, modifier = Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)); Text("${(k * 100).roundToInt()}%") }
        })
    }
    done?.let { out ->
        AlertDialog(onDismissRequest = { done = null }, title = { Text(tr("Your video is ready")) }, text = { Text(out) },
            confirmButton = { Button(onClick = { host.open(out); done = null }) { Text(tr("Watch it")) } },
            dismissButton = { TextButton(onClick = { done = null }) { Text(tr("Close")) } })
    }
    if (feedback) FeedbackDialog(onSent = { feedback = false; message = tr("Thanks! It was sent.") }, onClose = { feedback = false })
    message?.let { m ->
        AlertDialog(onDismissRequest = { message = null }, text = { Text(m) }, confirmButton = { TextButton(onClick = { message = null }) { Text(tr("OK")) } })
    }
}

/** timeline pictures are made one at a time, so they never hold up the preview's frame */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val ThumbLane = Dispatchers.IO.limitedParallelism(1)

/** button padding: tighter than Material's 24 dp sides, so a phone's rows fit */
private val Tight = PaddingValues(horizontal = 14.dp, vertical = 8.dp)

/** how big the preview frame is drawn (its longer side, pixels) */
const val PREVIEW = 720

private fun addMedia(host: Host, editor: Editor, scope: kotlinx.coroutines.CoroutineScope) =
    host.pickMedia { l -> scope.launch { editor.addMedia(withContext(Dispatchers.IO) { l.mapNotNull(host::probe) }) } }

@Composable
private fun Timeline(host: Host, editor: Editor, onSeek: (Long) -> Unit) {
    val p = editor.project
    var zoom by remember { mutableStateOf(0.08f) } // dp per ms
    val total = maxOf(p.length(), 1000L)
    val widthDp = (total * zoom).dp + 200.dp
    val thumbs = remember { mutableStateMapOf<String, ImageBitmap?>() }
    val density = LocalDensity.current
    Column(Modifier.fillMaxWidth().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Zoom"), fontSize = 12.sp)
            Slider(zoom, { zoom = it }, valueRange = 0.01f..0.4f, modifier = Modifier.width(180.dp))
        }
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Box(Modifier.width(widthDp).pointerInput(zoom, total) {
                detectTapGestures { o -> onSeek((o.x / density.density / zoom).toLong().coerceIn(0, maxOf(0, p.length() - 1))) }
            }) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // the ruler
                    Box(Modifier.height(16.dp).width(widthDp)) {
                        val step = listOf(500L, 1000L, 2000L, 5000L, 10000L, 30000L, 60000L).first { it * zoom >= 60 }
                        for (t in 0..total step step) Text(clock(t).substringBeforeLast('.'), fontSize = 10.sp, color = Color.Gray, modifier = Modifier.offset(x = (t * zoom).dp))
                    }
                    // clips
                    Box(Modifier.height(56.dp).width(widthDp)) {
                        val starts = p.starts()
                        p.clips.forEachIndexed { i, c ->
                            val picked = editor.pick == Pick.ClipAt(i)
                            val boxDp = maxOf(4f, c.length() * zoom - 2)
                            val tiles = maxOf(1, kotlin.math.ceil(boxDp / 56f).toInt())
                            val frames = if (c.still) 1 else minOf(tiles, 6)
                            val keys = List(frames) { f -> val at = if (c.still) c.sourceIn else c.sourceIn + ((f + 0.5) / frames * (c.sourceOut - c.sourceIn)).toLong(); "${c.source}@$at" to at }
                            keys.forEach { (key, at) -> LaunchedEffect(key) { if (key !in thumbs) thumbs[key] = withContext(ThumbLane) { host.thumb(c.source, at, c.still, 160) } } }
                            Box(Modifier.offset(x = (starts[i] * zoom).dp).width(maxOf(4f, c.length() * zoom - 2).dp).fillMaxHeight()
                                .clip(RoundedCornerShape(6.dp)).background(ClipColor)
                                .border(if (picked) 2.dp else 0.dp, if (picked) Accent else Color.Transparent, RoundedCornerShape(6.dp))
                                .clickable { editor.pick = Pick.ClipAt(i); onSeek(starts[i]) }) {
                                Row(Modifier.fillMaxSize()) {
                                    for (t in 0 until tiles) thumbs[keys[t * frames / tiles].first]?.let { Image(it, null, Modifier.fillMaxHeight().aspectRatio(1f), contentScale = ContentScale.Crop) }
                                }
                                Text((if (c.speed != 1.0) "${num(c.speed)}x  " else "") + clock(c.length()), fontSize = 10.sp, color = Color.White,
                                    modifier = Modifier.align(Alignment.BottomEnd).background(Color(0x88000000)).padding(horizontal = 3.dp))
                            }
                        }
                    }
                    // text
                    Lane(widthDp, p.texts.mapIndexed { i, t -> Bar(t.start, t.duration, t.text, editor.pick == Pick.TextAt(i)) }, TextColor, zoom,
                        onPick = { i -> editor.pick = Pick.TextAt(i); onSeek(p.texts[i].start) },
                        onDrag = { i, ms -> editor.setText(i, merge = true) { it.copy(start = (it.start + ms).coerceIn(0, maxOf(0, editor.project.length() - 100))) } },
                        onDragEnd = editor::endDrag)
                    // sound
                    Lane(widthDp, p.sounds.mapIndexed { i, s -> Bar(s.start, s.duration, File(s.source).name, editor.pick == Pick.SoundAt(i)) }, SoundColor, zoom,
                        onPick = { i -> editor.pick = Pick.SoundAt(i) },
                        onDrag = { i, ms -> editor.setSound(i, merge = true) { it.copy(start = (it.start + ms).coerceIn(0, maxOf(0, editor.project.length() - 100))) } },
                        onDragEnd = editor::endDrag)
                }
                // the playhead
                Box(Modifier.offset(x = (editor.playhead * zoom).dp).width(2.dp).height(150.dp).background(Accent))
                Box(Modifier.offset { IntOffset(((editor.playhead * zoom - 5) * density.density).toInt(), 0) }.size(12.dp).clip(CircleShape).background(Accent))
            }
        }
    }
}

private data class Bar(val start: Long, val length: Long, val label: String, val picked: Boolean)

@Composable
private fun Lane(widthDp: androidx.compose.ui.unit.Dp, bars: List<Bar>, color: Color, zoom: Float, onPick: (Int) -> Unit, onDrag: (Int, Long) -> Unit, onDragEnd: () -> Unit) {
    val density = LocalDensity.current
    Box(Modifier.height(26.dp).width(widthDp)) {
        bars.forEachIndexed { i, b ->
            Box(Modifier.offset(x = (b.start * zoom).dp).width(maxOf(6f, b.length * zoom).dp).fillMaxHeight()
                .clip(RoundedCornerShape(5.dp)).background(color)
                .border(if (b.picked) 2.dp else 0.dp, if (b.picked) Accent else Color.Transparent, RoundedCornerShape(5.dp))
                .pointerInput(i, zoom) {
                    detectDragGestures(onDragStart = { onPick(i) }, onDragEnd = onDragEnd, onDragCancel = onDragEnd) { ch, d ->
                        ch.consume(); onDrag(i, (d.x / density.density / zoom).toLong())
                    }
                }
                .clickable { onPick(i) }) {
                Text(b.label, fontSize = 11.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp).align(Alignment.CenterStart))
            }
        }
    }
}

fun num(d: Double) = String.format(java.util.Locale.ROOT, "%.2f", d).trimEnd('0').trimEnd('.')

@Composable
private fun Labeled(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, onChange: (Float) -> Unit, onEnd: () -> Unit) {
    Column {
        Row { Text(label, fontSize = 13.sp, modifier = Modifier.weight(1f)); Text(value, fontSize = 13.sp, color = Color.LightGray) }
        Slider(v, onChange, valueRange = range, steps = steps, onValueChangeFinished = onEnd)
    }
}

@Composable
private fun Inspector(editor: Editor, keys: Boolean) {
    val p = editor.project
    when (val k = editor.pick) {
        is Pick.ClipAt -> {
            val i = k.i
            val c = p.clips[i]
            Text(if (c.still) tr("Photo") else tr("Video clip"), style = MaterialTheme.typography.titleMedium)
            Text(File(c.source).name, fontSize = 12.sp, color = Color.Gray, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { editor.moveClip(i, -1) }, enabled = i > 0) { Text(tr("Earlier")) }
                OutlinedButton(onClick = { editor.moveClip(i, 1) }, enabled = i < p.clips.size - 1) { Text(tr("Later")) }
            }
            OutlinedButton(onClick = { editor.duplicateClip(i) }) { Text(tr("Duplicate")) }
        }
        is Pick.TextAt -> {
            val i = k.i
            val t = p.texts[i]
            Text(tr("Text"), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(t.text, { s -> editor.setText(i, true) { it.copy(text = s) } }, modifier = Modifier.fillMaxWidth().onFocusChanged { editor.typing = it.isFocused }, minLines = 2)
            Labeled(tr("Size"), "${(t.size * 100).roundToInt()}", t.size.toFloat(), 0.02f..0.2f, onChange = { v -> editor.setText(i, true) { it.copy(size = v.toDouble()) } }, onEnd = editor::endDrag)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                COLORS.forEach { col ->
                    Box(Modifier.size(26.dp).clip(CircleShape).background(Color(0xFF000000 or col.toLong()))
                        .border(if (t.color == col) 3.dp else 1.dp, if (t.color == col) Accent else Color.Gray, CircleShape)
                        .clickable { editor.setText(i, false) { it.copy(color = col) } })
                }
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
            Text(tr("Drag its bar on the timeline to change when it shows."), fontSize = 12.sp, color = Color.Gray)
        }
        is Pick.SoundAt -> {
            val i = k.i
            val s = p.sounds[i]
            Text(tr("Music or sound"), style = MaterialTheme.typography.titleMedium)
            Text(File(s.source).name, fontSize = 12.sp, color = Color.Gray)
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
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                COLORS.forEach { col ->
                    Box(Modifier.size(26.dp).clip(CircleShape).background(Color(0xFF000000 or col.toLong()))
                        .border(if (p.background == col) 3.dp else 1.dp, if (p.background == col) Accent else Color.Gray, CircleShape)
                        .clickable { editor.change { it.copy(background = col) } })
                }
            }
            Text(tr("Pick a clip, text or sound on the timeline to change it."), fontSize = 12.sp, color = Color.Gray)
            if (keys) Text(tr("Keys: Space plays, S splits, Delete removes, Ctrl+Z undoes."), fontSize = 12.sp, color = Color.Gray)
        }
    }
}
