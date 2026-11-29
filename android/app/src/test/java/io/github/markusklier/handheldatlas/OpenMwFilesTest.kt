package io.github.markusklier.handheldatlas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenMwFilesTest {
    private val root = "/storage/emulated/0/OpenMW-DS"
    private val game = "data=\"/storage/emulated/0/Documents/Steam Library DroidDeck/steamapps/common/Morrowind/Data Files\""

    private val openmw = listOf(
        game,
        "data=\"$root/Mods/patch-for-purists\"",
        "data=\"$root/Mods/tr/00 Core\"",
        "content=Morrowind.esm",
        "content=TR_Mainland.esm",
        "fallback=Weather_Clear_Cloud_Speed,0.25",
        "groundcover=Rem_AC.esp",
        "skip-menu=1",
        "",
    ).joinToString("\n")

    private val settings = """
        [Video]
        framerate limit = 60
        # Maximum rendering framerate.

        resolution y = 1080

        [Shadows]
        enable shadows = false
        # Enable or disable shadows.
        maximum shadow map distance = 8192

        [Input]
        grab cursor = true

    """.trimIndent()

    private val akku = mapOf(
        "data" to listOf(OpenMwFiles.GAME_DATA, "Mods/patch-for-purists", "Mods/tr/00 Core", "Mods/remiros/00 Core OpenMW"),
        "content" to listOf("Morrowind.esm", "Tribunal.esm", "TR_Mainland.esm"),
        "groundcover" to listOf("Rem_AC.esp", "Rem_AI.esp"),
        "fallback" to listOf("Weather_Clear_Cloud_Speed,0.25"),
    )
    private val qualitaet = akku + mapOf(
        "data" to akku.getValue("data") + "Mods/plus/tlad",
        "content" to akku.getValue("content") + "True_Lights_And_Darkness_1.1.esp",
    )

    @Test
    fun settingsChangeOnlyTheGivenKeys() {
        val out = OpenMwFiles.mergeSettings(settings, mapOf("Video" to mapOf("framerate limit" to "40"),
            "Shadows" to mapOf("enable shadows" to "true", "player shadows" to "true")))
        assertTrue(out.contains("framerate limit = 40\n# Maximum rendering framerate."))
        assertTrue(out.contains("resolution y = 1080"))
        assertTrue(out.contains("enable shadows = true\n# Enable or disable shadows.\nmaximum shadow map distance = 8192\nplayer shadows = true\n"))
        assertTrue(out.contains("[Input]\ngrab cursor = true\n"))
        assertTrue(out.endsWith("\n"))
        assertEquals(settings.lines().size + 1, out.lines().size)
    }

    @Test
    fun settingsMissingSectionGoesToTheEndAndApplyingTwiceChangesNothing() {
        val want = mapOf("Water" to mapOf("refraction" to "true"), "Video" to mapOf("framerate limit" to "60"))
        val once = OpenMwFiles.mergeSettings(settings, want)
        assertTrue(once.endsWith("grab cursor = true\n\n[Water]\nrefraction = true\n"))
        assertEquals(once, OpenMwFiles.mergeSettings(once, want))
        assertEquals(settings, OpenMwFiles.mergeSettings(settings, mapOf("Video" to mapOf("framerate limit" to "60"))))
    }

    @Test
    fun openmwKeepsGameDataAndOtherLines() {
        val out = OpenMwFiles.mergeOpenMw(openmw, akku, root)
        val lines = out.lines()
        assertEquals(game, lines[0])
        assertTrue(lines.contains("data=\"$root/Mods/remiros/00 Core OpenMW\""))
        assertEquals(listOf("content=Morrowind.esm", "content=Tribunal.esm", "content=TR_Mainland.esm"), lines.filter { it.startsWith("content=") })
        assertEquals(2, lines.count { it.startsWith("groundcover=") })
        assertTrue(lines.contains("skip-menu=1"))
        assertTrue(out.endsWith("skip-menu=1\n"))
        // fallback stays where it was (before groundcover)
        assertTrue(lines.indexOf("fallback=Weather_Clear_Cloud_Speed,0.25") < lines.indexOf("groundcover=Rem_AC.esp"))
    }

    @Test
    fun switchingProfilesIsReversible() {
        val a = OpenMwFiles.mergeOpenMw(openmw, akku, root)
        val q = OpenMwFiles.mergeOpenMw(a, qualitaet, root)
        assertTrue(q.contains("content=True_Lights_And_Darkness_1.1.esp"))
        assertEquals(a, OpenMwFiles.mergeOpenMw(q, akku, root))
        assertEquals(a, OpenMwFiles.mergeOpenMw(a, akku, root))
        assertFalse(a == q)
    }

    @Test
    fun missingListsAreAppended() {
        val bare = "$game\ncontent=Morrowind.esm\n"
        val out = OpenMwFiles.mergeOpenMw(bare, akku, root)
        assertTrue(out.endsWith("fallback=Weather_Clear_Cloud_Speed,0.25\n") || out.contains("groundcover=Rem_AI.esp"))
        assertEquals(1, out.lines().count { it == "groundcover=Rem_AC.esp" })
        assertEquals(out, OpenMwFiles.mergeOpenMw(out, akku, root))
    }

    @Test
    fun unusedPluginsAreSwitchedOffSoTheLauncherLeavesThem() {
        // the OpenMW-DS launcher switches on every plugin of a data folder without any content line (seen 28.11.2026)
        val files = listOf("Morrowind.esm", "Tribunal.esm", "TR_Mainland.esm", "GITD_Telvanni_Dormers_NoUvirith.ESP",
            "Rem_AC.esp", "readme.txt", "GITD_WL_RR_Interiors.esp", "Rem_AI.esp")
        val launcherWrote = openmw.replace("content=TR_Mainland.esm\n", "content=TR_Mainland.esm\ncontent=GITD_WL_RR_Interiors.esp\n;content=Old.esp\n")
        val out = OpenMwFiles.mergeOpenMw(launcherWrote, akku, root, files)
        val content = out.lines().filter { it.trimStart(';').startsWith("content=") }
        assertEquals(listOf("content=Morrowind.esm", "content=Tribunal.esm", "content=TR_Mainland.esm",
            ";content=GITD_Telvanni_Dormers_NoUvirith.ESP", ";content=GITD_WL_RR_Interiors.esp"), content)
        assertEquals(out, OpenMwFiles.mergeOpenMw(out, akku, root, files))
        // a switched-off data folder is not taken for the game data
        assertEquals(game, OpenMwFiles.gameDataLine(";data=\"/x/Other Files\"\n$out", "$root/Mods/"))
    }

    @Test
    fun gameDataMustBeClear() {
        fun fails(text: String): String? = try { OpenMwFiles.mergeOpenMw(text, akku, root); null } catch (e: IllegalArgumentException) { e.message }
        assertTrue(fails("data=\"$root/Mods/tr/00 Core\"\ncontent=Morrowind.esm\n")!!.contains("keinen Spieldaten-Ordner"))
        assertTrue(fails("$game\ndata=\"$root/werkstatt/messfahrt\"\n")!!.contains("mehrere Ordner"))
        assertEquals("/a & b/Data Files", OpenMwFiles.dataPath("data=\"/a && b/Data Files\""))
    }
}
