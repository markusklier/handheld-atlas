package io.github.markusklier.handheldatlas

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.Settings
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Profile switch for OpenMW-DS (Morrowind, recipe data/setup/recipes/morrowind.json, docs/SETUP.md).
 * `profileState` only reads (ready check); `profileApply` backs up the config, then changes it and sets display and fan.
 *
 * Hard limits live here, not in the page: only the settings.cfg keys in [SETTINGS]; in openmw.cfg only
 * data=/content=/groundcover=/fallback= (the game data path stays); fan only [FAN_MODES] (never off); display only
 * [DISPLAY_RATES]; no clock changes, no temperature or system files. Paths from the page must lie under [ROOT]/Mods/.
 * Files go through Shizuku (shell rights, Atlas itself has no storage access).
 */
object GameProfile {
    const val PACKAGE = "org.openmw.ds"
    const val ROOT = "/storage/emulated/0/OpenMW-DS"
    private const val CONFIG = "$ROOT/config"
    private const val OPENMW_CFG = "$CONFIG/openmw.cfg"
    private const val SETTINGS_CFG = "$CONFIG/settings.cfg"
    private const val BACKUPS = "$CONFIG/atlas-sicherung"
    private const val MARKER = "$CONFIG/atlas-profil.json"
    const val GAME_DATA = "<Morrowind Data Files>"
    /**
     * The game is running while its engine window exists. The process alone says nothing: Android keeps it cached
     * after the launcher closes, and only the engine writes settings.cfg back on exit.
     */
    private const val ENGINE_RUNNING = "dumpsys activity activities | grep -c 'org.openmw.ds/org.openmw.EngineActivity'"

    /** settings.cfg keys Atlas may change – the same list as OPENMW_SETTINGS in scripts/setup.py (a test compares them). */
    val SETTINGS: Map<String, Set<String>> = mapOf(
        "Video" to setOf("framerate limit"),
        "Terrain" to setOf("object paging min size"),
        "Shaders" to setOf("clamp lighting", "force per pixel lighting", "lighting method", "soft particles", "weather particle occlusion",
            "auto use terrain specular maps", "auto use terrain normal maps", "auto use object specular maps", "auto use object normal maps"),
        "Fog" to setOf("sky blending", "exponential fog", "radial fog"),
        "Cells" to setOf("preload fast travel"),
        "Shadows" to setOf("enable shadows", "player shadows", "actor shadows", "object shadows", "maximum shadow map distance"),
        "Water" to setOf("refraction", "reflection detail", "rain ripple detail"),
    )

    /** AYN fan level (settings system fan_mode). 0 = off is deliberately missing; 5 = Sports is not needed. */
    val FAN_MODES: Map<Int, String> = mapOf(1 to "Quiet", 4 to "Smart")

    /** Display rate → value for min_refresh_rate and peak_refresh_rate (only both together switch, tested 28.11.2026). */
    val DISPLAY_RATES: Map<Int, String> = mapOf(120 to "120.00001")

    private val ID = Regex("^[a-z0-9][a-z0-9-]{0,40}$")
    private val VALUE = Regex("^[A-Za-z0-9 ._-]{1,40}$")
    private val MOD_DIR = Regex("^Mods/[^\\x00-\\x1f\"\\\\&]{1,200}$")
    private val PLUGIN = Regex("^[^/\\\\\\x00-\\x1f\"]{1,120}\\.(esm|esp|omwaddon|omwscripts|omwgame)$", RegexOption.IGNORE_CASE)
    private val FALLBACK = Regex("^[A-Za-z0-9_]{1,80},[^\\x00-\\x1f\"]{0,80}$")

    class Profile(
        val id: String, val name: String,
        val settings: Map<String, Map<String, String>>,
        val cfg: Map<String, List<String>>,
        val fan: Int?, val hz: Int?,
    )

