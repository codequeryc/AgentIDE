package com.personal.freellm.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ProviderStats(
    val requests: Int = 0,
    val ok: Int = 0,
    val failed: Int = 0,
    val tokens: Long = 0,
    val lastLatencyMs: Long = 0,
    val lastError: String? = null,
    val lastModel: String? = null,
)

/** In-memory usage counters per provider (reset when the app process dies). */
class StatsRepo {
    private val _stats = MutableStateFlow<Map<String, ProviderStats>>(emptyMap())
    val stats: StateFlow<Map<String, ProviderStats>> = _stats.asStateFlow()

    fun record(providerId: String, model: String, success: Boolean, tokens: Long, latencyMs: Long, error: String?) {
        _stats.update { map ->
            val s = map[providerId] ?: ProviderStats()
            map + (providerId to s.copy(
                requests = s.requests + 1,
                ok = s.ok + if (success) 1 else 0,
                failed = s.failed + if (success) 0 else 1,
                tokens = s.tokens + tokens,
                lastLatencyMs = latencyMs,
                lastError = if (success) s.lastError else error,
                lastModel = model,
            ))
        }
    }

    fun reset() {
        _stats.value = emptyMap()
    }
}
