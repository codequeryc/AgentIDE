package com.personal.freellm.server

import com.personal.freellm.FreeLlmApp
import com.personal.freellm.router.RouterException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Tiny OpenAI-compatible HTTP server bound to 127.0.0.1 only, so just apps on
 * this phone can reach it. Endpoints:
 *   GET  /health
 *   GET  /v1/models
 *   POST /v1/chat/completions   (stream=true is answered as SSE in one chunk)
 */
class LocalApiServer(private val app: FreeLlmApp, private val port: Int) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null

    @Throws(IOException::class)
    fun start() {
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port))
        serverSocket = ss
        scope.launch {
            while (isActive) {
                val socket = try {
                    ss.accept()
                } catch (e: IOException) {
                    break
                }
                launch { handle(socket) }
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        scope.cancel()
    }

    private suspend fun handle(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 30_000
            val input = BufferedInputStream(s.getInputStream())
            val out = s.getOutputStream()

            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val path = parts[1].substringBefore("?").trimEnd('/').ifEmpty { "/" }

            val headers = HashMap<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }
            val length = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 20_000_000) ?: 0
            val bodyBytes = ByteArray(length)
            var read = 0
            while (read < length) {
                val n = input.read(bodyBytes, read, length - read)
                if (n < 0) break
                read += n
            }
            val body = String(bodyBytes, 0, read, Charsets.UTF_8)

            try {
                route(method, path, headers, body, out)
            } catch (e: Exception) {
                sendJson(out, 500, errorJson(e.message ?: "internal error", "server_error"))
            }
        }
    }

    private suspend fun route(
        method: String,
        path: String,
        headers: Map<String, String>,
        body: String,
        out: OutputStream,
    ) {
        if (method == "OPTIONS") {
            send(out, 204, ByteArray(0), "text/plain")
            return
        }
        if (method == "GET" && (path == "/" || path == "/health")) {
            sendJson(out, 200, JSONObject().put("status", "ok").put("name", "free-llm-router"))
            return
        }

        // Auth: accept "Authorization: Bearer <key>" or "x-api-key: <key>"
        val expected = app.store.unifiedKey.value
        val given = headers["authorization"]?.removePrefix("Bearer ")?.removePrefix("bearer ")?.trim()
            ?: headers["x-api-key"]?.trim()
        if (given != expected) {
            sendJson(out, 401, errorJson("Invalid API key. Use the key shown in the Server tab.", "invalid_api_key"))
            return
        }

        when {
            method == "GET" && path == "/v1/models" -> sendJson(out, 200, modelsJson())
            method == "POST" && path == "/v1/chat/completions" -> chatCompletions(body, out)
            else -> sendJson(out, 404, errorJson("Not found: $method $path", "not_found"))
        }
    }

    private fun modelsJson(): JSONObject {
        val data = JSONArray()
        fun add(id: String, owner: String) = data.put(
            JSONObject().put("id", id).put("object", "model").put("created", 0).put("owned_by", owner)
        )
        add("auto", "router")
        app.store.providers.value.filter { it.enabled && it.hasKey }.forEach { p ->
            add(p.id, p.name)
            p.models.forEach { m -> add("${p.id}/$m", p.name) }
        }
        return JSONObject().put("object", "list").put("data", data)
    }

    private suspend fun chatCompletions(body: String, out: OutputStream) {
        val req = runCatching { JSONObject(body) }.getOrNull()
        if (req == null || req.optJSONArray("messages") == null) {
            sendJson(out, 400, errorJson("Body must be JSON with a 'messages' array.", "invalid_request_error"))
            return
        }
        val stream = req.optBoolean("stream", false)
        val preferred = req.optString("model", "auto")

        val result = try {
            app.router.chat(req, preferred)
        } catch (e: RouterException) {
            sendJson(out, 502, errorJson(e.message ?: "routing failed", "router_error"))
            return
        }

        val resp = result.response
        val routedVia = "${result.providerId}/${result.model}"
        val extra = mapOf("X-Routed-Via" to routedVia)

        if (!stream) {
            sendJson(out, 200, resp, extra)
            return
        }

        // Fake streaming: send the full answer as one SSE chunk, then a finish chunk.
        val id = resp.optString("id", "chatcmpl-local")
        val created = resp.optLong("created", System.currentTimeMillis() / 1000)
        val model = resp.optString("model", result.model)
        val choice = resp.getJSONArray("choices").getJSONObject(0)
        val message = choice.optJSONObject("message") ?: JSONObject()

        val delta = JSONObject().put("role", "assistant")
        if (!message.isNull("content")) delta.put("content", message.optString("content"))
        message.optJSONArray("tool_calls")?.let { calls ->
            for (i in 0 until calls.length()) calls.getJSONObject(i).put("index", i)
            delta.put("tool_calls", calls)
        }

        fun chunk(d: JSONObject, finish: String?) = JSONObject()
            .put("id", id).put("object", "chat.completion.chunk")
            .put("created", created).put("model", model)
            .put("choices", JSONArray().put(
                JSONObject().put("index", 0).put("delta", d).put("finish_reason", finish ?: JSONObject.NULL)
            ))

        val sse = StringBuilder()
        sse.append("data: ").append(chunk(delta, null)).append("\n\n")
        val finalChunk = chunk(JSONObject(), choice.optString("finish_reason", "stop"))
        resp.optJSONObject("usage")?.let { finalChunk.put("usage", it) }
        sse.append("data: ").append(finalChunk).append("\n\n")
        sse.append("data: [DONE]\n\n")
        send(out, 200, sse.toString().toByteArray(Charsets.UTF_8), "text/event-stream", extra)
    }

    // ---------- HTTP helpers ----------

    private fun errorJson(message: String, type: String) =
        JSONObject().put("error", JSONObject().put("message", message).put("type", type))

    private fun sendJson(out: OutputStream, code: Int, json: JSONObject, extra: Map<String, String> = emptyMap()) =
        send(out, code, json.toString().toByteArray(Charsets.UTF_8), "application/json", extra)

    private fun send(
        out: OutputStream,
        code: Int,
        body: ByteArray,
        contentType: String,
        extra: Map<String, String> = emptyMap(),
    ) {
        val head = StringBuilder()
            .append("HTTP/1.1 ").append(code).append(' ').append(reason(code)).append("\r\n")
            .append("Content-Type: ").append(contentType).append("\r\n")
            .append("Content-Length: ").append(body.size).append("\r\n")
            .append("Access-Control-Allow-Origin: *\r\n")
            .append("Access-Control-Allow-Headers: *\r\n")
            .append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            .append("Cache-Control: no-cache\r\n")
            .append("Connection: close\r\n")
        extra.forEach { (k, v) -> head.append(k).append(": ").append(v).append("\r\n") }
        head.append("\r\n")
        out.write(head.toString().toByteArray(Charsets.ISO_8859_1))
        out.write(body)
        out.flush()
    }

    private fun reason(code: Int) = when (code) {
        200 -> "OK"; 204 -> "No Content"; 400 -> "Bad Request"; 401 -> "Unauthorized"
        404 -> "Not Found"; 502 -> "Bad Gateway"; else -> "Error"
    }

    /** Reads one CRLF-terminated header line; null on EOF. */
    private fun readLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (buf.size() == 0) null else buf.toString("ISO-8859-1")
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
            if (buf.size() > 16_384) break
        }
        return buf.toString("ISO-8859-1")
    }
}
