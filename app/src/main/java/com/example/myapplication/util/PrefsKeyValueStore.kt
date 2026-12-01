package com.example.myapplication.util

import android.content.Context
import com.example.myapplication.domain.KeyValueStore

/** [KeyValueStore] in the SharedPreferences file [file]. */
class PrefsKeyValueStore(context: Context, file: String) : KeyValueStore {
    private val prefs = context.applicationContext.getSharedPreferences(file, Context.MODE_PRIVATE)

    override fun read(key: String): String? = prefs.getString(key, null)

    override fun write(values: Map<String, String?>) {
        val editor = prefs.edit()
        values.forEach { (key, value) -> if (value == null) editor.remove(key) else editor.putString(key, value) }
        // commit: a failed unlock attempt must be on disk even if the process is killed right after it.
        editor.commit()
    }
}
