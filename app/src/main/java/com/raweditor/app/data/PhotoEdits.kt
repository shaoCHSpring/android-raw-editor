package com.raweditor.app.data

import android.content.Context
import com.raweditor.app.model.EditParameters

/** apply 立即更新进程内的值，磁盘写入由 Android 排队处理。 */
class PhotoEdits(private val context: Context) {
    private val prefs = context.getSharedPreferences("photo_edits", Context.MODE_PRIVATE)

    fun read(id: String) = EditCodec.decode(prefs.getString(id, null))

    fun snapshot(): Map<String, EditParameters> = prefs.all.mapValues { EditCodec.decode(it.value as? String) }

    fun save(id: String, params: EditParameters) {
        context.getSharedPreferences("last_edit",0).edit().putLong(id,System.currentTimeMillis()).apply()
        if (params == EditParameters()) remove(id)
        else {
            prefs.edit().putString(id, EditCodec.encode(params)).apply()
            PhotoRenderer.cache(context, id).delete()
        }
    }

    fun remove(id: String) {
        prefs.edit().remove(id).apply()
        PhotoRenderer.cache(context, id).delete()
    }
}
