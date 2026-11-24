package com.jurisgames.toma.ui

import java.util.Locale

/** The app's words: English, and Spanish when the device is in Spanish (`-Dtoma.lang=es|en` overrides). */
private val ES = mapOf(
    "+ Music or sound" to "+ Música o sonido", "+ Text" to "+ Texto", "+ Video or photo" to "+ Video o foto",
    "Across" to "Horizontal", "Add videos or photos to start" to "Agrega videos o fotos para empezar",
    "Background (where a clip doesn't fill the frame)" to "Fondo (donde un clip no llena el cuadro)",
    "Bottom" to "Abajo", "Close" to "Cerrar", "Dark outline" to "Borde oscuro", "Delete" to "Borrar",
    "Drag its bar on the timeline to change when it shows." to "Arrastra su barra en la línea de tiempo para cambiar cuándo aparece.",
    "Drag its bar on the timeline to change when it starts." to "Arrastra su barra en la línea de tiempo para cambiar cuándo empieza.",
    "Duplicate" to "Duplicar", "Earlier" to "Antes", "Ends at" to "Termina en", "Export video" to "Exportar video",
    "Fade in and out" to "Aparecer y desaparecer", "Starts in the file at" to "Empieza en el archivo en",
    "Keys: Space plays, S splits, Delete removes, Ctrl+Z undoes." to "Teclas: Espacio reproduce, S corta, Supr borra, Ctrl+Z deshace.",
    "Later" to "Después", "Making the video" to "Haciendo el video", "Middle" to "Centro", "Music or sound" to "Música o sonido",
    "New" to "Nuevo", "OK" to "OK", "Open" to "Abrir", "Pause" to "Pausa", "Photo" to "Foto",
    "Pick a clip, text or sound on the timeline to change it." to "Elige un clip, texto o sonido en la línea de tiempo para cambiarlo.",
    "Play" to "Reproducir", "Plays for" to "Suena durante", "Redo" to "Rehacer", "Shows for" to "Se ve durante", "Size" to "Tamaño",
    "Speed" to "Velocidad", "Split here" to "Cortar aquí", "Starts at" to "Empieza en", "Text" to "Texto",
    "That file isn't a Toma project." to "Ese archivo no es un proyecto de Toma.", "The video couldn't be made:" to "No se pudo hacer el video:",
    "Top" to "Arriba", "Undo" to "Deshacer", "Up and down" to "Vertical", "Video clip" to "Clip de video", "Video" to "Video",
    "Volume" to "Volumen", "Watch it" to "Verlo", "Your video is ready" to "Tu video está listo", "Zoom" to "Zoom",
    "Open a project" to "Abrir un proyecto", "Add videos or photos" to "Agregar videos o fotos", "Add music or sound" to "Agregar música o sonido",
    "Save the video" to "Guardar el video",
)

val spanish: Boolean by lazy { (System.getProperty("toma.lang") ?: Locale.getDefault().language) == "es" }

fun tr(en: String): String = if (spanish) ES[en] ?: en else en
