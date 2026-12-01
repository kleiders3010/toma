package com.jurisgames.toma.desktop

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.jurisgames.toma.export.Encoders
import com.jurisgames.toma.export.FfmpegExport
import com.jurisgames.toma.export.Runner
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.ui.AppTheme
import com.jurisgames.toma.ui.Projects
import com.jurisgames.toma.ui.Editor
import com.jurisgames.toma.ui.Host
import com.jurisgames.toma.ui.Media
import com.jurisgames.toma.ui.PICTURES
import com.jurisgames.toma.ui.SOUNDS
import com.jurisgames.toma.ui.TomaApp
import com.jurisgames.toma.ui.VIDEOS
import com.jurisgames.toma.ui.isPicture
import com.jurisgames.toma.ui.tr
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.util.concurrent.Executors

/** Where the app's own files are: next to the app when packaged, `-Dtoma.res=DIR` in development and tests. */
fun resources(): File? = (System.getProperty("toma.res") ?: System.getProperty("compose.application.resources.dir"))?.let(::File)

/** The font every text is drawn with: the one shipped with the app, else a system one (development). */
fun fontFile(): String = listOfNotNull(resources()?.let { File(it, "Toma-Text.ttf").path },
    "C:/Windows/Fonts/arialbd.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf").first { File(it).exists() }

/** ffmpeg's folder: shipped with the app (resources), `-Dtoma.ffmpeg=DIR`, else PATH */
fun ffmpegDir(): String = System.getProperty("toma.ffmpeg")?.takeIf { it.isNotEmpty() }
    ?: resources()?.takeIf { File(it, "ffmpeg.exe").exists() || File(it, "ffmpeg").exists() }?.path ?: ""

class DesktopHost(private val owner: () -> Frame?) : Host {
    override val appFiles: File = System.getProperty("toma.home")?.let { File(it) } ?: run {
        val appData = System.getenv("APPDATA") ?: (System.getProperty("user.home") + "/.local/share")
        File(appData, "Toma")
    }.apply { mkdirs() }
    /**
     * ffmpeg's work files (the typed texts, the graph): one folder per running Toma, deleted when it closes; a
     * folder left by a Toma that is no longer running is deleted at start, and an export's own files after it ends
     * (safety audit TM-4: nothing typed stays behind in %TEMP%).
     */
    private val work = File(System.getProperty("java.io.tmpdir"), "toma-work").let { root ->
        root.listFiles()?.forEach { f ->
            val pid = f.name.toLongOrNull()
            if (pid == null || !ProcessHandle.of(pid).isPresent) f.deleteRecursively()
        }
        File(root, ProcessHandle.current().pid().toString()).apply {
            mkdirs()
            Runtime.getRuntime().addShutdownHook(Thread { deleteRecursively() })
        }
    }
    val run = Runner(ffmpegDir())
    private val font = fontFile()
    private val measure = fontMeasure(font)
    /** the H.264 encoder this computer has (tried once, in the background, when the app opens) */
    val encoder: String by lazy { (Encoders.pick(run) ?: Encoders.FALLBACK).also { com.jurisgames.toma.ui.AppInfo.engine = "ffmpeg, $it" } }
    private fun exporter() = FfmpegExport(font, measure, encoder)
    private val jobs = Executors.newSingleThreadExecutor { r -> Thread(r, "toma-export").apply { isDaemon = true } }

    private fun choose(title: String, multiple: Boolean, ext: List<String>): List<File> {
        val d = FileDialog(owner(), title, FileDialog.LOAD)
        d.isMultipleMode = multiple
        d.setFilenameFilter { _, name -> ext.any { name.lowercase().endsWith(it) } }
        if (System.getProperty("os.name").lowercase().contains("win")) d.file = ext.joinToString(";") { "*$it" }
        d.isVisible = true
        return d.files.toList()
    }

