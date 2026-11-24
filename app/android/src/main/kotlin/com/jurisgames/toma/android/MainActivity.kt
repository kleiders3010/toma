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
import com.jurisgames.toma.ui.Autosave
import com.jurisgames.toma.ui.Editor
import com.jurisgames.toma.ui.TomaApp

@UnstableApi
class MainActivity : ComponentActivity() {
    private var mediaDone: ((List<Uri>) -> Unit)? = null
    private var soundsDone: ((List<Uri>) -> Unit)? = null
    private var projectDone: ((Uri?) -> Unit)? = null
    private val media = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { mediaDone?.invoke(it); mediaDone = null }
    private val sounds = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { soundsDone?.invoke(it); soundsDone = null }
    private val project = registerForActivityResult(ActivityResultContracts.OpenDocument()) { projectDone?.invoke(it); projectDone = null }
    private lateinit var host: AndroidHost

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        host = AndroidHost(this, object : AndroidHost.Launchers {
            override fun media(done: (List<Uri>) -> Unit) { mediaDone = done; media.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            override fun sounds(done: (List<Uri>) -> Unit) { soundsDone = done; sounds.launch(arrayOf("audio/*", "video/*")) }
            override fun project(done: (Uri?) -> Unit) { projectDone = done; project.launch(arrayOf("*/*")) }
        })
        com.jurisgames.toma.ui.AppInfo.version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty() + " android"
        com.jurisgames.toma.ui.AppInfo.engine = "Media3 1.11.1, Android " + android.os.Build.VERSION.RELEASE
        com.jurisgames.toma.ui.AppInfo.system = "Android " + android.os.Build.VERSION.RELEASE // never the kernel build (audit TM-5)
        val save = Autosave(host.appFiles)
        val editor = Editor(save.read() ?: Project(), save::write)
        setContent { AppTheme { TomaApp(host, editor) } }
    }

    override fun onStop() { super.onStop(); host.player.stop() }
    override fun onDestroy() { super.onDestroy(); host.release() }
}
