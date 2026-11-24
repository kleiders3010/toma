package com.jurisgames.toma.ui

import com.jurisgames.toma.model.Project
import com.jurisgames.toma.model.ProjectFile
import java.io.File

/**
 * Every video being made is its own project file in the app's folder (`projects/<id>.toma`), saved after every
 * change. "New" starts another one and "Open" picks one of them, so making a second video never loses the first
 * (UX review U-M1/U-M2, APP-RULES 203). The one being edited is [current].
 */
class Projects(appFiles: File) {
    val dir = File(appFiles, "projects")
    var current: File; private set

    /** one project in the list: [modified] is when it was last changed (ms since 1970) */
    data class Entry(val file: File, val project: Project, val modified: Long)

    init {
        dir.mkdirs()
        // 1.0.0 and 1.0.1 kept one project in current.toma: it becomes the first one of the list
        val old = File(appFiles, "current.toma")
        if (old.exists()) {
            val to = fresh()
            if (runCatching { old.copyTo(to); old.delete() }.isFailure) to.delete()
        }
        current = list(withEmpty = true).firstOrNull()?.file ?: fresh()
        // projects that were left with nothing in them are not kept (only the one opened now)
        dir.listFiles()?.filter { it != current && it.name.endsWith(".toma") && read(it)?.empty() == true }?.forEach { it.delete() }
    }

    /** a new file name that isn't used yet */
    private fun fresh(): File {
        var t = System.currentTimeMillis()
        while (File(dir, "$t.toma").exists()) t++
        return File(dir, "$t.toma")
    }

    /** checked like any opened file (ProjectFile.readChecked), so a bad project can't break every start */
    fun read(f: File = current): Project? =
        runCatching { require(f.length() <= ProjectFile.MAX_BYTES); ProjectFile.read(f.readText()) }.getOrNull()

    fun write(p: Project) { write(current, p) }

    private fun write(f: File, p: Project) = runCatching {
        dir.mkdirs()
        val tmp = File(dir, f.name + ".part")
        tmp.writeText(ProjectFile.write(p))
        java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    /** newest first; projects with nothing in them are left out unless [withEmpty] */
    fun list(withEmpty: Boolean = false): List<Entry> =
        (dir.listFiles() ?: emptyArray()).filter { it.name.endsWith(".toma") }
            .mapNotNull { f -> read(f)?.let { Entry(f, it, f.lastModified()) } }
            .filter { withEmpty || !it.project.empty() || it.file == current }
            .sortedByDescending { it.modified }

    /** a new empty project becomes the current one (an empty current one is simply reused); the old one stays */
    fun startNew(): Project {
        // a file that can't be read is kept as it is too (never written over)
        if (current.exists() && read()?.empty() != true) current = fresh()
        write(Project())
        return Project()
    }

    /** a project of the list becomes the current one */
    fun open(f: File): Project? = read(f)?.also { current = f }

    /** a project handed over (a .toma file) is added to the list as a new one and becomes the current one */
    fun add(p: Project): Project { current = fresh(); write(p); return p }

    /** removes a project that isn't the one open now */
    fun delete(f: File): Boolean = f != current && f.parentFile == dir && f.delete()
}

/** nothing has been added yet */
fun Project.empty() = clips.isEmpty() && texts.isEmpty() && sounds.isEmpty()