    override fun pickMedia(done: (List<String>) -> Unit) = done(choose(tr("Add videos or photos"), true, VIDEOS + PICTURES).map { it.absolutePath })
    override fun pickSounds(done: (List<String>) -> Unit) = done(choose(tr("Add music, a sound, or the sound of a video"), true, SOUNDS + VIDEOS).map { it.absolutePath })
    override fun pickProject(done: (String?) -> Unit) = done(choose(tr("Open a project"), false, listOf(".toma")).firstOrNull()?.absolutePath)
    private fun chooseSave(title: String, suggested: String, ext: String): File? {
        val d = FileDialog(owner(), title, FileDialog.SAVE)
        d.file = suggested
        d.isVisible = true
        val name = d.file ?: return null
        return File(d.directory, if (name.lowercase().endsWith(ext)) name else "$name$ext")
    }
    override fun pickExport(suggested: String, done: (String?) -> Unit) = done(chooseSave(tr("Save the video"), suggested, ".mp4")?.absolutePath)
    override fun saveCopy(suggested: String, text: String, done: (Boolean?) -> Unit) {
        val f = chooseSave(tr("Save a copy of this project"), suggested, ".toma") ?: return done(null)
        done(runCatching { f.writeText(text) }.isSuccess)
    }

    override fun probe(path: String): Media? = runCatching {
        val still = isPicture(path)
        val p = run.probe(path)
        Media(path, if (still) 0 else p.ms, p.width, p.height, p.hasAudio && !still, still)
    }.getOrNull()?.takeIf { it.still || it.ms > 0 || it.hasAudio }

    override fun thumb(path: String, ms: Long, still: Boolean, maxSide: Int): ImageBitmap? =
        run.picture(path, ms, maxSide, still)?.let { org.jetbrains.skia.Image.makeFromEncoded(it).toComposeImageBitmap() }

    /** each preview frame has its own folder (a new one can start before the last one ended) */
    private val frames = java.util.concurrent.atomic.AtomicInteger()
    override fun frame(p: Project, ms: Long, maxSide: Int): ImageBitmap? = runCatching {
        val q = p.from(ms).scaledTo(maxSide)
        if (q.clips.isEmpty()) return null
        val plan = exporter().pictures(q, File(work, "frame${frames.incrementAndGet() % 4}"))
        val args = plan.args.dropLast(1) + listOf("-frames:v", "1", "pipe:1")
        val proc = run.stream(plan.copy(args = args), File(plan.files.keys.first().let { File(it).parentFile }, "log.txt"))
        val bytes = proc.inputStream.readBytes()
        proc.waitFor()
        if (bytes.size < q.width * q.height * 4) null else rgbaImage(bytes.copyOf(q.width * q.height * 4), q.width, q.height)
    }.getOrNull()

    override val player = DesktopPlayer(run, ::exporter, work)

    @Volatile private var exportProc: Process? = null
    @Volatile private var exportJob = 0
    override fun export(p: Project, out: String, high: Boolean, progress: (Double) -> Unit, done: (String?) -> Unit) {
        val me = ++exportJob
        jobs.execute {
            if (me != exportJob) return@execute // cancelled before it began
            // made next to the target first, then moved over it: a failed or cancelled export never leaves half a file
            val tmp = File(File(out).parentFile, File(out).nameWithoutExtension + ".part.mp4")
            val err = runCatching {
                val dir = File(work, "export")
                val plan = exporter().plan(p, tmp.path, dir, if (high) FfmpegExport.Quality.HIGH else FfmpegExport.Quality.DRAFT)
                val r = try { run.export(plan, p.length(), progress) { exportProc = it; if (me != exportJob) it.destroy() } } finally { exportProc = null; dir.deleteRecursively() }
                if (r.code != 0) { tmp.delete(); return@runCatching r.out.ifBlank { "ffmpeg ${r.code}" } }
                if (me != exportJob) { tmp.delete(); return@runCatching null }
                java.nio.file.Files.move(tmp.toPath(), File(out).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                null
            }.getOrElse { it.message ?: it.toString() }
            if (me != exportJob) { tmp.delete(); return@execute } // cancelled: nothing is reported
            done(err)
        }
    }

    override fun cancelExport() { exportJob++; exportProc?.destroy() }
    override fun whereSaved(out: String): String = File(out).let { it.name + "\n" + tr("in") + " " + it.parentFile.absolutePath }
    override fun open(path: String) { runCatching { java.awt.Desktop.getDesktop().open(File(path)) } }
    override val canShowInFolder: Boolean = System.getProperty("os.name").lowercase().contains("win") || runCatching { java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN) }.getOrDefault(false)
    override fun showInFolder(path: String) {
        runCatching {
            // Windows selects the file in Explorer (one argument, the path, never through a shell); elsewhere the folder opens
            if (System.getProperty("os.name").lowercase().contains("win")) ProcessBuilder("explorer.exe", "/select,", File(path).absolutePath).start()
            else java.awt.Desktop.getDesktop().open(File(path).parentFile)
        }
    }
}

