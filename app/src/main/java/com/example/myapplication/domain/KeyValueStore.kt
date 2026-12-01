package com.example.myapplication.domain

/** Small string key-value storage; backed by SharedPreferences in the app and by a map in tests. */
interface KeyValueStore {
    fun read(key: String): String?

    /** Writes every entry at once; a null value removes the key. */
    fun write(values: Map<String, String?>)
}

/** A [KeyValueStore] that forgets everything when the process ends; for tests and as a default. */
class MemoryKeyValueStore : KeyValueStore {
    private val values = mutableMapOf<String, String>()

    override fun read(key: String): String? = values[key]

    override fun write(values: Map<String, String?>) {
        values.forEach { (key, value) -> if (value == null) this.values.remove(key) else this.values[key] = value }
    }
}
