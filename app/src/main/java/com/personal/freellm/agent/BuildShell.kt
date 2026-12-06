package com.personal.freellm.agent

import android.content.Context
import android.os.PowerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * Runs bash scripts inside the agent's own Linux prefix ([LinuxEnv]) with a plain ProcessBuilder.
 * No Termux, no intents, no permissions. Output goes to a log file (and the live panel);
 * the exit code goes to a ".status" file, so a build that outlives the wait time can still be read later.
 */
class BuildShell(private val context: Context) {

    data class Run(
        val id: String,
        val started: Boolean,
        val exitCode: Int?,      // null = still running (timed out waiting)
        val log: String,
        val logFile: File,
    )

    val env = LinuxEnv(context)

    fun problem(): String? = env.problem()

    /** Like [problem] but only requires the bootstrap (used by setup itself and run_shell). */
    fun bootstrapProblem(): String? =
        if (env.bootstrapInstalled()) null else "Linux build environment is not installed yet. Tell the user to open Settings -> Linux environment and tap Install."

    suspend fun run(script: String, timeoutSec: Int, onLog: (String) -> Unit): Run = withContext(Dispatchers.IO) {
        val id = System.currentTimeMillis().toString()
        env.logDir.mkdirs(); env.home.mkdirs(); env.tmp.mkdirs()
        val log = File(env.logDir, "$id.log")
        val status = File(env.logDir, "$id.status")

        val wrapper = buildString {
            append("[ -f \"\$HOME/.agent_env\" ] && . \"\$HOME/.agent_env\"\n")
            // Subshell so a script calling `exit N` can't skip our status line.
            append("(\n").append(script).append("\n)\n")
        }

        val wl = (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "agent:build").apply { setReferenceCounted(false) }
        val procRef = AtomicReference<Process?>(null)
        try {
            wl.acquire(3 * 60 * 60 * 1000L)
            val pb = ProcessBuilder(env.bash.path, "-c", wrapper)
                .directory(env.home)
                .redirectErrorStream(true)
            pb.environment().apply {
                // Start clean: Android's own env (BOOTCLASSPATH, LD_PRELOAD...) must not leak into the prefix.
                val keep = get("ANDROID_ROOT") to get("ANDROID_DATA")
                clear()
                putAll(env.environment())
                keep.first?.let { put("ANDROID_ROOT", it) }
                keep.second?.let { put("ANDROID_DATA", it) }
            }
            val proc = try { pb.start() } catch (e: Exception) {
                return@withContext Run(id, false, null, "Could not start bash: ${e.message}", log)
            }
            procRef.set(proc)

            // Reader + waiter threads keep running even if we stop waiting (long builds).
            Thread {
                runCatching {
                    log.outputStream().buffered().use { out ->
                        proc.inputStream.use { inp ->
                            val buf = ByteArray(8192)
                            while (true) {
                                val n = inp.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n); out.flush()
                            }
                        }
                    }
                }
            }.apply { isDaemon = true }.start()
            Thread {
                val code = runCatching { proc.waitFor() }.getOrDefault(-1)
                runCatching { status.writeText(code.toString()) }
            }.apply { isDaemon = true }.start()

            val deadline = System.currentTimeMillis() + timeoutSec * 1000L
            var lastLen = -1L
            try {
                while (System.currentTimeMillis() < deadline) {
                    delay(700)
                    if (log.exists() && log.length() != lastLen) {
                        lastLen = log.length()
                        runCatching { onLog(readLog(log)) }
                    }
                    if (status.exists()) {
                        delay(300) // let the reader thread flush the tail
                        val code = status.readText().trim().toIntOrNull() ?: -1
                        runCatching { onLog(readLog(log)) }
                        return@withContext Run(id, true, code, readLog(log), log)
                    }
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                // The user pressed stop: kill the shell (a Gradle daemon, if any, keeps running on purpose).
                proc.destroyForcibly()
                throw c
            }
            Run(id, true, null, readLog(log), log)
        } finally {
            // Keep the wake lock only while we are waiting; a still-running build is re-acquired by the next run.
            if (wl.isHeld) wl.release()
        }
    }

    private fun readLog(f: File): String =
        if (f.exists()) f.readText().let { if (it.length > MAX_LOG) "[...earlier output cut...]\n" + it.takeLast(MAX_LOG) else it } else ""

    companion object {
        private const val MAX_LOG = 40_000
    }
}
