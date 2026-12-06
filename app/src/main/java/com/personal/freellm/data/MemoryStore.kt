package com.personal.freellm.data

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject

data class MemoryItem(val id: Int, val text: String, val ts: Long)

/** Long-term memory: short facts the agent saves about the user. Survives new chats and app restarts. */
class MemoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("agent_memory", Context.MODE_PRIVATE)
    val items = mutableStateListOf<MemoryItem>()

    init {
        runCatching {
            val arr = JSONArray(prefs.getString("items", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                items.add(MemoryItem(o.getInt("id"), o.getString("text"), o.optLong("ts")))
            }
        }
    }

    private fun save() {
        val arr = JSONArray()
        items.toList().forEach { arr.put(JSONObject().put("id", it.id).put("text", it.text).put("ts", it.ts)) }
        prefs.edit().putString("items", arr.toString()).apply()
    }

    @Synchronized
    fun add(text: String): String {
        val t = text.trim().replace("\n", " ").take(MAX_LEN)
        if (t.isEmpty()) return "ERROR: empty fact."
        if (items.any { it.text.equals(t, ignoreCase = true) }) return "Already remembered."
        if (items.size >= MAX_ITEMS) return "ERROR: memory is full ($MAX_ITEMS). Forget something first."
        val id = (items.maxOfOrNull { it.id } ?: 0) + 1
        items.add(MemoryItem(id, t, System.currentTimeMillis()))
        save()
        return "Remembered (id $id)."
    }

    @Synchronized
    fun remove(id: Int): Boolean {
        val removed = items.removeAll { it.id == id }
        if (removed) save()
        return removed
    }

    @Synchronized
    fun clear() {
        items.clear()
        save()
    }

    /** Text appended to the system prompt on every request. */
    fun promptSection(): String {
        val saved = if (items.isEmpty()) "(nothing saved yet)"
        else items.toList().joinToString("\n") { "- [${it.id}] ${it.text}" }
        return """

Long-term memory:
You have persistent memory that survives new chats and app restarts. When the user shares a durable fact or preference about themselves or their projects, or says "yaad rakho" / "remember this", call remember with ONE short fact (one fact per call). If they ask you to forget something, call forget with its id. Never save passwords, OTPs, card numbers or other secrets, and do not save temporary things. Do not announce every save and do not recite the memory; just use it naturally.
Saved memories:
$saved"""
    }

    companion object {
        const val MAX_LEN = 300
        const val MAX_ITEMS = 100
    }
}
