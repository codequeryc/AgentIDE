package com.personal.freellm.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * An installed skill: a folder with a SKILL.md (Agent Skills format: YAML
 * front matter with name + description, then a Markdown playbook).
 */
data class Skill(
    val name: String,
    val description: String,
    val dir: File,
    val source: String,   // top-level folder inside the skills dir (usually the repo name)
)

/**
 * Finds SKILL.md files under [skillsDir] and installs skill repos from GitHub.
 * Skills are only read on demand by the agent (load_skill), so the prompt stays small.
 */
class SkillManager(
    val skillsDir: File,
    private val cacheDir: File,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    var skills: List<Skill> = emptyList()
        private set

    private val skipDirs = setOf(".git", ".github", "node_modules", "build", ".gradle")

    fun refresh(): List<Skill> {
        if (!skillsDir.isDirectory) {
            skills = emptyList()
            return skills
        }
        skills = skillsDir.walkTopDown()
            .onEnter { it == skillsDir || it.name !in skipDirs }
            .maxDepth(8)
            .filter { it.isFile && it.name.equals("SKILL.md", ignoreCase = true) }
            .mapNotNull { runCatching { parse(it) }.getOrNull() }
            .distinctBy { it.name.lowercase() }
            .sortedBy { it.name.lowercase() }
            .toList()
        return skills
    }

    fun sources(): Map<String, Int> = skills.groupingBy { it.source }.eachCount()

    fun get(name: String): Skill? {
        val n = name.trim().removeSuffix("/SKILL.md").substringAfterLast('/').lowercase()
        return skills.firstOrNull { it.name.lowercase() == n }
            ?: skills.firstOrNull { it.dir.name.lowercase() == n }
            ?: skills.firstOrNull { it.name.lowercase().substringAfter(':') == n.substringAfter(':') }
    }

    /** Simple keyword search over names and descriptions. */
    fun find(query: String, limit: Int = 12): List<Skill> {
        val words = query.lowercase().split(Regex("[^a-z0-9.+#-]+")).filter { it.length > 1 }
        if (words.isEmpty()) return skills.take(limit)
        return skills
            .map { s ->
                val name = s.name.lowercase()
                val desc = s.description.lowercase()
                s to words.sumOf { w -> (if (name.contains(w)) 3 else 0) + (if (desc.contains(w)) 1 else 0) }
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    private fun parse(file: File): Skill {
        val text = file.readText()
        var name: String? = null
        var description: String? = null
        if (text.startsWith("---")) {
            val end = text.indexOf("\n---", 3)
            if (end > 0) {
                val lines = text.substring(3, end).lines()
                var i = 0
                while (i < lines.size) {
                    val line = lines[i]
                    val m = Regex("^([A-Za-z_-]+):\\s*(.*)$").find(line)
                    if (m != null) {
                        val key = m.groupValues[1]
                        var value = m.groupValues[2].trim()
                        if (value == ">" || value == "|" || value == ">-" || value == "|-") {
                            val sb = StringBuilder()
                            while (i + 1 < lines.size && (lines[i + 1].startsWith(" ") || lines[i + 1].isBlank())) {
                                i++
                                sb.append(lines[i].trim()).append(' ')
                            }
                            value = sb.toString().trim()
                        }
                        value = value.removeSurrounding("\"").removeSurrounding("'")
                        when (key) {
                            "name" -> name = value
                            "description" -> description = value
                        }
                    }
                    i++
                }
            }
        }
        val dir = file.parentFile!!
        val relative = dir.path.removePrefix(skillsDir.path).trimStart('/')
        return Skill(
            name = name?.takeIf { it.isNotBlank() } ?: dir.name,
            description = description ?: "",
            dir = dir,
            source = relative.substringBefore('/').ifEmpty { dir.name },
        )
    }

    /** Text returned to the model by load_skill. */
    fun load(name: String): String {
        val s = get(name) ?: return "ERROR: no skill named '$name'. Use find_skills to search."
        val md = File(s.dir, "SKILL.md").let { if (it.exists()) it else s.dir.listFiles()?.firstOrNull { f -> f.name.equals("SKILL.md", true) } }
            ?: return "ERROR: SKILL.md missing for '$name'."
        val content = md.readText().let { if (it.length > 40_000) it.take(40_000) + "\n[...truncated]" else it }
        val files = s.dir.walkTopDown().maxDepth(3)
            .filter { it.isFile && it != md }
            .take(60)
            .map { it.path.removePrefix(s.dir.path).trimStart('/') }
            .toList()
        val fileList = if (files.isEmpty()) "" else
            "\nOther files in this skill (read with read_file using the full folder path if needed):\n" +
                files.joinToString("\n") { "- $it" } + "\n"
        return "Skill: ${s.name}\nFolder: ${s.dir.path}\n$fileList\n----- SKILL.md -----\n$content"
    }

    /**
     * Downloads a GitHub repo as a zip and extracts it into skillsDir/<repo>.
     * Accepts "owner/repo", "https://github.com/owner/repo" or ".../tree/<branch>".
     */
    suspend fun installFromGitHub(input: String): String = withContext(Dispatchers.IO) {
        val trimmed = input.trim().removeSuffix("/").removeSuffix(".git")
        val match = Regex("github\\.com/([^/\\s]+)/([^/\\s#?]+)(?:/tree/([^/\\s#?]+))?").find(trimmed)
            ?: Regex("^([\\w.-]+)/([\\w.-]+)$").find(trimmed)
            ?: throw IllegalArgumentException("GitHub link samajh nahi aaya. Misal: https://github.com/owner/repo")
        val owner = match.groupValues[1]
        val repo = match.groupValues[2].removeSuffix(".git")
        val branch = match.groupValues.getOrNull(3)?.takeIf { it.isNotBlank() }
        val url = if (branch != null) "https://github.com/$owner/$repo/archive/refs/heads/$branch.zip"
        else "https://github.com/$owner/$repo/archive/HEAD.zip"

        cacheDir.mkdirs()
        val zipFile = File(cacheDir, "skills-download.zip")
        client.newCall(Request.Builder().url(url).header("User-Agent", "FreeLLMRouter").build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Download failed: HTTP ${resp.code} ($url)")
            val body = resp.body ?: throw IllegalStateException("Empty download")
            zipFile.outputStream().use { out -> body.byteStream().copyTo(out) }
        }

        val target = File(skillsDir, repo)
        if (target.exists()) target.deleteRecursively()   // re-install = update
        target.mkdirs()
        val targetPath = target.canonicalPath
        var total = 0L
        var files = 0

        ZipInputStream(zipFile.inputStream().buffered()).use { zin ->
            while (true) {
                val entry = zin.nextEntry ?: break
                // Strip GitHub's "<repo>-<branch>/" top folder.
                val rel = entry.name.substringAfter('/', "")
                if (rel.isEmpty() || rel.startsWith(".github/") || rel.startsWith(".git/")) continue
                val out = File(target, rel).canonicalFile
                if (!out.path.startsWith(targetPath + File.separator)) continue   // zip-slip guard
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { o -> total += zin.copyTo(o) }
                    files++
                    if (total > 300L * 1024 * 1024) throw IllegalStateException("Repo too large (>300 MB)")
                }
            }
        }
        zipFile.delete()

        refresh()
        val count = skills.count { it.source == repo }
        if (count == 0) "⚠️ $repo download ho gaya ($files files) lekin is mein koi SKILL.md nahi mila."
        else "✅ $repo install ho gaya: $count skills."
    }

    fun deleteSource(source: String) {
        val dir = File(skillsDir, source).canonicalFile
        if (dir.path.startsWith(skillsDir.canonicalPath + File.separator)) dir.deleteRecursively()
        refresh()
    }
}
