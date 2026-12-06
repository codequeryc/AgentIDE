package com.personal.freellm.agent

import android.content.res.AssetManager
import android.os.Environment
import com.personal.freellm.data.MemoryStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * File tools the coding agent can call. Every path must resolve to somewhere
 * inside shared storage (/storage/emulated/0); relative paths resolve against
 * the workspace folder. Deleting always asks the user first.
 */
class AgentTools(
    private val workspace: () -> File,
    private val assets: AssetManager,
    private val skills: SkillManager,
    private val memory: MemoryStore,
    private val confirm: suspend (String) -> Boolean,
    /** question, timeoutSec (0 = none), yes label, no label -> "YES" | "NO" | "TIMEOUT..." */
    private val ask: suspend (String, Int, String, String) -> String,
    context: android.content.Context,
    /** title, newest log text, still running? -> drives the live build panel in the UI. */
    private val buildProgress: (String, String, Boolean) -> Unit,
) {
    private val device = DeviceTools(context, confirm)
    private val shell = BuildShell(context)

    /** Images produced by tools (screenshots); the agent loop forwards them to the model as a user message. */
    fun takePendingImages(): List<String> = device.pendingImages.toList().also { device.pendingImages.clear() }

    private val storageRoot: File = Environment.getExternalStorageDirectory()

    private val skipDirs = setOf("build", ".gradle", ".git", ".idea", "node_modules", ".cxx")
    private val textExt = setOf(
        "kt", "kts", "java", "xml", "gradle", "toml", "properties", "json", "md", "txt",
        "html", "htm", "css", "js", "mjs", "ts", "py", "c", "cpp", "h", "yml", "yaml", "pro", "cfg", "sh", "gd",
    )

    // ---------- Tool definitions (OpenAI "tools" format) ----------

    val definitions: JSONArray = JSONArray().apply {
        put(tool("list_dir", "List files and folders. Use recursive=true to see a whole project tree (build folders skipped).",
            props = mapOf(
                "path" to ("string" to "Folder path, relative to the workspace or absolute. Default: workspace."),
                "recursive" to ("boolean" to "List subfolders too (max depth 6)."),
            ), required = listOf()))
        put(tool("read_file", "Read a text file. Always read a file before editing it.",
            props = mapOf("path" to ("string" to "File path.")), required = listOf("path")))
        put(tool("write_file", "Create or overwrite a text file with the COMPLETE content. Parent folders are created automatically.",
            props = mapOf(
                "path" to ("string" to "File path."),
                "content" to ("string" to "Full file content. Never use placeholders like '...'."),
            ), required = listOf("path", "content")))
        put(tool("edit_file", "Replace one exact snippet in a file. old_text must appear exactly once.",
            props = mapOf(
                "path" to ("string" to "File path."),
                "old_text" to ("string" to "Exact existing text to replace (include enough context to be unique)."),
                "new_text" to ("string" to "Replacement text."),
            ), required = listOf("path", "old_text", "new_text")))
        put(tool("make_dir", "Create a folder (and parents).",
            props = mapOf("path" to ("string" to "Folder path.")), required = listOf("path")))
        put(tool("delete_path", "Delete a file or folder. The user must approve, so use only when really needed.",
            props = mapOf("path" to ("string" to "File or folder path.")), required = listOf("path")))
        put(tool("search_files", "Search text inside files of a folder (case-insensitive). Returns file:line matches.",
            props = mapOf(
                "path" to ("string" to "Folder to search in."),
                "query" to ("string" to "Text to look for."),
            ), required = listOf("query")))
        put(tool("create_android_project",
            "Create a ready-to-build Android app skeleton (Kotlin + Jetpack Compose, Gradle 9.1.0 wrapper, AGP 9.0.1, " +
                "compileSdk 37). Use this FIRST for any new Android app, then write the app's own screens and logic.",
            props = mapOf(
                "project_dir" to ("string" to "New project folder, e.g. 'SnakeGame'."),
                "app_name" to ("string" to "App display name, e.g. 'Snake Game'."),
                "package_name" to ("string" to "Package, e.g. 'com.myapps.snakegame' (lowercase, dots)."),
            ), required = listOf("project_dir", "app_name", "package_name")))
        put(tool("find_skills", "Search installed skills (expert playbooks) by keywords. Returns names + descriptions.",
            props = mapOf("query" to ("string" to "Keywords, e.g. 'phaser platformer jump'.")), required = listOf("query")))
        put(tool("load_skill", "Load the full instructions (SKILL.md) of one installed skill by name.",
            props = mapOf("name" to ("string" to "Skill name exactly as listed.")), required = listOf("name")))
        put(tool("ask_user", "Show the user a yes/no dialog and wait for the answer. Use it when the user asked for a confirmation, or before a risky or hard-to-undo change. With timeout_seconds > 0 the dialog counts down and the result is TIMEOUT if nobody answers (treat TIMEOUT like NO). Returns YES, NO or TIMEOUT.",
            props = mapOf(
                "question" to ("string" to "Clear question shown in the dialog."),
                "timeout_seconds" to ("integer" to "Auto-cancel after N seconds (0 = wait forever, max 120)."),
                "yes_label" to ("string" to "Text of the yes button, e.g. 'Keep'."),
                "no_label" to ("string" to "Text of the no button, e.g. 'Revert'."),
            ), required = listOf("question")))
        put(tool("wait", "Pause for a few seconds, e.g. to let the screen settle after a setting change. Max 30.",
            props = mapOf("seconds" to ("integer" to "Seconds to wait.")), required = listOf("seconds")))
        put(tool("remember", "Save ONE durable fact or preference about the user to long-term memory (survives new chats and app restarts).",
            props = mapOf("fact" to ("string" to "One short fact, e.g. 'User ka naam Ali hai' or 'Likes dark UI'.")), required = listOf("fact")))
        put(tool("forget", "Delete a saved memory by its id (ids are listed under 'Saved memories').",
            props = mapOf("id" to ("integer" to "Memory id.")), required = listOf("id")))
        put(tool("build_apk",
            "Build an Android project with Gradle in the app's own built-in Linux environment and report the result. On success returns the APK path " +
                "(then call install_apk if the user wants it installed). On failure returns the compiler/Gradle errors: " +
                "read the named files, fix the cause, and call build_apk again. Can take several minutes.",
            props = mapOf(
                "project_dir" to ("string" to "Project folder (contains gradlew), relative to the workspace or absolute."),
                "task" to ("string" to "Gradle task. Default 'assembleDebug'."),
                "clean" to ("boolean" to "Run 'clean' first. Use it for odd errors like 'Invalid empty classfile'."),
                "timeout_seconds" to ("integer" to "How long to wait (default 600, max 1200)."),
            ), required = listOf("project_dir")))
        put(tool("run_shell",
            "Run a shell command in the app's built-in Linux environment (bash, Linux tools, gradle, git, java). The user must approve each command. " +
                "Returns the output and exit code. Not for phone control: use the shell tool for that.",
            props = mapOf(
                "command" to ("string" to "Bash script to run."),
                "timeout_seconds" to ("integer" to "How long to wait (default 120, max 1200)."),
            ), required = listOf("command")))
        val dev = device.definitions
        for (i in 0 until dev.length()) put(dev.getJSONObject(i))
    }

    private fun tool(name: String, description: String, props: Map<String, Pair<String, String>>, required: List<String>) =
        JSONObject().put("type", "function").put(
            "function", JSONObject()
                .put("name", name)
                .put("description", description)
                .put("parameters", JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject().apply {
                        props.forEach { (k, v) -> put(k, JSONObject().put("type", v.first).put("description", v.second)) }
                    })
                    .put("required", JSONArray(required)))
        )

    // ---------- Execution ----------

    /** Returns the text sent back to the model. Errors start with "ERROR:". */
    suspend fun execute(name: String, argsJson: String): String = withContext(Dispatchers.IO) {
        val args = runCatching { JSONObject(argsJson.ifBlank { "{}" }) }.getOrNull()
            ?: return@withContext "ERROR: arguments were not valid JSON."
        try {
            when (name) {
                "list_dir" -> listDir(args.optString("path", "."), args.optBoolean("recursive", false))
                "read_file" -> readFile(args.getString("path"))
                "write_file" -> writeFile(args.getString("path"), args.getString("content"))
                "edit_file" -> editFile(args.getString("path"), args.getString("old_text"), args.getString("new_text"))
                "make_dir" -> makeDir(args.getString("path"))
                "delete_path" -> deletePath(args.getString("path"))
                "search_files" -> search(args.optString("path", "."), args.getString("query"))
                "create_android_project" -> createAndroidProject(
                    args.getString("project_dir"), args.getString("app_name"), args.getString("package_name"),
                )
                "build_apk" -> buildApk(
                    args.getString("project_dir"),
                    args.optString("task", "assembleDebug").ifBlank { "assembleDebug" },
                    args.optBoolean("clean", false),
                    args.optInt("timeout_seconds", 600).coerceIn(30, 1200),
                )
                "run_shell" -> runShell(args.getString("command"), args.optInt("timeout_seconds", 120).coerceIn(5, 1200))
                "find_skills" -> findSkills(args.getString("query"))
                "load_skill" -> skills.load(args.getString("name"))
                "ask_user" -> ask(
                    args.getString("question"),
                    args.optInt("timeout_seconds", 0).coerceIn(0, 120),
                    args.optString("yes_label", "Yes").ifBlank { "Yes" },
                    args.optString("no_label", "No").ifBlank { "No" },
                )
                "wait" -> {
                    val sec = args.optInt("seconds", 1).coerceIn(1, 30)
                    kotlinx.coroutines.delay(sec * 1000L)
                    "Waited $sec s."
                }
                "remember" -> memory.add(args.getString("fact"))
                "forget" -> if (memory.remove(args.getInt("id"))) "Forgotten." else "ERROR: no memory with that id."
                in device.names -> device.execute(name, args)
                else -> "ERROR: unknown tool '$name'."
            }
        } catch (e: Exception) {
            "ERROR: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    /** One-line, human-readable summary shown in the agent log. */
    fun describe(name: String, argsJson: String, result: String): String {
        val args = runCatching { JSONObject(argsJson) }.getOrNull() ?: JSONObject()
        val ok = if (result.startsWith("ERROR")) "❌" else "✓"
        val label = when (name) {
            "list_dir" -> "📂 list ${args.optString("path", ".")}"
            "read_file" -> "📖 read ${args.optString("path")}"
            "write_file" -> "📝 write ${args.optString("path")} (${args.optString("content").lines().size} lines)"
            "edit_file" -> "✏️ edit ${args.optString("path")}"
            "make_dir" -> "📁 mkdir ${args.optString("path")}"
            "delete_path" -> "🗑️ delete ${args.optString("path")}"
            "search_files" -> "🔍 search \"${args.optString("query")}\""
            "create_android_project" -> "🏗️ new Android project ${args.optString("project_dir")}"
            "build_apk" -> "🔨 build ${args.optString("project_dir")} (${args.optString("task", "assembleDebug")})"
            "run_shell" -> "🐧 linux: ${args.optString("command").take(70)}"
            "find_skills" -> "🧠 find skills \"${args.optString("query")}\""
            "load_skill" -> "🧠 load skill ${args.optString("name")}"
            "ask_user" -> "💬 ask user: ${args.optString("question").take(60)}"
            "wait" -> "⏳ wait ${args.optInt("seconds")}s"
            "remember" -> "🧠 remember \"${args.optString("fact").take(60)}\""
            "forget" -> "🧠 forget #${args.optInt("id")}"
            else -> device.describe(name, args) ?: "🔧 $name"
        }
        val err = if (result.startsWith("ERROR")) "\n   " + result.take(160) else ""
        return "$ok $label$err"
    }

    private fun resolve(path: String): File {
        val p = path.trim().ifEmpty { "." }
        val f = if (p.startsWith("/")) File(p) else File(workspace(), p)
        val canonical = f.canonicalFile
        val root = storageRoot.canonicalFile
        require(canonical.path == root.path || canonical.path.startsWith(root.path + File.separator)) {
            "path must be inside ${root.path}"
        }
        return canonical
    }

    private fun rel(f: File): String {
        val ws = workspace().canonicalPath
        return if (f.path.startsWith(ws)) f.path.removePrefix(ws).trimStart('/').ifEmpty { "." } else f.path
    }

    private fun listDir(path: String, recursive: Boolean): String {
        val dir = resolve(path)
        if (!dir.exists()) return "ERROR: ${rel(dir)} does not exist."
        if (!dir.isDirectory) return "ERROR: ${rel(dir)} is a file."
        val lines = mutableListOf<String>()
        if (recursive) {
            dir.walkTopDown()
                .onEnter { it == dir || it.name !in skipDirs }
                .maxDepth(6)
                .filter { it != dir }
                .take(500)
                .forEach { f ->
                    val r = f.path.removePrefix(dir.path).trimStart('/')
                    lines += if (f.isDirectory) "$r/" else "$r  (${f.length()} B)"
                }
        } else {
            dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))?.take(500)?.forEach { f ->
                lines += if (f.isDirectory) "${f.name}/" else "${f.name}  (${f.length()} B)"
            }
        }
        return if (lines.isEmpty()) "(empty folder ${rel(dir)})" else "${rel(dir)}:\n" + lines.joinToString("\n")
    }

    private fun readFile(path: String): String {
        val f = resolve(path)
        if (!f.isFile) return "ERROR: ${rel(f)} is not a file."
        if (f.length() > 2_000_000) return "ERROR: file too large (${f.length()} bytes)."
        val text = f.readText()
        val limit = 60_000
        return if (text.length > limit) text.take(limit) + "\n\n[...truncated, ${text.length} chars total]" else text
    }

    private fun writeFile(path: String, content: String): String {
        val f = resolve(path)
        if (f.isDirectory) return "ERROR: ${rel(f)} is a folder."
        f.parentFile?.mkdirs()
        val existed = f.exists()
        f.writeText(content)
        return "${if (existed) "Overwrote" else "Created"} ${rel(f)} (${content.length} chars)."
    }

    private fun editFile(path: String, old: String, new: String): String {
        val f = resolve(path)
        if (!f.isFile) return "ERROR: ${rel(f)} is not a file."
        if (old.isEmpty()) return "ERROR: old_text is empty."
        val text = f.readText()
        var count = 0
        var idx = text.indexOf(old)
        while (idx >= 0) {
            count++
            idx = text.indexOf(old, idx + old.length)
        }
        return when (count) {
            0 -> "ERROR: old_text not found in ${rel(f)}. Read the file again and copy the text exactly."
            1 -> {
                f.writeText(text.replace(old, new))
                "Edited ${rel(f)}."
            }
            else -> "ERROR: old_text appears $count times in ${rel(f)}; include more surrounding text."
        }
    }

    private fun makeDir(path: String): String {
        val f = resolve(path)
        if (f.isDirectory) return "Folder ${rel(f)} already exists."
        return if (f.mkdirs()) "Created folder ${rel(f)}." else "ERROR: could not create ${rel(f)}."
    }

    private suspend fun deletePath(path: String): String {
        val f = resolve(path)
        if (!f.exists()) return "ERROR: ${rel(f)} does not exist."
        if (f == storageRoot.canonicalFile || f == workspace().canonicalFile) return "ERROR: refusing to delete a root folder."
        val what = if (f.isDirectory) "folder" else "file"
        val approved = withContext(Dispatchers.Main) { confirm("Agent ye $what delete karna chahta hai:\n${f.path}") }
        if (!approved) return "ERROR: the user declined the delete."
        return if (f.deleteRecursively()) "Deleted ${rel(f)}." else "ERROR: could not fully delete ${rel(f)}."
    }

    private fun search(path: String, query: String): String {
        val dir = resolve(path)
        if (!dir.isDirectory) return "ERROR: ${rel(dir)} is not a folder."
        val q = query.lowercase()
        val hits = mutableListOf<String>()
        dir.walkTopDown()
            .onEnter { it == dir || it.name !in skipDirs }
            .filter { it.isFile && it.extension.lowercase() in textExt && it.length() < 1_000_000 }
            .forEach { f ->
                if (hits.size >= 100) return@forEach
                f.useLines { seq ->
                    seq.forEachIndexed { i, line ->
                        if (hits.size < 100 && line.lowercase().contains(q)) {
                            hits += "${f.path.removePrefix(dir.path).trimStart('/')}:${i + 1}: ${line.trim().take(160)}"
                        }
                    }
                }
            }
        return if (hits.isEmpty()) "No matches for \"$query\"." else hits.joinToString("\n")
    }

    private fun formatRun(r: BuildShell.Run, tailLines: Int): String {
        val lines = r.log.lines()
        val tail = lines.takeLast(tailLines).joinToString("\n")
        return when {
            !r.started -> "ERROR: ${r.log}"
            r.exitCode == null -> "STILL RUNNING after the wait time. Log file: ${r.logFile.path} (read_file it later; exit code appears in ${r.logFile.path.removeSuffix(".log")}.status).\n--- last output ---\n$tail"
            else -> "exit code ${r.exitCode}\n$tail"
        }
    }

    private suspend fun runShell(command: String, timeoutSec: Int): String {
        shell.bootstrapProblem()?.let { return "ERROR: $it" }
        val ok = withContext(Dispatchers.Main) { confirm("Agent apne Linux mein ye command chalana chahta hai:\n\n${command.take(600)}") }
        if (!ok) return "ERROR: the user declined the command."
        val title = "Linux: ${command.lines().first().take(50)}"
        buildProgress(title, "", true)
        val r = shell.run(command, timeoutSec) { buildProgress(title, it, true) }
        buildProgress(if (r.exitCode == 0) "✅ $title" else "❌ $title (exit ${r.exitCode ?: "?"})", r.log, r.exitCode == null && r.started)
        return formatRun(r, 120)
    }

    private suspend fun buildApk(projectDir: String, task: String, clean: Boolean, timeoutSec: Int): String {
        shell.problem()?.let { return "ERROR: $it" }
        if (!Regex("^[A-Za-z0-9:_.-]+$").matches(task)) return "ERROR: invalid gradle task '$task'."
        val dir = resolve(projectDir)
        if (!File(dir, "gradlew").isFile) return "ERROR: ${rel(dir)} has no gradlew file (is this the project root?)."
        val tasks = if (clean) "clean $task" else task
        // The project is copied into the agent's own home and built there (shared storage is slow and
        // corrupts Gradle's intermediate files); only the finished APK is copied back.
        val script = assets.open("agent_build.sh").bufferedReader().use { it.readText() }
            .replace("@SRC@", dir.path.replace("'", ""))
            .replace("@NAME@", dir.name.replace(Regex("[^A-Za-z0-9_.-]"), "_"))
            .replace("@TASKS@", tasks)
        val started = System.currentTimeMillis()
        val title = "Build ${dir.name} · $tasks"
        buildProgress(title, "Build shuru ho raha hai…", true)
        val r = shell.run(script, timeoutSec) { buildProgress(title, it, true) }
        buildProgress(
            when {
                !r.started -> "❌ $title (shell start nahi hui)"
                r.exitCode == 0 -> "✅ $title — kamyab"
                r.exitCode == null -> "⏳ $title — abhi chal raha hai"
                else -> "❌ $title — fail (exit ${r.exitCode})"
            },
            r.log, r.started && r.exitCode == null,
        )
        if (!r.started) return "ERROR: ${r.log}"
        if (r.exitCode == null) return formatRun(r, 40)

        if (r.exitCode == 0) {
            val apks = File(dir, "app/build/outputs/apk").takeIf { it.isDirectory }
                ?.walkTopDown()?.filter { it.isFile && it.extension == "apk" && it.lastModified() >= started - 5_000 }
                ?.sortedByDescending { it.lastModified() }?.toList().orEmpty()
            return if (apks.isEmpty()) "BUILD SUCCESSFUL, but no new .apk was found under app/build/outputs/apk (task '$task' may not produce one).\n" + formatRun(r, 15)
            else "BUILD SUCCESSFUL.\nAPK: " + apks.joinToString("\nAPK: ") { "${it.path} (${it.length() / 1024} KB)" } +
                "\nUse install_apk with this path to install it."
        }
        val key = Regex("""^e: |error:|FAILURE|What went wrong|Execution failed|Unresolved reference|Cannot find|Could not|Invalid empty classfile|SDK location|aapt2|OutOfMemory|Permission denied""", RegexOption.IGNORE_CASE)
        val errors = r.log.lines().filter { key.containsMatchIn(it) }.distinct().take(40)
        val hint = when {
            r.log.contains("Invalid empty classfile") -> "\nHINT: stale build cache; call build_apk again with clean=true."
            r.log.contains("SDK location") || r.log.contains("ANDROID_HOME") -> "\nHINT: Android SDK is not set up; tell the user to open Settings -> Linux environment and tap Install."
            r.log.contains("aapt2", true) && r.log.contains("Syntax error", true) -> "\nHINT: aapt2 binary does not run on this phone; check ~/.gradle/gradle.properties has android.aapt2FromMavenOverride (the Linux setup writes it)."
            else -> ""
        }
        return "BUILD FAILED (exit ${r.exitCode}).\n--- key errors ---\n" + errors.joinToString("\n") +
            "\n--- last 30 lines ---\n" + r.log.lines().takeLast(30).joinToString("\n") +
            hint + "\nFull log: ${r.logFile.path}"
    }

    private fun findSkills(query: String): String {
        if (skills.skills.isEmpty()) return "No skills installed."
        val hits = skills.find(query)
        if (hits.isEmpty()) return "No skill matches \"$query\". Try other keywords."
        return hits.joinToString("\n") { "- ${it.name}: ${it.description.take(300)}" }
    }

    private fun createAndroidProject(projectDir: String, appName: String, pkg: String): String {
        if (!Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$").matches(pkg)) {
            return "ERROR: invalid package_name '$pkg' (use lowercase like com.example.myapp)."
        }
        val dest = resolve(projectDir)
        if (dest.exists() && (dest.listFiles()?.isNotEmpty() == true)) {
            return "ERROR: ${rel(dest)} already exists and is not empty. Choose another project_dir."
        }
        dest.mkdirs()
        val projectName = appName.replace(Regex("[^A-Za-z0-9 _-]"), "").ifBlank { "MyApp" }
        val written = mutableListOf<String>()
        copyTemplate("android-template", "", dest, pkg, appName, projectName, written)
        File(dest, "gradlew").setExecutable(true)
        return "Created Android project in ${rel(dest)} with ${written.size} files:\n" +
            written.joinToString("\n") +
            "\nMain code goes in app/src/main/java/${pkg.replace('.', '/')}/MainActivity.kt " +
            "(currently a placeholder HomeScreen). Add dependencies in gradle/libs.versions.toml + app/build.gradle.kts if needed."
    }

    private fun copyTemplate(
        assetDir: String, relPath: String, dest: File, pkg: String, appName: String, projectName: String,
        written: MutableList<String>,
    ) {
        val children = assets.list(assetDir) ?: return
        for (child in children) {
            val assetPath = "$assetDir/$child"
            val isDir = (assets.list(assetPath)?.isNotEmpty() == true)
            val outName = when {
                child == "PKG" -> pkg.replace('.', '/')
                else -> child.removeSuffix(".tpl").removeSuffix(".bin").let { if (it == "gitignore.txt") ".gitignore" else it }
            }
            val outRel = if (relPath.isEmpty()) outName else "$relPath/$outName"
            if (isDir) {
                copyTemplate(assetPath, outRel, dest, pkg, appName, projectName, written)
                continue
            }
            val outFile = File(dest, outRel)
            outFile.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                if (child.endsWith(".bin")) {
                    outFile.outputStream().use { input.copyTo(it) }
                } else {
                    val text = input.bufferedReader().readText()
                        .replace("{{PACKAGE}}", pkg)
                        .replace("{{APP_NAME}}", appName)
                        .replace("{{PROJECT_NAME}}", projectName)
                    outFile.writeText(text)
                }
            }
            written += outRel
        }
    }
}
