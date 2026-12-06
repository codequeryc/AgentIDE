package com.personal.freellm.router

import com.personal.freellm.data.Provider
import com.personal.freellm.data.ProviderStore
import com.personal.freellm.data.StatsRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class RouterException(message: String) : Exception(message)

data class RouteResult(
    val response: JSONObject,
    val providerId: String,
    val providerName: String,
    val model: String,
    val latencyMs: Long,
    val failedAttempts: List<String>,
)

/** One (provider, model, API key) combination. [keyIdx] is the key's position in the provider's key list. */
data class Candidate(val provider: Provider, val model: String, val keyIdx: Int, val apiKey: String) {
    /** Cooldown id. Starts with "providerId|" so the Usage screen can still group it. */
    val key: String get() = "${provider.id}|$model#k${keyIdx + 1}"
    /** Cooldown id of the key itself (used when the key is rejected: 401/403). */
    val keyOnly: String get() = "${provider.id}#k${keyIdx + 1}"
}

/**
 * Picks the first healthy (provider, model) pair in priority order and falls
 * over to the next one on rate limits, auth errors, server errors or timeouts.
 * Failing pairs are put on a cooldown so later requests skip them for a while.
 */
class LlmRouter(
    private val store: ProviderStore,
    private val stats: StatsRepo,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /** key = "providerId|model", value = epoch ms until which it is skipped. */
    private val cooldownUntil = ConcurrentHashMap<String, Long>()

    /** Round-robin counter per provider, so requests spread over all keys of a provider. */
    private val rr = ConcurrentHashMap<String, Int>()

    fun cooldownSnapshot(): Map<String, Long> {
        val now = System.currentTimeMillis()
        return cooldownUntil.filterValues { it > now }
    }

    fun clearCooldowns() = cooldownUntil.clear()

    /**
     * @param preferred "auto", a provider id, or "providerId/model".
     * @param onlyPreferred if true, never fall back to other providers (used by "Test").
     */
    fun candidates(preferred: String?, onlyPreferred: Boolean = false): List<Candidate> {
        val usable = store.providers.value.filter { it.enabled && it.hasKey }
        val all = usable.flatMap { p ->
            val keys = store.apiKeys(p)
            if (keys.isEmpty()) return@flatMap emptyList<Candidate>()
            // Rotate the key order so each request starts with a different key.
            val start = if (onlyPreferred) 0 else (rr[p.id] ?: 0) % keys.size
            val rotated = keys.indices.map { (start + it) % keys.size }
            p.models.flatMap { m -> rotated.map { i -> Candidate(p, m, i, keys[i]) } }
        }
        if (preferred.isNullOrBlank() || preferred == "auto") return all

        val pinned = all.filter {
            it.provider.id == preferred || "${it.provider.id}/${it.model}" == preferred || it.model == preferred
        }
        return if (onlyPreferred) pinned else pinned + (all - pinned.toSet())
    }

    suspend fun chat(
        request: JSONObject,
        preferred: String? = "auto",
        onlyPreferred: Boolean = false,
    ): RouteResult = withContext(Dispatchers.IO) {
        val candidates = candidates(preferred, onlyPreferred)
        if (!onlyPreferred) {
            // advance the rotation for next time
            candidates.map { it.provider.id }.distinct().forEach { id -> rr[id] = (rr[id] ?: 0) + 1 }
        }
        if (candidates.isEmpty()) {
            throw RouterException(
                if (onlyPreferred) "This provider is disabled or has no API key."
                else "No enabled provider with an API key. Add keys in the Providers tab."
            )
        }

        val now = System.currentTimeMillis()
        val ordered = if (hasImages(request)) {
            // Put models that look vision-capable first; text-only ones stay as a last resort.
            candidates.sortedBy { if (looksVision(it.model)) 0 else 1 }
        } else candidates
        fun until(c: Candidate) = maxOf(cooldownUntil[c.key] ?: 0L, cooldownUntil[c.keyOnly] ?: 0L)
        val ready = ordered.filter { until(it) <= now }
        // If everything is cooling down, still try — soonest-to-recover first.
        val order = ready.ifEmpty { ordered.sortedBy { until(it) } }
        val failures = mutableListOf<String>()

        for (c in order) {
            val p = c.provider
            val body = JSONObject(request.toString()).apply {
                put("model", c.model)
                put("stream", false)
                remove("stream_options")
                // Gemini adds "extra_content" (thought signatures) to tool calls; other
                // providers may reject that unknown field, so strip it for them.
                if (!p.baseUrl.contains("googleapis.com")) stripExtraContent(this)
            }
            val started = System.currentTimeMillis()
            try {
                val httpRequest = Request.Builder()
                    .url(p.baseUrl.trimEnd('/') + "/chat/completions")
                    .header("Authorization", "Bearer ${c.apiKey}")
                    .header("Content-Type", "application/json")
                    .post(body.toString().toRequestBody(jsonType))
                    .build()

                client.newCall(httpRequest).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    val latency = System.currentTimeMillis() - started

                    if (resp.isSuccessful) {
                        val json = JSONObject(text)
                        val choices = json.optJSONArray("choices")
                        if (choices == null || choices.length() == 0) {
                            throw RouterException("Empty response (no choices)")
                        }
                        val tokens = json.optJSONObject("usage")?.optLong("total_tokens", 0L) ?: 0L
                        stats.record(p.id, c.model, true, tokens, latency, null)
                        cooldownUntil.remove(c.key)
                        return@withContext RouteResult(json, p.id, p.name, c.model, latency, failures)
                    }

                    val err = "HTTP ${resp.code}: ${extractError(text)}"
                    val cooldownMs = cooldownFor(resp)
                    val badKey = resp.code == 401 || resp.code == 403
                    if (cooldownMs > 0) {
                        // Bad key: park the key for every model. Otherwise only this model+key.
                        val target = if (badKey) c.keyOnly else c.key
                        cooldownUntil[target] = System.currentTimeMillis() + cooldownMs
                    }
                    stats.record(p.id, c.model, false, 0, latency, err)
                    failures += "${p.name} / ${c.model} [key ${c.keyIdx + 1}] → $err"
                }
            } catch (e: Exception) {
                val latency = System.currentTimeMillis() - started
                val err = e.message ?: e.javaClass.simpleName
                cooldownUntil[c.key] = System.currentTimeMillis() + 30_000
                stats.record(p.id, c.model, false, 0, latency, err)
                failures += "${p.name} / ${c.model} [key ${c.keyIdx + 1}] → $err"
            }
        }
        throw RouterException("All providers failed:\n" + failures.joinToString("\n"))
    }

    private fun hasImages(request: JSONObject): Boolean {
        val msgs = request.optJSONArray("messages") ?: return false
        for (i in 0 until msgs.length()) {
            val c = msgs.optJSONObject(i)?.optJSONArray("content") ?: continue
            for (j in 0 until c.length()) if (c.optJSONObject(j)?.optString("type") == "image_url") return true
        }
        return false
    }

    private fun looksVision(model: String): Boolean {
        val m = model.lowercase()
        return listOf("gemini", "vision", "-vl", "vl-", "llama-4", "scout", "maverick", "pixtral", "gpt-4o", "gpt-5",
            "gemma-3", "gemma3", "mistral-small", "mistral-medium", "openrouter/free", "omni", "claude").any { m.contains(it) }
    }

    private fun cooldownFor(resp: Response): Long = when (resp.code) {
        429 -> resp.header("Retry-After")?.toLongOrNull()?.times(1000)?.coerceIn(5_000, 3_600_000) ?: 60_000
        401, 403 -> 10 * 60_000L          // bad key: don't hammer it
        404 -> 10 * 60_000L               // model id probably renamed/removed
        408, in 500..599 -> 30_000L
        else -> 0L                        // 400 etc: maybe request-specific, just move on
    }

    private fun stripExtraContent(body: JSONObject) {
        val messages = body.optJSONArray("messages") ?: return
        for (i in 0 until messages.length()) {
            val m = messages.optJSONObject(i) ?: continue
            m.remove("extra_content")
            val calls = m.optJSONArray("tool_calls") ?: continue
            for (j in 0 until calls.length()) calls.optJSONObject(j)?.remove("extra_content")
        }
    }

    private fun extractError(text: String): String {
        val msg = runCatching {
            val o = JSONObject(text)
            o.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: o.optString("message").takeIf { it.isNotBlank() }
        }.getOrNull()
        return (msg ?: text).replace('\n', ' ').take(200)
    }
}
