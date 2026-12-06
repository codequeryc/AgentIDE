package com.personal.freellm.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.personal.freellm.FreeLlmApp
import com.personal.freellm.data.Provider
import com.personal.freellm.server.ServerService
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FreeLlmApp

    val providers = app.store.providers
    val stats = app.stats.stats
    val unifiedKey = app.store.unifiedKey
    val serverRunning = ServerService.running
    val serverError = ServerService.lastError

    // ---------- Providers ----------
    val testResults = mutableStateMapOf<String, String>()

    fun testProvider(p: Provider) {
        testResults[p.id] = "Testing…"
        viewModelScope.launch {
            val req = JSONObject()
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "Reply with just: OK")))
                .put("max_tokens", 20)
            testResults[p.id] = try {
                val r = app.router.chat(req, p.id, onlyPreferred = true)
                val note = if (r.failedAttempts.isEmpty()) "" else " (${r.failedAttempts.size} model(s) failed first)"
                "Working: ${r.model} · ${r.latencyMs} ms$note"
            } catch (e: Exception) {
                "Failed: " + (e.message ?: "failed")
            }
        }
    }

    fun saveProvider(p: Provider, newKey: String?, append: Boolean = false) = app.store.upsert(p, newKey, append)
    fun keyCount(p: Provider): Int = app.store.keyCount(p)
    fun deleteProvider(id: String) = app.store.delete(id)
    fun moveProvider(id: String, delta: Int) = app.store.move(id, delta)
    fun setEnabled(id: String, enabled: Boolean) = app.store.setEnabled(id, enabled)
    fun restoreDefaults() = app.store.restoreDefaults()

    // ---------- Server ----------
    val port: Int get() = app.store.port
    fun setPort(value: Int) = app.store.setPort(value)
    fun regenerateKey() = app.store.regenerateUnifiedKey()
    fun startServer(context: Context) = ServerService.start(context)
    fun stopServer(context: Context) = ServerService.stop(context)

    // ---------- Stats ----------
    fun cooldowns(): Map<String, Long> = app.router.cooldownSnapshot()
    fun clearCooldowns() = app.router.clearCooldowns()
    fun resetStats() = app.stats.reset()
}
