package io.github.markusklier.handheldatlas

/**
 * Pure text changes for the OpenMW config files (no Android, no device access – tested on the JVM, OpenMwFilesTest).
 * settings.cfg: only the given keys change, everything else stays as it is (comments, order, other sections).
 * openmw.cfg: data=/content=/groundcover=/fallback= come from the profile; the game data path and all other lines stay.
 * Plugins that lie in the profile's folders but are not part of it are written switched off (`;content=…`): the
 * OpenMW-DS launcher switches on every plugin of an enabled data folder that has no content line at all, but leaves a
 * `;content=` entry alone (SimplifiedLauncher.unregisteredContent, seen on the Thor 28.11.2026).
 */
object OpenMwFiles {
    const val GAME_DATA = "<Morrowind Data Files>"
    val CFG_KEYS = listOf("data", "content", "groundcover", "fallback")
    /** What the OpenMW engine loads from content= (same set as the OpenMW-DS launcher scans). */
    val PLUGIN_EXTENSIONS = setOf("esm", "esp", "omwgame", "omwaddon", "omwscripts")
    private val SECTION = Regex("^\\[(.+)]$")

    private fun lines(text: String): MutableList<String> = text.replace("\r\n", "\n").split("\n").toMutableList()

    /** settings.cfg with only the given keys set (all occurrences); missing keys go to the end of their section. */
    fun mergeSettings(text: String, settings: Map<String, Map<String, String>>): String {
        val out = ArrayList<String>()
        val seen = HashSet<Pair<String, String>>()
        val sectionEnd = LinkedHashMap<String, Int>()   // section → index after its last non-empty line
        var section: String? = null
        for (line in lines(text)) {
            val t = line.trim()
            val m = SECTION.find(t)
            if (m != null) {
                section = m.groupValues[1].trim()
                out.add(line)
                sectionEnd[section] = out.size
                continue
            }
            val sec = section
            if (sec != null && !t.startsWith("#") && t.contains("=")) {
                val key = t.substringBefore("=").trim()
                val want = settings[sec]?.get(key)
                if (want != null) {
                    out.add("$key = $want")
                    seen.add(sec to key)
                    sectionEnd[sec] = out.size
                    continue
                }
            }
            out.add(line)
            if (sec != null && t.isNotEmpty() && !t.startsWith("#")) sectionEnd[sec] = out.size
        }
        // keys that are not in the file yet: after the last line of their section, new sections at the end
        val inserts = ArrayList<Pair<Int, List<String>>>()
        val newSections = ArrayList<String>()
        for ((sec, kv) in settings) {
            val missing = kv.filterKeys { (sec to it) !in seen }.map { (k, v) -> "$k = $v" }
            if (missing.isEmpty()) continue
            val at = sectionEnd[sec]
            if (at != null) inserts.add(at to missing) else { newSections.add("[$sec]"); newSections.addAll(missing) }
        }
        for ((at, add) in inserts.sortedByDescending { it.first }) out.addAll(at, add)
        if (newSections.isNotEmpty()) {
            val tail = trailingBlank(out)
            if (tail > 0 && out[tail - 1].isNotBlank()) newSections.add(0, "")
            out.addAll(tail, newSections)
        }
        return out.joinToString("\n")
    }

    /** Index where trailing empty lines start (the file's final newline stays at the end). */
    private fun trailingBlank(out: List<String>): Int {
        var i = out.size
        while (i > 0 && out[i - 1].isBlank()) i--
        return i
    }

    private fun keyOf(line: String): String? {
        val t = line.trim()
        if (t.startsWith("#") || !t.contains("=")) return null
        return t.substringBefore("=").trim()
    }

    /** Key of a managed line, also when switched off by the launcher (`;content=…`, `;data=…`). */
    private fun managedKey(line: String): String? {
        val k = keyOf(line.trim().removePrefix(";")) ?: return null
        return if (k in CFG_KEYS) k else null
    }

    /** Value of a data= line without quotes (OpenMW escapes with &). */
    fun dataPath(line: String): String {
        val v = line.trim().substringAfter("=").trim()
        if (v.length >= 2 && v.startsWith("\"") && v.endsWith("\"")) return v.substring(1, v.length - 1).replace("&\"", "\"").replace("&&", "&")
        return v
    }

    /** The data= line of the game data (the only one outside [modsRoot]). Throws with a German message otherwise. */
    fun gameDataLine(text: String, modsRoot: String): String {
        val outside = lines(text).filter { keyOf(it) == "data" && !dataPath(it).startsWith(modsRoot) }
        require(outside.isNotEmpty()) { "openmw.cfg nennt keinen Spieldaten-Ordner (data=…/Data Files)" }
        require(outside.size == 1) {
            "openmw.cfg nennt mehrere Ordner außerhalb von Mods/ (" + outside.joinToString(", ") { dataPath(it) } +
                ") – Atlas weiß nicht, welcher die Spieldaten sind"
        }
        return outside[0].trim()
    }

    /** Plugins among [files] (names in the profile's data folders) that the profile does not load. */
    fun offPlugins(cfg: Map<String, List<String>>, files: Collection<String>): List<String> {
        val known = ((cfg["content"] ?: emptyList()) + (cfg["groundcover"] ?: emptyList())).map { it.lowercase() }.toHashSet()
        return files.filter { it.substringAfterLast('.', "").lowercase() in PLUGIN_EXTENSIONS && it == it.trim() && it.isNotBlank() }
            .sorted().filter { known.add(it.lowercase()) }
    }

    /**
     * openmw.cfg with the profile's lists; [root] is the OpenMW-DS folder the relative "Mods/…" entries belong to,
     * [files] the plugin files found in the profile's data folders (switched off unless the profile loads them).
     */
    fun mergeOpenMw(text: String, cfg: Map<String, List<String>>, root: String, files: Collection<String> = emptyList()): String {
        val game = gameDataLine(text, "$root/Mods/")
        val blocks = CFG_KEYS.associateWith { k ->
            (cfg[k] ?: emptyList()).map { v ->
                when {
                    k == "data" && v == GAME_DATA -> game
                    k == "data" -> "data=\"$root/$v\""
                    else -> "$k=$v"
                }
            } + if (k == "content") offPlugins(cfg, files).map { ";content=$it" } else emptyList()
        }
        val out = ArrayList<String>()
        val placed = HashSet<String>()
        for (line in lines(text)) {
            val k = managedKey(line)
            if (k != null) {
                if (placed.add(k)) out.addAll(blocks.getValue(k))
                continue
            }
            out.add(line)
        }
        val missing = CFG_KEYS.filter { it !in placed }.flatMap { blocks.getValue(it) }
        if (missing.isNotEmpty()) out.addAll(trailingBlank(out), missing)
        return out.joinToString("\n")
    }

    /** All data folders a profile needs, relative to the OpenMW-DS folder (without the game data placeholder). */
    fun modDirs(cfg: Map<String, List<String>>): List<String> = (cfg["data"] ?: emptyList()).filter { it != GAME_DATA }
}
