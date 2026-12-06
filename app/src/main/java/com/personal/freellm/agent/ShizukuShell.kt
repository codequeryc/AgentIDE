package com.personal.freellm.agent

import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.File

/**
 * Runs commands with ADB-shell privileges (uid 2000) through Shizuku.
 * Same idea as `rish` / `adb shell`, but from inside the app.
 */
object ShizukuShell {
    enum class State { NOT_RUNNING, NO_PERMISSION, READY }

    data class Result(val code: Int, val out: String, val err: String) {
        val ok get() = code == 0
        fun text(): String = buildString {
            if (out.isNotBlank()) append(out.trimEnd())
            if (err.isNotBlank()) { if (isNotEmpty()) append("\n"); append("[stderr] ").append(err.trimEnd()) }
            if (isEmpty()) append("(no output)")
            if (code != 0) append("\n[exit code $code]")
        }
    }

    const val REQUEST_CODE = 4242

    fun state(): State = try {
        when {
            !Shizuku.pingBinder() -> State.NOT_RUNNING
            Shizuku.isPreV11() -> State.NOT_RUNNING
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> State.READY
            else -> State.NO_PERMISSION
        }
    } catch (_: Throwable) {
        State.NOT_RUNNING
    }

    fun requestPermission() {
        runCatching { Shizuku.requestPermission(REQUEST_CODE) }
    }

    // Shizuku.newProcess() is private since API 13, so it is called by reflection (the common workaround).
    private val newProcess by lazy {
        Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java,
        ).apply { isAccessible = true }
    }

    suspend fun run(command: String, timeoutMs: Long = 30_000): Result = withContext(Dispatchers.IO) {
        when (state()) {
            State.NOT_RUNNING -> return@withContext Result(-1, "", "Shizuku is not running. Start Shizuku first.")
            State.NO_PERMISSION -> return@withContext Result(-1, "", "Shizuku permission not granted to this app.")
            State.READY -> Unit
        }
        try {
            val process = newProcess.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            var out = ""
            var err = ""
            val outT = Thread { out = process.inputStream.bufferedReader().readText() }.also { it.start() }
            val errT = Thread { err = process.errorStream.bufferedReader().readText() }.also { it.start() }
            val code = withTimeoutOrNull(timeoutMs) {
                withContext(Dispatchers.IO) { process.waitFor() }
            }
            if (code == null) {
                runCatching { process.destroy() }
                return@withContext Result(-1, out.take(MAX), "Timed out after ${timeoutMs / 1000}s")
            }
            outT.join(2000); errT.join(2000)
            Result(code, out.take(MAX), err.take(MAX))
        } catch (e: Throwable) {
            val cause = (e as? java.lang.reflect.InvocationTargetException)?.targetException ?: e
            Result(-1, "", "Shizuku error: ${cause.message ?: cause.javaClass.simpleName}")
        }
    }

    private const val MAX = 20_000
}
