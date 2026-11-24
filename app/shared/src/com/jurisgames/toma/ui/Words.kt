package com.jurisgames.toma.ui

import java.util.Locale

/** The app's words: English, and Spanish when the device is in Spanish (`-Dtoma.lang=es|en` overrides). */
private val ES = mapOf(
    "+ Music or sound" to "+ Música o sonido", "+ Text" to "+ Texto", "+ Video or photo" to "+ Video o foto",
    "Across" to "Horizontal", "Add videos or photos to start" to "Agregá videos o fotos para empezar",
    "Background (where a clip doesn't fill the frame)" to "Fondo (donde un clip no llena el cuadro)",
    "Bottom" to "Abajo", "Close" to "Cerrar", "Dark outline" to "Borde oscuro", "Delete" to "Borrar",
    "Drag its bar on the timeline to change when it shows. Drag it on the video to move it." to "Arrastrá su barra en la línea de tiempo para cambiar cuándo aparece. Arrastralo sobre el video para moverlo.",
    "Drag its bar on the timeline to change when it starts." to "Arrastrá su barra en la línea de tiempo para cambiar cuándo empieza.",
    "Duplicate" to "Duplicar", "Earlier" to "Antes", "Ends at" to "Termina en", "Export video" to "Exportar video",
    "Fade in and out" to "Fundido (entrada y salida)", "Starts in the file at" to "Empieza en el archivo en",
    "Keys: Space plays, S splits, Delete removes, Ctrl+Z undoes." to "Teclas: Espacio reproduce, S corta, Supr borra, Ctrl+Z deshace.",
    "Later" to "Después", "Making the video" to "Haciendo el video", "Middle" to "Centro", "Music or sound" to "Música o sonido",
    "New" to "Nuevo", "OK" to "OK", "Open" to "Abrir", "Pause" to "Pausa", "Photo" to "Foto",
    "Pick a clip, text or sound on the timeline to change it." to "Elegí un clip, texto o sonido en la línea de tiempo para cambiarlo.",
    "Play" to "Reproducir", "Plays for" to "Suena durante", "Redo" to "Rehacer", "Shows for" to "Se ve durante", "Size" to "Tamaño",
    "Speed" to "Velocidad", "Split here" to "Dividir aquí", "Starts at" to "Empieza en", "Text" to "Texto",
    "That file isn't a Toma project." to "Ese archivo no es un proyecto de Toma.",
    "Left out of this project (not files on this device):" to "Quedaron fuera del proyecto (no son archivos de este dispositivo):",
    "Top" to "Arriba", "Undo" to "Deshacer", "Up and down" to "Vertical", "Video clip" to "Clip de video", "Video" to "Video",
    "Volume" to "Volumen", "Watch it" to "Verlo", "Your video is ready" to "Tu video está listo",
    "Open a project" to "Abrir un proyecto", "Add videos or photos" to "Agregar videos o fotos",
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
    "My videos" to "Mis videos", "+ New video" to "+ Video nuevo", "Open a Toma file" to "Abrir un archivo de Toma", "Save a copy" to "Guardar una copia",
    "Save a copy of this project" to "Guardar una copia de este proyecto", "Nothing added yet" to "Todavía no tiene nada", "videos or photos" to "videos o fotos",
    "Open now" to "Abierto ahora", "Delete it" to "Borrarlo", "Keep" to "Dejarlo",
    "Every video you make here is kept and saved as you go. Deleting one never deletes the videos you exported." to
        "Cada video que hacés acá queda guardado mientras trabajás. Borrar uno nunca borra los videos que exportaste.",
    SAVED_COPY to "Guardado. Abrilo con \"Abrir un archivo de Toma\" en este u otro dispositivo; los videos y fotos que usa también tienen que estar ahí.",
    "It couldn't be saved there. Try another folder." to "No se pudo guardar ahí. Probá otra carpeta.",
    "Starting..." to "Empezando...", "Keep Toma open until it's done." to "Dejá Toma abierto hasta que termine.",
    "Saved" to "Guardado", "in" to "en", "Share" to "Compartir", "Show in folder" to "Mostrar en la carpeta",
    "In your Gallery, in the Toma album (Movies/Toma)." to "En tu Galería, en el álbum Toma (Movies/Toma).",
    "The video couldn't be made" to "No se pudo hacer el video", "Technical details" to "Detalles técnicos", "Hide technical details" to "Ocultar detalles técnicos",
    ExportErrors.Why.Missing.words to "No se encuentra uno de los videos, fotos o sonidos (¿se movió o se borró?). Agregalo de nuevo y exportá.",
    ExportErrors.Why.Unreadable.words to "Este dispositivo no puede leer uno de los videos, fotos o sonidos (puede ser 4K, HDR o un tipo de archivo poco común). Probá con una copia más chica.",
    ExportErrors.Why.Space.words to "No hay espacio libre suficiente para el video. Liberá espacio y exportá de nuevo.",
    ExportErrors.Why.NotAllowed.words to "Toma no puede guardar ahí. Elegí otra carpeta.",
    ExportErrors.Why.Encoder.words to "Este dispositivo no pudo hacer un video de este tamaño. Cerrá otras apps y probá de nuevo; si sigue pasando, enviá comentarios.",
    ExportErrors.Why.Other.words to "Algo salió mal al hacer el video. Probá de nuevo; si vuelve a pasar, tocá Enviar comentarios.",
    "Back one frame" to "Un cuadro atrás", "Forward one frame" to "Un cuadro adelante",
    "This device can't read these, so they weren't added:" to "Este dispositivo no puede leer estos archivos, así que no se agregaron:",
    "Add a video or photo first." to "Primero agregá un video o una foto.", "Adding..." to "Agregando...",
    "More" to "Más", "Frame shape and background" to "Forma del cuadro y fondo", "Export" to "Exportar", "Done" to "Listo",
    "A smaller file: quick to send on WhatsApp." to "Un archivo más chico: rápido de mandar por WhatsApp.",
    "Sharp on any phone or computer." to "Nítido en cualquier teléfono o computadora.",
    "Delete clip" to "Borrar clip", "Delete text" to "Borrar texto", "Delete sound" to "Borrar sonido",
    "White" to "Blanco", "Black" to "Negro", "Yellow" to "Amarillo", "Red" to "Rojo", "Green" to "Verde", "Blue" to "Azul",
    "Purple" to "Violeta", "Orange" to "Naranja", "Zoom out" to "Alejar", "Zoom in" to "Acercar", "Clip" to "Clip",
    "Start here" to "Empezar acá", "End here" to "Terminar acá",
    "Put the playhead on this clip to trim it there." to "Poné el cursor de reproducción sobre este clip para recortarlo ahí.",
    "Small" to "Chico", "Medium" to "Mediano", "Large" to "Grande", "Very large" to "Muy grande",
    "Add music, a sound, or the sound of a video" to "Agregar música, un sonido o el sonido de un video",
    "A video is still being made" to "Todavía se está haciendo un video",
    "Closing Toma stops it, and that video won't be saved." to "Si cerrás Toma se detiene, y ese video no se va a guardar.",
    "Stop it and close" to "Detenerlo y cerrar", "Keep making it" to "Seguir haciéndolo",
    "Too many reports from this network today. Please try again tomorrow, or write to hello@jurisgames.com." to
        "Demasiados reportes desde esta red hoy. Probá de nuevo mañana, o escribí a hello@jurisgames.com.",
    "That email doesn't look right." to "Ese email no parece correcto.",
    "The technical details are too big. Untick them and send again." to "Los detalles técnicos son demasiado grandes. Destildalos y enviá de nuevo.",
)

val spanish: Boolean by lazy { (System.getProperty("toma.lang") ?: Locale.getDefault().language) == "es" }

fun tr(en: String): String = if (spanish) ES[en] ?: en else en
