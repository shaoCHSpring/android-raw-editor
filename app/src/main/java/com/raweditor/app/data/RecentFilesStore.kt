package com.raweditor.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/** 最近打开的文件记录 */
data class RecentFile(
    val uri: String,
    val name: String,
    val time: Long,
)

private val Context.recentDataStore by preferencesDataStore(name = "recent_files")

/** 最近文件列表（DataStore + JSON 持久化） */
class RecentFilesStore(private val context: Context) {

    private val key = stringPreferencesKey("list")
    private val maxEntries = 20

    suspend fun load(): List<RecentFile> {
        val raw = context.recentDataStore.data.first()[key] ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(RecentFile(o.getString("u"), o.getString("n"), o.getLong("t")))
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun add(file: RecentFile) {
        val list = load().filterNot { it.uri == file.uri }.toMutableList()
        list.add(0, file)
        while (list.size > maxEntries) list.removeAt(list.lastIndex)
        save(list)
    }

    suspend fun remove(uri: String) = save(load().filterNot { it.uri == uri })

    suspend fun clear() = save(emptyList())

    private suspend fun save(list: List<RecentFile>) {
        val arr = JSONArray()
        list.forEach { f ->
            arr.put(JSONObject().put("u", f.uri).put("n", f.name).put("t", f.time))
        }
        context.recentDataStore.edit { it[key] = arr.toString() }
    }
}
