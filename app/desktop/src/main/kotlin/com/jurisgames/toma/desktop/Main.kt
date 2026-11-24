package com.jurisgames.toma.desktop

import androidx.compose.material3.Text
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

// The editor screens come next (item 45); this window only proves the app starts.
fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "Toma") {
        Text("Toma")
    }
}
