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

    /** a project file is a few KB; anything far bigger is not one of ours (and is never read whole into memory) */
    const val MAX_BYTES = 2_000_000L
    const val MAX_CLIPS = 1000
    const val MAX_TEXTS = 500
    const val MAX_SOUNDS = 200
    const val MAX_TEXT = 2000
    private const val DAY = 86_400_000L

    /**
     * Whether [source] names a file on this device, as our own pickers give them: an absolute path (`C:\...`, `/...`)
     * or an Android `content://` address. Anything else (a web address, a `\\server\share` or `//server` path, another
     * scheme such as `concat:` or `subfile:`, an argument-like `-x`) would make opening a project someone handed over
     * reach the network or another machine, so it is never opened (safety audit TM-1, 2026-11-24).
     */
    fun localSource(source: String): Boolean {
        if (source.isBlank() || source.length > 4096 || source.any { it < ' ' }) return false
        if (source.startsWith("content://")) return true
        // Android's copy of a shared photo or video (U-M21) is file:///data/...: a local absolute path written as an
        // address; file://host/... (another machine) and file:////... fall to the checks below and are refused
        if (source.startsWith("file:///")) return localSource(source.removePrefix("file://"))
        if (source.startsWith("\\\\") || source.startsWith("//") || source.startsWith("\\/") || source.startsWith("/\\")) return false
        if (Regex("^[A-Za-z]:[\\\\/]").containsMatchIn(source)) return true
        if (Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(source)) return false
        return source.startsWith("/")
    }

    /** a read project, and how many clips/sounds were left out because they didn't name a file on this device */
    class Read(val project: Project, val leftOut: Int)

    fun read(json: String): Project = readChecked(json).project

    /**
     * Reads a project, whoever made it: every value is kept inside the editor's own ranges, counts and sizes are
     * capped, and sources that aren't files on this device are left out (safety audit TM-1 + TM-3, 2026-11-24). The
     * autosave goes through here too, so a bad file can never make the app fail on every start.
     */
    @Suppress("UNCHECKED_CAST")
    fun readChecked(json: String): Read {
        require(json.length <= MAX_BYTES) { "not a Toma project" }
        val m = Parser(json).value() as? Map<String, Any?> ?: error("not a Toma project")
        require(m.containsKey("toma")) { "not a Toma project" }
        val d = Project()
        fun Double.ok(def: Double) = if (isFinite()) this else def
        fun Map<String, Any?>.l(k: String, def: Long) = (this[k] as? Number)?.toDouble()?.ok(def.toDouble())?.coerceIn(0.0, DAY.toDouble())?.toLong() ?: def
        fun Map<String, Any?>.i(k: String, def: Int) = (this[k] as? Number)?.toLong()?.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())?.toInt() ?: def
        fun Map<String, Any?>.d(k: String, def: Double, lo: Double, hi: Double) = ((this[k] as? Number)?.toDouble()?.ok(def) ?: def).coerceIn(lo, hi)
        fun Map<String, Any?>.b(k: String, def: Boolean) = this[k] as? Boolean ?: def
        fun Map<String, Any?>.s(k: String) = this[k] as? String ?: ""
        fun list(k: String) = (m[k] as? List<*>)?.filterIsInstance<Map<String, Any?>>() ?: emptyList()
        var leftOut = 0
        fun local(s: String) = localSource(s).also { if (!it) leftOut++ }
        // the frame is one of the shapes the editor offers; anything else takes the default
        val w = m.i("width", d.width); val h = m.i("height", d.height)
        val (fw, fh) = if (Project.RATIOS.any { it.second == (w to h) }) w to h else d.width to d.height
        val clips = list("clips").take(MAX_CLIPS).mapNotNull { c -> runCatching {
            val src = c.s("source")
            if (!local(src)) return@runCatching null
            val a = c.l("in", 0)
            Clip(src, a, c.l("out", 0).coerceAtMost(a + DAY), c.d("speed", 1.0, 0.25, 4.0), c.d("volume", 1.0, 0.0, 2.0), c.b("audio", true), c.b("still", false))
        }.getOrNull() }
        return Read(Project(
            width = fw, height = fh, fps = m.i("fps", d.fps).coerceIn(24, 60), background = m.i("background", d.background) and 0xFFFFFF,
            clips = clips,
            texts = list("texts").take(MAX_TEXTS).map { t -> TextItem(t.s("text").take(MAX_TEXT), t.l("start", 0), t.l("duration", 2000).coerceAtLeast(100),
                t.d("x", 0.5, 0.0, 1.0), t.d("y", 0.8, 0.0, 1.0), t.d("size", 0.05, 0.02, 0.2), t.i("color", 0xFFFFFF) and 0xFFFFFF, t.b("outline", true)) },
            sounds = list("sounds").take(MAX_SOUNDS).filter { local(it.s("source")) }.map { s ->
                Sound(s.s("source"), s.l("start", 0), s.l("in", 0), s.l("duration", 0), s.d("volume", 1.0, 0.0, 2.0), s.l("fade", 0).coerceAtMost(5000)) },
        ), leftOut)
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
        /** [depth]: our files nest 3 deep; a much deeper file is not ours (and must not exhaust the stack) */
        fun value(depth: Int = 0): Any? {
            ws()
            require(i < s.length) { "unexpected end" }
            require(depth <= 16) { "too deep at $i" }
            return when (s[i]) {
                '{' -> { i++; val m = LinkedHashMap<String, Any?>(); ws()
                    require(i < s.length) { "unexpected end" }
                    if (s[i] == '}') { i++; return m }
                    while (true) { ws(); val k = string(); ws(); expect(':'); m[k] = value(depth + 1); ws()
                        require(i < s.length) { "unexpected end" }
                        if (s[i] == ',') i++ else { expect('}'); return m } } }
                '[' -> { i++; val l = ArrayList<Any?>(); ws()
                    require(i < s.length) { "unexpected end" }
                    if (s[i] == ']') { i++; return l }
                    while (true) { l += value(depth + 1); ws(); require(i < s.length) { "unexpected end" }
                        if (s[i] == ',') i++ else { expect(']'); return l } } }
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
