package com.personal.freellm.agent

import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject

/**
 * Phone-control tools (apps, input, UI reading, raw adb shell) powered by Shizuku.
 * Anything risky asks the user first through [confirm].
 */
class DeviceTools(
    private val context: Context,
    private val confirm: suspend (String) -> Boolean,
) {
    val names = setOf(
        "shell", "find_app", "list_apps", "open_app", "close_app", "install_apk", "uninstall_app",
        "open_url", "current_app", "ui_dump", "take_screenshot", "tap", "swipe", "type_text", "press_key",
    )

    /** Screenshots (data URLs) waiting to be shown to the model as an image message. */
    val pendingImages = mutableListOf<String>()

    val definitions: JSONArray = JSONArray().apply {
        put(t("shell", "Run any adb-shell command (uid 2000) via Shizuku: pm, am, input, settings, cmd, dumpsys, svc, wm, ls... Use for anything the other device tools do not cover.",
            "command" to ("string" to "Shell command, e.g. 'settings get global airplane_mode_on'."), req = listOf("command")))
        put(t("find_app", "Find an installed app by its display name or package (case-insensitive). Use FIRST when the user names an app.",
            "query" to ("string" to "App name or part of package, e.g. 'airtm'."), req = listOf("query")))
        put(t("list_apps", "List installed apps. Default: user-installed (third-party) packages only.",
            "include_system" to ("boolean" to "Also include system apps."), req = listOf()))
        put(t("open_app", "Launch an app by package name.",
            "package" to ("string" to "Package, e.g. com.whatsapp."), req = listOf("package")))
        put(t("close_app", "Force-stop an app (closes it fully).",
            "package" to ("string" to "Package name."), req = listOf("package")))
        put(t("install_apk", "Install an APK file from phone storage (replaces existing install if same signature).",
            "path" to ("string" to "Absolute path, e.g. /storage/emulated/0/Download/app.apk."), req = listOf("path")))
        put(t("uninstall_app", "Uninstall an app. The user is asked to approve.",
            "package" to ("string" to "Package name."),
            "keep_data" to ("boolean" to "Keep app data and cache (-k)."), req = listOf("package")))
        put(t("open_url", "Open a URL (or any VIEW uri like tel:, geo:) in the default app.",
            "url" to ("string" to "URL or uri."), req = listOf("url")))
        put(t("current_app", "Which app/activity is in the foreground right now, plus the screen size.", req = listOf()))
        put(t("ui_dump", "Read the current screen: a compact list of visible texts/buttons with the x,y centre to tap. Call this before tapping and after each action to verify.", req = listOf()))
        put(t("take_screenshot", "Take a screenshot and LOOK at it (vision). Use when ui_dump is empty or not enough (games, images, videos, custom UIs) or the user asks what is on screen. The image arrives in the next message. Needs a vision-capable model.", req = listOf()))
        put(t("tap", "Tap the screen at pixel coordinates (take them from ui_dump).",
            "x" to ("integer" to "X pixel."), "y" to ("integer" to "Y pixel."), req = listOf("x", "y")))
        put(t("swipe", "Swipe/scroll. To scroll down, swipe from a lower y to a higher-up y.",
            "x1" to ("integer" to "Start x."), "y1" to ("integer" to "Start y."),
            "x2" to ("integer" to "End x."), "y2" to ("integer" to "End y."),
            "duration_ms" to ("integer" to "Default 300."), req = listOf("x1", "y1", "x2", "y2")))
        put(t("type_text", "Type text into the focused field (ASCII only). Tap the field first.",
            "text" to ("string" to "Text to type."), req = listOf("text")))
        put(t("press_key", "Press a key: HOME, BACK, ENTER, RECENTS, POWER, VOLUME_UP, VOLUME_DOWN, DELETE, TAB, SEARCH, WAKEUP, SLEEP, MENU, or a numeric keycode.",
            "key" to ("string" to "Key name."), req = listOf("key")))
    }

    private fun t(name: String, desc: String, vararg props: Pair<String, Pair<String, String>>, req: List<String>) =
        JSONObject().put("type", "function").put("function", JSONObject()
            .put("name", name).put("description", desc)
            .put("parameters", JSONObject().put("type", "object")
                .put("properties", JSONObject().apply {
                    props.forEach { (k, v) -> put(k, JSONObject().put("type", v.first).put("description", v.second)) }
                })
                .put("required", JSONArray(req))))

    fun describe(name: String, a: JSONObject): String? = when (name) {
        "shell" -> "💻 ${a.optString("command").take(80)}"
        "find_app" -> "🔎 find app \"${a.optString("query")}\""
        "list_apps" -> "📱 list apps"
        "open_app" -> "▶️ open ${a.optString("package")}"
        "close_app" -> "⏹ close ${a.optString("package")}"
        "install_apk" -> "⬇️ install ${a.optString("path").substringAfterLast('/')}"
        "uninstall_app" -> "🗑️ uninstall ${a.optString("package")}"
        "open_url" -> "🌐 open ${a.optString("url").take(60)}"
        "current_app" -> "📍 current app"
        "ui_dump" -> "👁️ read screen"
        "take_screenshot" -> "📸 screenshot"
        "tap" -> "👆 tap ${a.optInt("x")},${a.optInt("y")}"
        "swipe" -> "👉 swipe ${a.optInt("x1")},${a.optInt("y1")} → ${a.optInt("x2")},${a.optInt("y2")}"
        "type_text" -> "⌨️ type \"${a.optString("text").take(40)}\""
        "press_key" -> "🔘 key ${a.optString("key")}"
        else -> null
    }

    suspend fun execute(name: String, a: JSONObject): String = when (name) {
        "shell" -> shell(a.getString("command"))
        "find_app" -> findApp(a.getString("query"))
        "list_apps" -> sh("pm list packages ${if (a.optBoolean("include_system")) "" else "-3"} | sed 's/^package://' | sort")
        "open_app" -> openApp(pkg(a.getString("package")))
        "close_app" -> sh("am force-stop ${pkg(a.getString("package"))} && echo stopped")
        "install_apk" -> sh("pm install -r -d ${q(a.getString("path"))}", 120_000)
        "uninstall_app" -> uninstall(pkg(a.getString("package")), a.optBoolean("keep_data"))
        "open_url" -> sh("am start -a android.intent.action.VIEW -d ${q(a.getString("url"))}")
        "current_app" -> currentApp()
        "ui_dump" -> uiDump()
        "take_screenshot" -> screenshot()
        "tap" -> sh("input tap ${a.getInt("x")} ${a.getInt("y")} && echo tapped")
        "swipe" -> sh("input swipe ${a.getInt("x1")} ${a.getInt("y1")} ${a.getInt("x2")} ${a.getInt("y2")} ${a.optInt("duration_ms", 300)} && echo swiped")
        "type_text" -> sh("input text ${q(a.getString("text").replace(" ", "%s"))} && echo typed")
        "press_key" -> pressKey(a.getString("key"))
        else -> "ERROR: unknown tool '$name'."
    }

    // ---------- helpers ----------

    private fun q(s: String) = "'" + s.replace("'", "'\\''") + "'"

    private fun pkg(p: String): String {
        val s = p.trim()
        require(Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$").matches(s)) { "invalid package name '$p'" }
        return s
    }

    private suspend fun sh(cmd: String, timeout: Long = 30_000): String {
        val r = ShizukuShell.run(cmd, timeout)
        return if (r.ok) r.text() else "ERROR: " + r.text()
    }

    private val dangerous = Regex(
        """(^|[\s;&|])(rm|rmdir|dd|mkfs|reboot|poweroff|shutdown|su|format|wipe)\b|pm\s+(uninstall|clear|disable|suspend|hide)|cmd\s+package\s+(uninstall|clear)|factory|recovery|bootloader|settings\s+put\s+(secure|global)|svc\s+""",
        RegexOption.IGNORE_CASE,
    )

    private suspend fun shell(cmd: String): String {
        if (dangerous.containsMatchIn(cmd)) {
            val ok = confirm("Agent ye shell command chalana chahta hai:\n\n$cmd")
            if (!ok) return "ERROR: the user declined this command."
        }
        return sh(cmd, 60_000)
    }

    private suspend fun uninstall(p: String, keepData: Boolean): String {
        if (p == context.packageName) return "ERROR: refusing to uninstall this agent app itself."
        val ok = confirm("Agent ye app uninstall karna chahta hai:\n$p")
        if (!ok) return "ERROR: the user declined the uninstall."
        return sh("pm uninstall ${if (keepData) "-k " else ""}$p")
    }

    private suspend fun openApp(p: String): String {
        val r = ShizukuShell.run("monkey -p $p -c android.intent.category.LAUNCHER 1")
        return if (r.ok && !r.out.contains("No activities found")) "Launched $p."
        else "ERROR: could not launch $p (not installed or has no launcher activity). ${r.text()}"
    }

    private fun findApp(query: String): String {
        val pm = context.packageManager
        val q = query.trim().lowercase()
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val hits = pm.queryIntentActivities(intent, 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .distinct()
            .filter { (label, p) -> label.lowercase().contains(q) || p.lowercase().contains(q) }
            .sortedBy { it.first.lowercase() }
        return if (hits.isEmpty()) "No launchable app matches \"$query\". Try list_apps or other keywords."
        else hits.take(30).joinToString("\n") { "${it.first}  →  ${it.second}" }
    }

    private suspend fun currentApp(): String {
        val focus = sh("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -3")
        val size = sh("wm size")
        return "$focus\n$size"
    }

    private suspend fun pressKey(key: String): String {
        val k = key.trim().uppercase().removePrefix("KEYCODE_")
        val code = k.toIntOrNull()?.toString() ?: when (k) {
            "HOME", "BACK", "ENTER", "POWER", "TAB", "SEARCH", "MENU", "WAKEUP", "SLEEP" -> "KEYCODE_$k"
            "RECENTS", "APP_SWITCH" -> "KEYCODE_APP_SWITCH"
            "VOLUME_UP", "VOLUME_DOWN", "VOLUME_MUTE" -> "KEYCODE_$k"
            "DELETE", "BACKSPACE" -> "KEYCODE_DEL"
            else -> return "ERROR: unknown key '$key'."
        }
        return sh("input keyevent $code && echo pressed")
    }

    private suspend fun screenshot(): String {
        val path = "/sdcard/.agent_shot.png"
        val r = ShizukuShell.run("screencap -p $path", 20_000)
        if (!r.ok) return "ERROR: screencap failed. ${r.text().take(200)}"
        val f = java.io.File(android.os.Environment.getExternalStorageDirectory(), ".agent_shot.png")
        val data = ImageUtil.fileToDataUrl(f)
        runCatching { f.delete() }
        if (data == null) return "ERROR: could not read the screenshot (is All files access granted?)."
        pendingImages += data
        return "Screenshot captured; the image is attached in the next message. (A black image means a protected/secure screen.)"
    }

    private suspend fun uiDump(): String {
        val f = "/data/local/tmp/agent_ui.xml"
        val d = ShizukuShell.run("uiautomator dump $f >/dev/null 2>&1; cat $f", 30_000)
        if (!d.ok || !d.out.contains("<hierarchy")) return "ERROR: could not read the screen. ${d.text().take(300)}"
        val node = Regex("<node [^>]*>")
        fun attr(s: String, n: String) = Regex("""\b$n="([^"]*)"""").find(s)?.groupValues?.get(1)
            ?.replace("&quot;", "\"")?.replace("&amp;", "&")?.replace("&lt;", "<")?.replace("&gt;", ">")?.replace("&#10;", " ") ?: ""
        val lines = mutableListOf<String>()
        for (m in node.findAll(d.out)) {
            val s = m.value
            val text = attr(s, "text").trim()
            val desc = attr(s, "content-desc").trim()
            val clickable = attr(s, "clickable") == "true"
            val editable = attr(s, "class").contains("EditText")
            if (text.isEmpty() && desc.isEmpty() && !(clickable && attr(s, "resource-id").isNotEmpty())) continue
            val b = Regex("""\[(\d+),(\d+)]\[(\d+),(\d+)]""").find(attr(s, "bounds")) ?: continue
            val (x1, y1, x2, y2) = b.destructured.toList().map { it.toInt() }
            if (x2 <= x1 || y2 <= y1) continue
            val label = listOf(text, desc).filter { it.isNotEmpty() }.joinToString(" | ").take(80)
            val tag = when { editable -> " [input]"; clickable -> " [btn]"; else -> "" }
            val rid = attr(s, "resource-id").substringAfter(":id/")
            lines += "(${(x1 + x2) / 2},${(y1 + y2) / 2}) $label$tag${if (label.isEmpty() && rid.isNotEmpty()) " #$rid" else ""}"
            if (lines.size >= 120) break
        }
        return if (lines.isEmpty()) "Screen has no readable elements (maybe a game/video/secure screen)."
        else "Screen elements (x,y centre):\n" + lines.joinToString("\n")
    }
}
