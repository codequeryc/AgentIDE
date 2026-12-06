package com.personal.freellm.agent

import android.content.Context
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * The agent's own Linux userland (a Termux-style prefix built for THIS app's package name).
 *
 *   files/usr   -> bash, coreutils, java, git, aapt2 ...   (PREFIX)
 *   files/home  -> gradle caches, android-sdk, agent_builds (HOME)
 *
 * The prefix is produced by .github/workflows/build-bootstrap.yml and installed once with [install].
 * This only works because the app targets SDK 28 (newer targets may not exec files from app data).
 */
class LinuxEnv(private val context: Context) {

    val prefix: File = File(context.filesDir, "usr")
    val home: File = File(context.filesDir, "home")
    val tmp: File = File(context.filesDir, "tmp")
    val logDir: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "build-logs")

    val bash: File get() = File(prefix, "bin/bash")
    val sdkDir: File get() = File(home, "android-sdk")

    fun bootstrapInstalled(): Boolean = bash.isFile && bash.canExecute()

    /** SDK + gradle.properties override written by agent_setup.sh (marker file). */
    fun toolchainReady(): Boolean = File(home, ".agent_ready").isFile

    /** Null when ready, otherwise a human-readable problem the agent can pass on to the user. */
    fun problem(): String? = when {
        !bootstrapInstalled() ->
            "Linux build environment is not installed yet. Tell the user to open Settings -> Linux environment and tap Install; do not retry until they say it is done."
        !toolchainReady() ->
            "Linux is installed but the Android SDK is not set up yet. Tell the user to open Settings -> Linux environment and tap Install again to finish the SDK setup."
        else -> null
    }

    fun environment(): Map<String, String> = mapOf(
        "HOME" to home.path,
        "PREFIX" to prefix.path,
        "TMPDIR" to tmp.path,
        "PATH" to "${prefix.path}/bin:${prefix.path}/bin/applets",
        "LANG" to "en_US.UTF-8",
        "TERM" to "xterm-256color",
        "JAVA_HOME" to "${prefix.path}/lib/jvm/java-17-openjdk",
        "ANDROID_HOME" to sdkDir.path,
        "ANDROID_SDK_ROOT" to sdkDir.path,
        "SHELL" to "${prefix.path}/bin/bash",
    )

    // ---------------------------------------------------------------- bootstrap install

    /**
     * Installs the bootstrap zip. Order: a zip you copied to Download/ (no network needed),
     * otherwise [url]. [onStatus] gets short progress lines.
     */
    suspend fun install(
        url: String,
        sideloadName: String = SIDELOAD_NAME,
        onStatus: (String) -> Unit,
    ): String? = withContext(Dispatchers.IO) {
        try {
            if (bootstrapInstalled()) return@withContext null
            val zip = File(context.cacheDir, "bootstrap.zip")
            val sideload = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                sideloadName,
            )
            if (sideload.isFile) {
                onStatus("Download folder se $sideloadName mil gaya, copy kar raha hoon…")
                sideload.copyTo(zip, overwrite = true)
            } else {
                if (url.isBlank() || url.contains("YOUR_GITHUB_USER")) {
                    return@withContext "Bootstrap URL set nahi hai. Ya to LinuxEnv.kt mein URL badlo, " +
                        "ya $sideloadName ko phone ke Download folder mein rakho, ya 'ZIP file se' option use karo (see BOOTSTRAP.md)."
                }
                download(url, zip, onStatus)?.let { return@withContext it }
            }
            extract(zip, onStatus)?.let { return@withContext it }
            zip.delete()
            null
        } catch (e: Exception) {
            "Install failed: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    /** Install from a zip the user picked (already copied to app storage). */
    suspend fun installFromZip(zip: File, onStatus: (String) -> Unit): String? = withContext(Dispatchers.IO) {
        try {
            if (bootstrapInstalled()) return@withContext null
            extract(zip, onStatus)
        } catch (e: Exception) {
            "Install failed: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    /** Removes the Linux prefix (keeps ~/ so the SDK and Gradle caches survive a reinstall). */
    fun removePrefix() {
        prefix.deleteRecursively()
        File(home, ".agent_ready").delete()
    }

    private fun download(url: String, dest: File, onStatus: (String) -> Unit): String? {
        val client = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).followRedirects(true).build()
        client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) return "Download failed: HTTP ${resp.code} for $url"
            val body = resp.body ?: return "Download failed: empty response"
            val total = body.contentLength()
            var done = 0L
            var lastReport = 0L
            body.byteStream().use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done - lastReport > 2_000_000) {
                            lastReport = done
                            onStatus("Download: ${done / 1_000_000} MB" + if (total > 0) " / ${total / 1_000_000} MB" else "")
                        }
                    }
                }
            }
        }
        return null
    }

    /** Termux bootstrap format: normal entries + SYMLINKS.txt with lines "target←linkpath". */
    private fun extract(zip: File, onStatus: (String) -> Unit): String? {
        val staging = File(context.filesDir, "usr-staging")
        staging.deleteRecursively()
        staging.mkdirs()
        val symlinks = mutableListOf<Pair<String, String>>()
        var count = 0
        ZipInputStream(zip.inputStream().buffered()).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                if (e.name == "SYMLINKS.txt") {
                    zin.readBytes().toString(Charsets.UTF_8).lineSequence().filter { it.isNotBlank() }.forEach {
                        val p = it.split('←')
                        if (p.size == 2) symlinks += p[0] to p[1]
                    }
                    continue
                }
                val out = File(staging, e.name).canonicalFile
                if (!out.path.startsWith(staging.canonicalPath + File.separator)) return "Bad zip entry: ${e.name}"
                if (e.isDirectory) { out.mkdirs(); continue }
                out.parentFile?.mkdirs()
                FileOutputStream(out).use { zin.copyTo(it) }
                if (e.name.startsWith("bin/") || e.name.startsWith("libexec") ||
                    e.name.startsWith("lib/apt/apt-helper") || e.name.startsWith("lib/apt/methods") ||
                    e.name.contains("/bin/")
                ) out.setExecutable(true, false)
                if (++count % 500 == 0) onStatus("Extract: $count files…")
            }
        }
        for ((target, link) in symlinks) {
            val l = File(staging, link)
            l.parentFile?.mkdirs()
            runCatching { Files.deleteIfExists(l.toPath()) }
            Files.createSymbolicLink(l.toPath(), java.nio.file.Paths.get(target))
        }
        prefix.deleteRecursively()
        if (!staging.renameTo(prefix)) return "Could not move bootstrap into place."
        home.mkdirs(); tmp.mkdirs(); logDir.mkdirs()
        // Anything under usr/bin and usr/lib/jvm must stay executable even if the zip lacked modes.
        File(prefix, "bin").listFiles()?.forEach { runCatching { it.setExecutable(true, false) } }
        File(prefix, "lib/jvm").walkTopDown().filter { it.isFile && it.parentFile?.name == "bin" }
            .forEach { runCatching { it.setExecutable(true, false) } }
        onStatus("Bootstrap install ho gaya ($count files, ${symlinks.size} symlinks).")
        return if (bootstrapInstalled()) null else "Bootstrap extracted but bin/bash is missing: wrong zip?"
    }

    companion object {
        /** Full: base + java 17 + git + aapt2 (what the Gradle build needs). Release assets of build-bootstrap.yml. */
        const val FULL_SIDELOAD = "agent-bootstrap-aarch64.zip"
        const val FULL_URL = "https://github.com/YOUR_GITHUB_USER/agent-bootstrap/releases/latest/download/$FULL_SIDELOAD"
        /** Minimal: only the clean base (bash, coreutils, curl): a shell, no APK builds. */
        const val MINIMAL_SIDELOAD = "agent-bootstrap-minimal-aarch64.zip"
        const val MINIMAL_URL = "https://github.com/YOUR_GITHUB_USER/agent-bootstrap/releases/latest/download/$MINIMAL_SIDELOAD"

        const val SIDELOAD_NAME = FULL_SIDELOAD
        const val DEFAULT_BOOTSTRAP_URL = FULL_URL
    }
}