    /** Checks a profile from the page against the hard limits; throws with a German message. */
    fun parse(p: JSONObject): Profile {
        val id = p.optString("id")
        require(ID.matches(id)) { "Profil-ID ungültig" }
        val name = p.optString("name", id).replace(Regex("[\\x00-\\x1f\"\\\\]"), "").take(40)
        val settings = LinkedHashMap<String, Map<String, String>>()
        val sj = p.optJSONObject("settings") ?: JSONObject()
        for (sec in sj.keys()) {
            val allowed = SETTINGS[sec] ?: throw IllegalArgumentException("Abschnitt [$sec] darf Atlas nicht ändern")
            val kv = LinkedHashMap<String, String>()
            val o = sj.getJSONObject(sec)
            for (k in o.keys()) {
                require(k in allowed) { "[$sec] $k darf Atlas nicht ändern" }
                val v = o.get(k).toString()
                require(VALUE.matches(v)) { "[$sec] $k: Wert ungültig" }
                kv[k] = v
            }
            settings[sec] = kv
        }
        val cj = p.optJSONObject("openmwCfg") ?: throw IllegalArgumentException("Profil ohne openmw.cfg-Listen")
        for (k in cj.keys()) require(k in OpenMwFiles.CFG_KEYS) { "openmw.cfg: $k= darf Atlas nicht ändern" }
        val cfg = LinkedHashMap<String, List<String>>()
        for (k in OpenMwFiles.CFG_KEYS) {
            val arr = cj.optJSONArray(k) ?: JSONArray()
            val list = (0 until arr.length()).map { arr.getString(it) }
            require(list.toSet().size == list.size) { "openmw.cfg: $k= doppelt" }
            for (v in list) {
                val ok = when (k) {
                    "data" -> v == GAME_DATA || (MOD_DIR.matches(v) && ".." !in v.split("/") && !v.endsWith("/"))
                    "fallback" -> FALLBACK.matches(v)
                    else -> PLUGIN.matches(v)
                }
                require(ok) { "openmw.cfg: $k=$v ungültig" }
            }
            cfg[k] = list
        }
        require(cfg.getValue("data").firstOrNull() == GAME_DATA && cfg.getValue("data").count { it == GAME_DATA } == 1) {
            "openmw.cfg: Spieldaten-Ordner fehlt im Profil"
        }
        val fan = p.optJSONObject("ayn")?.let { if (it.has("fanModeValue")) it.getInt("fanModeValue") else null }
        require(fan == null || fan in FAN_MODES) { "Lüfterstufe $fan ist nicht erlaubt" }
        val hz = if (p.has("displayHz")) p.getInt("displayHz") else null
        require(hz == null || hz in DISPLAY_RATES) { "Bildwiederholrate $hz Hz ist nicht erlaubt" }
        return Profile(id, name, settings, cfg, fan, hz)
    }

    private fun q(s: String) = Shell.quote(s)

    private fun sh(cmd: String, timeoutMs: Int = 15_000) = Shell.exec(cmd, timeoutMs)

    /** File content through the shell, null when it does not exist. */
    private fun readFile(path: String): String? {
        val out = sh("if [ -f ${q(path)} ]; then echo @@ok; cat ${q(path)}; else echo @@missing; fi")
        if (!out.startsWith("@@ok\n")) return null
        return out.substring(5)
    }

    /** File names (no folders) directly in each of [dirs] – one shell call. */
    private fun listFiles(dirs: List<String>): Map<String, List<String>> {
        if (dirs.isEmpty()) return emptyMap()
        val out = sh("for d in ${dirs.joinToString(" ") { q(it) }}; do echo \"@@\$d\"; find \"\$d\" -maxdepth 1 -type f 2>/dev/null; done", 20_000)
        return sections(out).mapValues { (_, l) -> l.filter { it.isNotBlank() }.map { it.substringAfterLast('/') } }
    }

    /** Plugin files in the folders of a profile (game data folder + its Mods/ folders), for the `;content=` entries. */
    private fun pluginFiles(prof: Profile, gamePath: String, listing: Map<String, List<String>>): List<String> =
        (listOf(gamePath) + OpenMwFiles.modDirs(prof.cfg).map { "$ROOT/$it" }).flatMap { listing[it] ?: emptyList() }

