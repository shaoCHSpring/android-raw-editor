package com.raweditor.app.data

import android.content.Context
import com.raweditor.app.model.EditParameters

/** apply 立即更新进程内的值，磁盘写入由 Android 排队处理。 */
class PhotoEdits(context: Context) {
    private val prefs = context.getSharedPreferences("photo_edits", Context.MODE_PRIVATE)

    fun read(id: String) = EditCodec.decode(prefs.getString(id, null))

    fun save(id: String, params: EditParameters) {
        if (params == EditParameters()) remove(id)
        else prefs.edit().putString(id, EditCodec.encode(params)).apply()
    }

    fun remove(id: String) = prefs.edit().remove(id).apply()
}
