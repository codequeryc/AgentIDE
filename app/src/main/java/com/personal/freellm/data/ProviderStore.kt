package com.personal.freellm.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.security.SecureRandom

/** Stores providers (list order = routing priority) and server settings. */
class ProviderStore(context: Context) {
    private val prefs = context.getSharedPreferences("freellm", Context.MODE_PRIVATE)

    private val _providers = MutableStateFlow(load())
    val providers: StateFlow<List<Provider>> = _providers.asStateFlow()

    private val _unifiedKey = MutableStateFlow(loadOrCreateUnifiedKey())
    val unifiedKey: StateFlow<String> = _unifiedKey.asStateFlow()

    val port: Int get() = prefs.getInt("port", 8080)

    fun setPort(value: Int) {
        prefs.edit().putInt("port", value.coerceIn(1024, 65535)).apply()
    }

    private fun load(): List<Provider> {
        val raw = prefs.getString("providers", null) ?: return Provider.defaults()
        val list = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { Provider.fromJson(arr.getJSONObject(it)) }
        }.getOrElse { return Provider.defaults() }
        // One-time migration: add the new built-in providers to existing installs.
        if (prefs.getInt("defaults_ver", 1) < 2) {
            val extra = Provider.defaults().filter { d -> d.id in Provider.V2_IDS && list.none { it.id == d.id } }
            prefs.edit().putInt("defaults_ver", 2).apply()
            if (extra.isNotEmpty()) {
                val merged = list + extra
                val a = JSONArray(); merged.forEach { a.put(it.toJson()) }
                prefs.edit().putString("providers", a.toString()).apply()
                return merged
            }
        }
        return list
    }

    @Synchronized
    private fun save(list: List<Provider>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("providers", arr.toString()).apply()
        _providers.value = list
    }

    /**
     * All API keys of a provider. They are stored as ONE encrypted blob, one key per line
     * (old single-key installs keep working unchanged).
     */
    fun apiKeys(p: Provider): List<String> = parseKeys(KeyCrypto.decrypt(p.encKey))

    fun apiKey(p: Provider): String = apiKeys(p).firstOrNull().orEmpty()

    fun keyCount(p: Provider): Int = apiKeys(p).size

    private fun parseKeys(text: String): List<String> =
        text.split('\n', ',', ';', ' ', '\t', '\r').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    /**
     * Insert or update. [newPlainKey] = null keeps the existing keys, "" clears them.
     * Otherwise it may hold several keys (one per line / comma separated).
     * [append] = true adds them to the existing keys instead of replacing.
     */
    fun upsert(p: Provider, newPlainKey: String?, append: Boolean = false) {
        val encrypted = when (newPlainKey) {
            null -> p.encKey
            else -> {
                val incoming = parseKeys(newPlainKey)
                val all = if (append) (apiKeys(p) + incoming).distinct() else incoming
                KeyCrypto.encrypt(all.joinToString("\n"))
            }
        }
        val updated = p.copy(encKey = encrypted)
        val list = _providers.value.toMutableList()
        val idx = list.indexOfFirst { it.id == p.id }
        if (idx >= 0) list[idx] = updated else list.add(updated)
        save(list)
    }

    fun delete(id: String) = save(_providers.value.filterNot { it.id == id })

    fun setEnabled(id: String, enabled: Boolean) =
        save(_providers.value.map { if (it.id == id) it.copy(enabled = enabled) else it })

    fun move(id: String, delta: Int) {
        val list = _providers.value.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return
        val item = list.removeAt(from)
        list.add(to, item)
        save(list)
    }

    /** Adds back any built-in provider that was deleted. Keys of existing ones are kept. */
    fun restoreDefaults() {
        val current = _providers.value
        val missing = Provider.defaults().filter { d -> current.none { it.id == d.id } }
        save(current + missing)
    }

    private fun loadOrCreateUnifiedKey(): String =
        prefs.getString("unified_key", null) ?: newKey().also {
            prefs.edit().putString("unified_key", it).apply()
        }

    fun regenerateUnifiedKey() {
        val k = newKey()
        prefs.edit().putString("unified_key", k).apply()
        _unifiedKey.value = k
    }

    private fun newKey(): String {
        val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
        return "fla-" + bytes.joinToString("") { "%02x".format(it) }
    }
}
