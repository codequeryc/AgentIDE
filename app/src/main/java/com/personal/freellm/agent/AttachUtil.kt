package com.personal.freellm.agent

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File

/** Helpers for non-image attachments: small text files go inline, everything else is copied into the workspace. */
object AttachUtil {
    private const val MAX_INLINE_BYTES = 200_000

    fun displayName(context: Context, uri: Uri): String {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0)?.let { return it }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    /** Text block for the model describing one attached file. */
    fun describe(context: Context, uri: Uri, workspace: File): String {
        val name = displayName(context, uri)
        val bytes = ByteArrayOutputStream()
        var tooBig = false
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                bytes.write(buf, 0, n)
                if (bytes.size() > MAX_INLINE_BYTES) { tooBig = true; break }
            }
        } ?: return "[Attached file: $name — could not be opened]"

        val head = bytes.toByteArray().take(4096)
        val looksBinary = head.any { it.toInt() == 0 }
        if (!tooBig && !looksBinary) {
            return "[Attached file: $name]\n${bytes.toString(Charsets.UTF_8.name())}\n[end of $name]"
        }

        // Too large or binary: save a copy in the workspace so the agent can use its file tools on it.
        val dir = File(workspace, "attachments").apply { mkdirs() }
        var dest = File(dir, name.replace('/', '_'))
        var i = 1
        while (dest.exists()) { dest = File(dir, "${i++}_" + name.replace('/', '_')) }
        context.contentResolver.openInputStream(uri)?.use { input -> dest.outputStream().use { input.copyTo(it) } }
        val kb = dest.length() / 1024
        val why = if (looksBinary) "binary file" else "large file"
        return "[Attached file: $name ($why, $kb KB) saved at ${dest.path}. It is not shown inline; read it with your file tools if it is readable text.]"
    }
}