    private fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b).joinToString("") { "%02x".format(it) }

    /** Writes into the existing file (keeps its owner) after checking a decoded copy next to it. */
    private fun writeFile(path: String, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val sum = md5(bytes)
        val tmp = "$path.atlas-neu"
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val out = sh(
            "printf '%s' '$b64' | base64 -d > ${q(tmp)} && [ \"\$(md5sum < ${q(tmp)} | cut -d' ' -f1)\" = $sum ] && " +
                "cat ${q(tmp)} > ${q(path)} && rm -f ${q(tmp)} && md5sum < ${q(path)} | cut -d' ' -f1"
        ).trim()
        if (out != sum) {
            sh("rm -f ${q(tmp)}")
            throw IllegalStateException("Schreiben von ${path.substringAfterLast('/')} fehlgeschlagen ($out)")
        }
    }

    private fun systemSetting(ctx: Context, key: String, shell: Map<String, String>?): JSONObject {
        shell?.get(key)?.let { if (it.isNotEmpty() && it != "null") return JSONObject().put("value", it).put("via", "shell") }
        return try {
            val v = Settings.System.getString(ctx.contentResolver, key)
            JSONObject().put("value", v ?: JSONObject.NULL).put("via", "android")
        } catch (e: Throwable) {
            JSONObject().put("value", JSONObject.NULL).put("via", "none").put("error", e.javaClass.simpleName)
        }
    }

    private fun power(ctx: Context): JSONObject {
        val st = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return JSONObject()
        val plugged = st.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val level = st.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = st.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        return JSONObject().put("plugged", plugged != 0)
            .put("source", when (plugged) { BatteryManager.BATTERY_PLUGGED_AC -> "ac"; BatteryManager.BATTERY_PLUGGED_USB -> "usb"; 0 -> "battery"; else -> "other" })
            .put("level", if (level >= 0) level * 100 / scale else JSONObject.NULL)
    }

    /** Highest allowed clock per CPU group (kHz); policy0 is only readable for system, then the value stays null. */
    private fun cpu(shellLines: List<String>?): JSONArray {
        val out = JSONArray()
        if (shellLines != null) {
            for (l in shellLines) {
                val pol = l.trim().substringBefore(' ').toIntOrNull() ?: continue
                // "0  2016000" = scaling_max not readable, only cpuinfo_max
                val nums = l.trim().substringAfter(' ').split(" ")
                val max = nums.getOrNull(0)?.trim()?.toLongOrNull()
                val hw = nums.getOrNull(1)?.trim()?.toLongOrNull()
                out.put(JSONObject().put("policy", pol).put("maxKHz", max ?: JSONObject.NULL).put("hwMaxKHz", hw ?: JSONObject.NULL))
            }
            return out
        }
        for (pol in 0..7) {
            val dir = File("/sys/devices/system/cpu/cpufreq/policy$pol")
            if (!dir.exists()) continue
            fun read(n: String) = try { File(dir, n).readText().trim().toLongOrNull() } catch (e: Throwable) { null }
            out.put(JSONObject().put("policy", pol).put("maxKHz", read("scaling_max_freq") ?: JSONObject.NULL)
                .put("hwMaxKHz", read("cpuinfo_max_freq") ?: JSONObject.NULL))
        }
        return out
    }

    /** Splits "@@name\n…" sections of one shell call. */
    private fun sections(out: String): Map<String, List<String>> {
        val res = LinkedHashMap<String, MutableList<String>>()
        var cur: MutableList<String>? = null
        for (l in out.split("\n")) {
            if (l.startsWith("@@")) { cur = ArrayList(); res[l.substring(2).trim()] = cur; continue }
            cur?.add(l)
        }
        return res
    }

    private fun checkPackage(p: JSONObject) {
        require(p.optString("package", PACKAGE) == PACKAGE) { "Profile gibt es bisher nur für OpenMW-DS" }
    }

    /**
     * Read-only state for the ready check. `profiles` (from the recipe) are only compared, never written:
     * which one the files match, which mod folders are missing.
     */
    fun state(ctx: Context, p: JSONObject): JSONObject {
        checkPackage(p)
        val profiles = ArrayList<Profile>()
        val arr = p.optJSONArray("profiles") ?: JSONArray()
        val problems = JSONObject()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            try { profiles.add(parse(o)) } catch (e: Exception) { problems.put(o.optString("id", "?"), e.message ?: e.javaClass.simpleName) }
        }
        val res = JSONObject().put("shizuku", Shell.state(ctx)).put("power", power(ctx))
        val game = Screens.gameDisplay(ctx)
        res.put("display", JSONObject().put("hz", game?.let { Math.round(it.refreshRate * 10) / 10.0 } ?: JSONObject.NULL)
            .put("modes", JSONArray(game?.supportedModes?.map { Math.round(it.refreshRate).toInt() }?.distinct()?.sorted() ?: emptyList<Int>())))
        res.put("installed", try { ctx.packageManager.getPackageInfo(PACKAGE, 0).versionName ?: "" } catch (e: Exception) { JSONObject.NULL })

        var shellSec: Map<String, List<String>>? = null
        if (Shell.granted()) {
            val dirs = profiles.flatMap { OpenMwFiles.modDirs(it.cfg) }.distinct()
            val modCheck = if (dirs.isEmpty()) "" else
                "for d in ${dirs.joinToString(" ") { q(it) }}; do if [ -d \"${ROOT}/\$d\" ]; then echo \"1 \$d\"; else echo \"0 \$d\"; fi; done; "
            try {
                shellSec = sections(sh(
                    "echo @@fan_mode; settings get system fan_mode; echo @@min_refresh_rate; settings get system min_refresh_rate; " +
                        "echo @@peak_refresh_rate; settings get system peak_refresh_rate; " +
                        "echo @@cpu; for p in /sys/devices/system/cpu/cpufreq/policy*; do echo \"\${p##*policy} \$(cat \$p/scaling_max_freq 2>/dev/null) \$(cat \$p/cpuinfo_max_freq 2>/dev/null)\"; done; " +
                        "echo @@engine; $ENGINE_RUNNING; echo @@marker; cat ${q(MARKER)} 2>/dev/null; echo; echo @@mods; $modCheck echo @@end", 20_000
                ))
            } catch (e: Exception) {
                res.put("shellError", e.message)
            }
        }
        val values = shellSec?.mapValues { it.value.joinToString("\n").trim() }
        val fan = systemSetting(ctx, "fan_mode", values)
        fan.optString("value").toIntOrNull()?.let { fan.put("mode", it).put("name", FAN_MODES[it] ?: if (it == 5) "Sports" else if (it == 0) "Aus" else "Stufe $it") }
        res.put("fan", fan)
        res.put("refresh", JSONObject().put("min", systemSetting(ctx, "min_refresh_rate", values)).put("peak", systemSetting(ctx, "peak_refresh_rate", values)))
        res.put("cpu", cpu(shellSec?.get("cpu")?.filter { it.isNotBlank() }))
        if (shellSec == null) return res.put("files", JSONObject.NULL).put("problems", problems)

        res.put("running", (values?.get("engine")?.toIntOrNull() ?: 0) > 0)
        res.put("marker", values?.get("marker")?.takeIf { it.startsWith("{") }?.let { try { JSONObject(it) } catch (e: Exception) { null } } ?: JSONObject.NULL)
        val have = HashMap<String, Boolean>()
        for (l in shellSec["mods"].orEmpty()) if (l.length > 2) have[l.substring(2)] = l.startsWith("1")
        val mods = JSONObject()
        for (pr in profiles) mods.put(pr.id, JSONArray(OpenMwFiles.modDirs(pr.cfg).filter { have[it] != true }))
        res.put("missingMods", mods)

        val files = JSONObject()
        try {
            val openmw = readFile(OPENMW_CFG)
            val settings = readFile(SETTINGS_CFG)
            files.put("found", openmw != null && settings != null)
            if (openmw != null && settings != null) {
                val gameLine = OpenMwFiles.gameDataLine(openmw, "$ROOT/Mods/")
                val gamePath = OpenMwFiles.dataPath(gameLine)
                files.put("gameData", gamePath)
                files.put("gameDataOk", sh("[ -f ${q("$gamePath/Morrowind.esm")} ] && echo ja").trim() == "ja")
                val listing = listFiles((listOf(gamePath) + profiles.flatMap { p -> OpenMwFiles.modDirs(p.cfg).map { "$ROOT/$it" } }).distinct())
                val match = profiles.firstOrNull {
                    OpenMwFiles.mergeOpenMw(openmw, it.cfg, ROOT, pluginFiles(it, gamePath, listing)) == openmw &&
                        OpenMwFiles.mergeSettings(settings, it.settings) == settings
                }
                files.put("matches", match?.id ?: JSONObject.NULL)
            }
        } catch (e: Exception) {
            files.put("problem", e.message ?: e.javaClass.simpleName)
        }
        res.put("files", files).put("problems", problems)
        return res
    }

    /** Backs up and changes the config for one profile, then sets display rate and fan. Needs Shizuku. */
    fun apply(p: JSONObject): JSONObject {
        checkPackage(p)
        val prof = parse(p.getJSONObject("profile"))
        if (!Shell.granted()) throw IllegalStateException("Shizuku läuft nicht – in Shizuku „Starten“ tippen, dann noch einmal")
        if ((sh(ENGINE_RUNNING).trim().toIntOrNull() ?: 0) > 0)
            throw IllegalStateException("OpenMW-DS läuft noch – erst im Spiel beenden (es schreibt beim Beenden seine Einstellungen zurück)")
        val openmw = readFile(OPENMW_CFG) ?: throw IllegalStateException("openmw.cfg fehlt – OpenMW-DS einmal starten und einrichten")
        val settings = readFile(SETTINGS_CFG) ?: throw IllegalStateException("settings.cfg fehlt – OpenMW-DS einmal starten")
        val gamePath = OpenMwFiles.dataPath(OpenMwFiles.gameDataLine(openmw, "$ROOT/Mods/"))
        val listing = listFiles(listOf(gamePath) + OpenMwFiles.modDirs(prof.cfg).map { "$ROOT/$it" })
        val off = OpenMwFiles.offPlugins(prof.cfg, pluginFiles(prof, gamePath, listing))
        val newOpenmw = OpenMwFiles.mergeOpenMw(openmw, prof.cfg, ROOT, pluginFiles(prof, gamePath, listing))
        val newSettings = OpenMwFiles.mergeSettings(settings, prof.settings)
        val res = JSONObject().put("profile", prof.id).put("switchedOff", JSONArray(off))
        val now = Date()
        if (newOpenmw != openmw || newSettings != settings) {
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(now)
            val dir = "$BACKUPS/$stamp"
            val ok = sh(
                "mkdir -p ${q(dir)} && cp ${q(OPENMW_CFG)} ${q(SETTINGS_CFG)} ${q(dir)}/ && " +
                    "cmp -s ${q(OPENMW_CFG)} ${q("$dir/openmw.cfg")} && cmp -s ${q(SETTINGS_CFG)} ${q("$dir/settings.cfg")} && echo ok"
            ).trim()
            if (ok != "ok") throw IllegalStateException("Sicherung fehlgeschlagen – nichts geändert ($ok)")
            if (newSettings != settings) writeFile(SETTINGS_CFG, newSettings)
            if (newOpenmw != openmw) writeFile(OPENMW_CFG, newOpenmw)
            res.put("backup", dir).put("changed", JSONArray().apply {
                if (newSettings != settings) put("settings.cfg")
                if (newOpenmw != openmw) put("openmw.cfg")
            })
        } else {
            res.put("changed", JSONArray())
        }
        prof.hz?.let { hz ->
            val v = DISPLAY_RATES.getValue(hz)
            // upper limit first, then lower limit (never min above peak)
            sh("settings put system peak_refresh_rate $v; settings put system min_refresh_rate $v")
            res.put("hz", hz)
        }
        prof.fan?.let { mode ->
            sh("settings put system fan_mode $mode")
            val now2 = sh("settings get system fan_mode").trim()
            res.put("fan", JSONObject().put("mode", mode).put("name", FAN_MODES[mode]).put("readBack", now2))
        }
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(now)
        val marker = JSONObject().put("profile", prof.id).put("name", prof.name).put("at", iso)
            .put("backup", res.opt("backup") ?: JSONObject.NULL).put("atlas", BuildConfig.VERSION_NAME)
        writeFile(MARKER, marker.toString() + "\n")
        return res.put("marker", marker)
    }
}
