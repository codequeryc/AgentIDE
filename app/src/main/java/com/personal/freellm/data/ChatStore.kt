package com.personal.freellm.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ChatSummary(val id: String, val title: String, val updated: Long)

/** Saves every agent chat (UI log + model history) as a JSON file, with a small index for the list. */
class ChatStore(context: Context) {
    private val dir = File(context.filesDir, "chats").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("chat_index", Context.MODE_PRIVATE)

    private fun file(id: String) = File(dir, "${id.filter { it.isLetterOrDigit() || it == '-' }}.json")

    @Synchronized
    fun list(): List<ChatSummary> {
        val out = mutableListOf<ChatSummary>()
        runCatching {
            val arr = JSONArray(prefs.getString("index", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (file(o.getString("id")).exists()) {
                    out += ChatSummary(o.getString("id"), o.optString("title", "Chat"), o.optLong("updated"))
                }
            }
        }
        return out.sortedByDescending { it.updated }
    }

    private fun writeIndex(list: List<ChatSummary>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("title", it.title).put("updated", it.updated)) }
        prefs.edit().putString("index", arr.toString()).apply()
    }

    @Synchronized
    fun save(id: String, title: String, events: JSONArray, history: JSONArray) {
        val now = System.currentTimeMillis()
        val o = JSONObject().put("id", id).put("title", title).put("updated", now)
            .put("events", events).put("history", history)
        val f = file(id)
        val tmp = File(dir, f.name + ".tmp")
        tmp.writeText(o.toString())
        if (!tmp.renameTo(f)) { f.writeText(o.toString()); tmp.delete() }
        writeIndex(list().filter { it.id != id } + ChatSummary(id, title, now))
    }

    @Synchronized
    fun load(id: String): JSONObject? = runCatching { JSONObject(file(id).readText()) }.getOrNull()

    @Synchronized
    fun delete(id: String) {
        file(id).delete()
        writeIndex(list().filter { it.id != id })
    }

    @Synchronized
    fun deleteAll() {
        dir.listFiles()?.forEach { it.delete() }
        writeIndex(emptyList())
    }
}