fun main(args: Array<String>) {
    // `Toma --check`: the packaged app's launch test: ffmpeg runs and the font loads, then exit 0 (else 1); no window
    if ("--check" in args) {
        val r = runCatching { Runner(ffmpegDir()).run("ffmpeg", listOf("-hide_banner", "-version")) }.getOrNull()
        val font = runCatching { fontMeasure(fontFile())("Toma", 40) > 0 }.getOrDefault(false)
        System.err.println("toma check: ffmpeg ${if (r?.code == 0) "ok" else "missing"}, font ${if (font) "ok" else "failed"}")
        kotlin.system.exitProcess(if (r?.code == 0 && font) 0 else 1)
    }
    com.jurisgames.toma.ui.AppInfo.version = "1.0.4 desktop"
    DesktopPlayer.warmUp()
    application {
        var frame: Frame? = null
        val host = remember { DesktopHost { frame }.also { h -> Thread({ h.encoder }, "toma-encoder").apply { isDaemon = true }.start() } }
        val projects = remember { Projects(host.appFiles) }
        val editor = remember { Editor(projects.read() ?: Project(), projects::write) }
        var askClose by remember { mutableStateOf(false) }
        val close = { host.player.stop(); host.cancelExport(); exitApplication() }
        // closing while a video is being made asks first (U-M25)
        Window(onCloseRequest = { if (editor.exporting) askClose = true else close() }, title = "Toma",
            state = rememberWindowState(width = 1280.dp, height = 860.dp),
            // onKeyEvent, not onPreviewKeyEvent: a focused button keeps its Space, a text box its letters (U-M24, rule 175)
            onKeyEvent = { e -> keys(e, editor) }) {
            frame = window
            AppTheme {
                TomaApp(host, editor, projects)
                if (askClose) AlertDialog(onDismissRequest = { askClose = false }, title = { Text(tr("A video is still being made")) },
                    text = { Text(tr("Closing Toma stops it, and that video won't be saved.")) },
                    confirmButton = { TextButton(onClick = close) { Text(tr("Stop it and close")) } },
                    dismissButton = { TextButton(onClick = { askClose = false }) { Text(tr("Keep making it")) } })
            }
        }
    }
}

/** Space, S, Delete, Ctrl+Z/Y and Ctrl +/− (zoom); not while typing in a text box (the box gets those keys). */
internal fun keys(e: androidx.compose.ui.input.key.KeyEvent, editor: Editor): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    if (editor.typing) return false
    return when {
        e.isCtrlPressed && (e.key == Key.Equals || e.key == Key.Plus || e.key == Key.NumPadAdd) -> { editor.zoomIn(); true }
        e.isCtrlPressed && (e.key == Key.Minus || e.key == Key.NumPadSubtract) -> { editor.zoomOut(); true }
        e.isCtrlPressed && e.key == Key.Z && !e.isShiftPressed -> { editor.undo(); true }
        e.isCtrlPressed && (e.key == Key.Y || (e.key == Key.Z && e.isShiftPressed)) -> { editor.redo(); true }
        e.key == Key.S && !e.isCtrlPressed -> { editor.split(); true }
        e.key == Key.Delete -> { editor.deletePicked(); true }
        e.key == Key.Spacebar -> { editor.togglePlay?.invoke(); true }
        else -> false
    }
}

