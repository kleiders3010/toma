package com.jurisgames.toma.model

/**
 * A project saved as a small JSON file on the device (no library: the format is only ours). Unknown keys are
 * skipped and missing ones take the defaults, so older and newer versions of the app read each other's files.
 */
object ProjectFile {
    const val VERSION = 1

    fun write(p: Project): String = obj(
        "toma" to VERSION, "width" to p.width, "height" to p.height, "fps" to p.fps, "background" to p.background,
        "clips" to p.clips.map { c -> obj("source" to c.source, "in" to c.sourceIn, "out" to c.sourceOut, "speed" to c.speed,
            "volume" to c.volume, "audio" to c.hasAudio, "still" to c.still) },
        "texts" to p.texts.map { t -> obj("text" to t.text, "start" to t.start, "duration" to t.duration, "x" to t.x, "y" to t.y,
            "size" to t.size, "color" to t.color, "outline" to t.outline) },
        "sounds" to p.sounds.map { s -> obj("source" to s.source, "start" to s.start, "in" to s.sourceIn, "duration" to s.duration,
            "volume" to s.volume, "fade" to s.fade) },
    ).toJson()

    @Suppress("UNCHECKED_CAST")
    fun read(json: String): Project {
        val m = Parser(json).value() as? Map<String, Any?> ?: error("not a Toma project")
        require(m.containsKey("toma")) { "not a Toma project" }
        val d = Project()
        fun Map<String, Any?>.l(k: String, def: Long) = (this[k] as? Number)?.toLong() ?: def
        fun Map<String, Any?>.i(k: String, def: Int) = (this[k] as? Number)?.toInt() ?: def
        fun Map<String, Any?>.d(k: String, def: Double) = (this[k] as? Number)?.toDouble() ?: def
        fun Map<String, Any?>.b(k: String, def: Boolean) = this[k] as? Boolean ?: def
        fun Map<String, Any?>.s(k: String) = this[k] as? String ?: ""
        fun list(k: String) = (m[k] as? List<*>)?.filterIsInstance<Map<String, Any?>>() ?: emptyList()
        return Project(
            width = m.i("width", d.width), height = m.i("height", d.height), fps = m.i("fps", d.fps), background = m.i("background", d.background),
            clips = list("clips").mapNotNull { c -> runCatching {
                Clip(c.s("source"), c.l("in", 0), c.l("out", 0), c.d("speed", 1.0).coerceIn(0.25, 4.0), c.d("volume", 1.0), c.b("audio", true), c.b("still", false))
            }.getOrNull() },
            texts = list("texts").map { t -> TextItem(t.s("text"), t.l("start", 0), t.l("duration", 2000), t.d("x", 0.5), t.d("y", 0.8),
                t.d("size", 0.05), t.i("color", 0xFFFFFF), t.b("outline", true)) },
            sounds = list("sounds").map { s -> Sound(s.s("source"), s.l("start", 0), s.l("in", 0), s.l("duration", 0), s.d("volume", 1.0), s.l("fade", 0)) },
        )
    }

    private class Obj(val pairs: List<Pair<String, Any?>>)
    private fun obj(vararg p: Pair<String, Any?>) = Obj(p.toList())

    private fun Any?.toJson(): String = when (this) {
        null -> "null"
        is Obj -> pairs.joinToString(",", "{", "}") { (k, v) -> str(k) + ":" + v.toJson() }
        is List<*> -> joinToString(",", "[", "]") { it.toJson() }
        is String -> str(this)
        is Double -> if (isFinite()) toString() else "0"
        else -> toString()
    }

    private fun str(s: String): String {
        val b = StringBuilder("\"")
        for (ch in s) when {
            ch == '"' -> b.append("\\\"")
            ch == '\\' -> b.append("\\\\")
            ch == '\n' -> b.append("\\n")
            ch < ' ' -> b.append("\\u%04x".format(ch.code))
            else -> b.append(ch)
        }
        return b.append('"').toString()
    }

    private class Parser(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? {
            ws()
            require(i < s.length) { "unexpected end" }
            return when (s[i]) {
                '{' -> { i++; val m = LinkedHashMap<String, Any?>(); ws()
                    if (s[i] == '}') { i++; return m }
                    while (true) { ws(); val k = string(); ws(); expect(':'); m[k] = value(); ws()
                        if (s[i] == ',') i++ else { expect('}'); return m } } }
                '[' -> { i++; val l = ArrayList<Any?>(); ws()
                    if (s[i] == ']') { i++; return l }
                    while (true) { l += value(); ws(); if (s[i] == ',') i++ else { expect(']'); return l } } }
                '"' -> string()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", null)
                else -> number()
            }
        }
        fun expect(c: Char) { require(i < s.length && s[i] == c) { "expected $c at $i" }; i++ }
        fun word(w: String, v: Any?): Any? { require(s.startsWith(w, i)) { "bad word at $i" }; i += w.length; return v }
        fun number(): Number {
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] in "-+.eE")) i++
            val t = s.substring(st, i)
            return t.toLongOrNull() ?: t.toDoubleOrNull() ?: error("bad number at $st")
        }
        fun string(): String {
            expect('"')
            val b = StringBuilder()
            while (true) {
                require(i < s.length) { "unterminated text" }
                val c = s[i++]
                when (c) {
                    '"' -> return b.toString()
                    '\\' -> when (val e = s[i++]) {
                        'n' -> b.append('\n'); 't' -> b.append('\t'); 'r' -> b.append('\r'); 'b' -> b.append('\b'); 'f' -> b.append('\u000c')
                        'u' -> { b.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> b.append(e)
                    }
                    else -> b.append(c)
                }
            }
        }
    }
}
