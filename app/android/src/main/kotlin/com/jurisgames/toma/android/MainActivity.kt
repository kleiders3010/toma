package com.jurisgames.toma.android

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.util.UnstableApi
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.ui.AppTheme
import com.jurisgames.toma.ui.Projects
import com.jurisgames.toma.ui.Editor
import com.jurisgames.toma.ui.TomaApp

private const val NOT_COPIED = "Some shared files couldn't be copied into Toma (not enough space, or the other app stopped sharing them)."

@UnstableApi
class MainActivity : ComponentActivity() {
    private var mediaDone: ((List<Uri>) -> Unit)? = null
    private var soundsDone: ((List<Uri>) -> Unit)? = null
    private var projectDone: ((Uri?) -> Unit)? = null
    private var copyDone: ((Uri?) -> Unit)? = null
    // APP-RULES 285: nobody waiting = Android recreated the activity while the picker was open: the inbox takes them
    private val media = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { l -> mediaDone.also { mediaDone = null }?.invoke(l) ?: host.arrived(l, sounds = false) }
    private val sounds = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> soundsDone.also { soundsDone = null }?.invoke(l) ?: host.arrived(l, sounds = true) }
    private val project = registerForActivityResult(ActivityResultContracts.OpenDocument()) { projectDone?.invoke(it); projectDone = null }
    private val copy = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val done = copyDone
        copyDone = null
        if (done != null) { done(uri); return@registerForActivityResult }
        // APP-RULE 226: Android closed the app while the picker was open: the copy waits on disk; write it, never an
        // empty file, and say what happened (nobody else is left to)
        val f = java.io.File(filesDir, AndroidHost.PENDING_COPY)
        val text = f.takeIf { it.exists() }?.let { runCatching { it.readBytes() }.getOrNull() }
        f.delete()
        uri ?: return@registerForActivityResult
        val ok = text != null && runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text) } }.isSuccess
        // never an empty file (APP-RULE 226), but never someone's older file either: only one we began writing or an empty one (S4-3)
        if (!ok && (text != null || runCatching { contentResolver.openAssetFileDescriptor(uri, "r")!!.use { it.length == 0L } }.getOrDefault(false))) runCatching { android.provider.DocumentsContract.deleteDocument(contentResolver, uri) }
        android.widget.Toast.makeText(this, if (ok) com.jurisgames.toma.ui.tr("Saved") else com.jurisgames.toma.ui.tr("Couldn't save it"), android.widget.Toast.LENGTH_LONG).show()
    }
    private lateinit var host: AndroidHost

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        host = AndroidHost(this, object : AndroidHost.Launchers {
            override fun media(done: (List<Uri>) -> Unit) { mediaDone = done; media.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            override fun sounds(done: (List<Uri>) -> Unit) { soundsDone = done; sounds.launch(arrayOf("audio/*", "video/*")) }
            override fun project(done: (Uri?) -> Unit) { projectDone = done; project.launch(arrayOf("*/*")) }
            override fun saveCopy(suggested: String, done: (Uri?) -> Unit) { copyDone = done; copy.launch(suggested) }
        })
        com.jurisgames.toma.ui.AppInfo.version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty() + " android"
        com.jurisgames.toma.ui.AppInfo.engine = "Media3 1.11.1, Android " + android.os.Build.VERSION.RELEASE
        com.jurisgames.toma.ui.AppInfo.system = "Android " + android.os.Build.VERSION.RELEASE // never the kernel build (audit TM-5)
        val projects = Projects(host.appFiles)
        val editor = Editor(projects.read() ?: Project(), projects::write)
        setContent { AppTheme { TomaApp(host, editor, projects) } }
        // copies of shared files that no saved video uses any more go (U-M21); a share that opened the app is added
        Thread {
            val used = projects.list(withEmpty = true).flatMap { e -> e.project.clips.map { it.source } + e.project.sounds.map { it.source } }.toSet()
            Shared.sweep(this, used + editor.project.clips.map { it.source } + editor.project.sounds.map { it.source })
        }.start()
        if (savedInstanceState == null) takeShared(intent)
        // Back steps out of what is picked first, then leaves as usual (U-M23, APP-RULES 170)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (editor.pick != null) { editor.pick = null; return }
                // APP-RULES 284 (Cambia U-C3 sweep): never finish the activity (Android 9-11 dropped work in progress)
                moveTaskToBack(true)
            }
        })
    }

    override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); setIntent(intent); takeShared(intent) }

    /** photos and videos shared to Toma (U-M21): copied into the app off the main thread, then added like a pick */
    private fun takeShared(intent: android.content.Intent?) {
        val uris = Shared.uris(intent)
        if (uris.isEmpty()) return
        intent?.action = null // a recreated activity doesn't add them twice
        android.widget.Toast.makeText(this, com.jurisgames.toma.ui.tr("Adding..."), android.widget.Toast.LENGTH_SHORT).show()
        Thread {
            val copied = Shared.copyIn(applicationContext, uris)
            runOnUiThread {
                com.jurisgames.toma.ui.Incoming.media.addAll(copied.mapNotNull { it.second })
                if (copied.any { it.second == null }) android.widget.Toast.makeText(this, com.jurisgames.toma.ui.tr(NOT_COPIED), android.widget.Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    override fun onStop() { super.onStop(); host.player.stop() }
    override fun onDestroy() { super.onDestroy(); host.release() }
}
