package com.jurisgames.toma.ui

import java.util.Locale

/** The app's words: English, and Spanish when the device is in Spanish (`-Dtoma.lang=es|en` overrides). */
private val ES = mapOf(
    "+ Music or sound" to "+ Música o sonido", "+ Text" to "+ Texto", "+ Video or photo" to "+ Video o foto",
    "Across" to "Horizontal", "Add videos or photos to start" to "Agregá videos o fotos para empezar",
    "Background (where a clip doesn't fill the frame)" to "Fondo (donde un clip no llena el cuadro)",
    "Bottom" to "Abajo", "Close" to "Cerrar", "Dark outline" to "Borde oscuro", "Delete" to "Borrar",
    "Drag its bar on the timeline to change when it shows." to "Arrastrá su barra en la línea de tiempo para cambiar cuándo aparece.",
    "Drag its bar on the timeline to change when it starts." to "Arrastrá su barra en la línea de tiempo para cambiar cuándo empieza.",
    "Duplicate" to "Duplicar", "Earlier" to "Antes", "Ends at" to "Termina en", "Export video" to "Exportar video",
    "Fade in and out" to "Aparecer y desaparecer", "Starts in the file at" to "Empieza en el archivo en",
    "Keys: Space plays, S splits, Delete removes, Ctrl+Z undoes." to "Teclas: Espacio reproduce, S corta, Supr borra, Ctrl+Z deshace.",
    "Later" to "Después", "Making the video" to "Haciendo el video", "Middle" to "Centro", "Music or sound" to "Música o sonido",
    "New" to "Nuevo", "OK" to "OK", "Open" to "Abrir", "Pause" to "Pausa", "Photo" to "Foto",
    "Pick a clip, text or sound on the timeline to change it." to "Elegí un clip, texto o sonido en la línea de tiempo para cambiarlo.",
    "Play" to "Reproducir", "Plays for" to "Suena durante", "Redo" to "Rehacer", "Shows for" to "Se ve durante", "Size" to "Tamaño",
    "Speed" to "Velocidad", "Split here" to "Cortar aquí", "Starts at" to "Empieza en", "Text" to "Texto",
    "That file isn't a Toma project." to "Ese archivo no es un proyecto de Toma.",
    "Left out of this project (not files on this device):" to "Quedaron fuera del proyecto (no son archivos de este dispositivo):", "The video couldn't be made:" to "No se pudo hacer el video:",
    "Top" to "Arriba", "Undo" to "Deshacer", "Up and down" to "Vertical", "Video clip" to "Clip de video", "Video" to "Video",
    "Volume" to "Volumen", "Watch it" to "Verlo", "Your video is ready" to "Tu video está listo", "Zoom" to "Zoom",
    "Open a project" to "Abrir un proyecto", "Add videos or photos" to "Agregar videos o fotos", "Add music or sound" to "Agregar música o sonido",
    "Save the video" to "Guardar el video",
    "Cancel" to "Cancelar", "Hide what's sent" to "Ocultar qué se envía", "Include technical details" to "Incluir detalles técnicos",
    "It couldn't be sent. Check your connection and try again, or write to hello@jurisgames.com." to
        "No se pudo enviar. Revisá la conexión y probá de nuevo, o escribí a hello@jurisgames.com.",
    "It goes to the person who makes this app. Thanks for helping!" to "Le llega a quien hace esta app. ¡Gracias por ayudar!",
    "See what's sent" to "Ver qué se envía", "Send feedback" to "Enviar comentarios", "Send" to "Enviar", "Sending…" to "Enviando…",
    "Thanks! It was sent." to "¡Gracias! Se envió.", "What happened, or what would make it better?" to "¿Qué pasó, o qué la haría mejor?",
    "Write a few words first." to "Escribí algunas palabras primero.",
    "Your email, if you'd like an answer (optional)" to "Tu email, si querés una respuesta (opcional)",
    "Something isn't working" to "Algo no funciona", "An idea" to "Una idea", "Something else" to "Otra cosa",
    "App version, system and how videos are made on it. Never your videos, photos or their names." to
        "Versión de la app, sistema y cómo hace los videos. Nunca tus videos, fotos ni sus nombres.",
    "Feedback" to "Comentarios",
)

val spanish: Boolean by lazy { (System.getProperty("toma.lang") ?: Locale.getDefault().language) == "es" }

fun tr(en: String): String = if (spanish) ES[en] ?: en else en
