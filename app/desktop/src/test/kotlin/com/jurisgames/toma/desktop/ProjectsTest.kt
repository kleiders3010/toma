package com.jurisgames.toma.desktop

import com.jurisgames.toma.model.Clip
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.model.ProjectFile
import com.jurisgames.toma.ui.ExportErrors
import com.jurisgames.toma.ui.Projects
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** U-M1/U-M2 (APP-RULES 203/204): New and Open never lose a project; the old single file is carried over. */
class ProjectsTest {
    private fun home() = Files.createTempDirectory("toma-projects").toFile()
    private val birthday = Project(clips = listOf(Clip("C:/v/birthday.mp4", 0, 4000)))

    @Test fun newKeepsTheProjectBeingEdited() {
        val s = Projects(home())
        s.write(birthday)
        val first = s.current
        s.startNew()
        assertNotEquals(first, s.current, "a new project is a new file")
        val all = s.list()
        assertEquals(2, all.size) // pinned: the birthday video and the new empty one (the open one is listed even when empty)
        assertEquals(birthday, s.read(first), "the first project is still there, unchanged")
        assertEquals(birthday, s.open(first))
        assertEquals(first, s.current)
    }

    @Test fun anEmptyProjectIsReusedNotPiledUp() {
        val s = Projects(home())
        val first = s.current
        s.startNew(); s.startNew()
        assertEquals(first, s.current, "New on an empty project doesn't make another file")
        assertEquals(1, s.dir.listFiles()!!.count { it.name.endsWith(".toma") }) // pinned: one empty project, never a pile
    }

    @Test fun aHandedOverFileBecomesANewProject() {
        val s = Projects(home())
        s.write(birthday)
        val first = s.current
        val school = Project(clips = listOf(Clip("C:/v/school.mp4", 0, 2000)))
        s.add(school)
        assertNotEquals(first, s.current)
        assertEquals(birthday, s.read(first), "opening a file never writes over the open project")
        assertEquals(setOf(birthday, school), s.list().map { it.project }.toSet())
    }

    @Test fun onlyAProjectThatIsntOpenCanBeDeleted() {
        val s = Projects(home())
        s.write(birthday)
        val first = s.current
        s.startNew()
        assertFalse(s.delete(s.current), "the open project can't be deleted")
        assertTrue(s.delete(first))
        assertFalse(first.exists())
        assertFalse(s.delete(File(s.dir.parentFile, "elsewhere.toma")), "nothing outside the projects folder")
    }

    @Test fun theOldSingleProjectIsCarriedOver() {
        val h = home()
        File(h, "current.toma").writeText(ProjectFile.write(birthday))
        val s = Projects(h)
        assertFalse(File(h, "current.toma").exists())
        assertEquals(birthday, s.read(), "1.0.1's project opens as the current one")
    }

    @Test fun exportErrorsAreToldInPlainWords() {
        // pinned: real engine texts (Media3 error code names, ffmpeg log lines) and the reason each one is shown as
        val cases = mapOf(
            "ERROR_CODE_DECODER_INIT_FAILED: Decoder init failed: c2.android.hevc.decoder" to ExportErrors.Why.Unreadable,
            "ERROR_CODE_IO_FILE_NOT_FOUND: open failed: ENOENT" to ExportErrors.Why.Missing,
            "C:/v/a.mp4: No such file or directory" to ExportErrors.Why.Missing,
            "av_interleaved_write_frame(): No space left on device" to ExportErrors.Why.Space,
            "D:/out.part.mp4: Permission denied" to ExportErrors.Why.NotAllowed,
            "C:/v/a.mp4: Invalid data found when processing input" to ExportErrors.Why.Unreadable,
            "ERROR_CODE_ENCODER_INIT_FAILED: Encoder init failed" to ExportErrors.Why.Encoder,
            "ffmpeg 1" to ExportErrors.Why.Other,
        )
        cases.forEach { (raw, why) -> assertEquals(why, ExportErrors.why(raw), raw) }
        ExportErrors.Why.entries.forEach { assertFalse(it.words.contains("ERROR_CODE") || it.words.contains("ffmpeg"), "no engine words: ${it.words}") }
    }
}
