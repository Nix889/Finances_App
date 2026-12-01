package com.example.myapplication.domain

/** Small string key-value storage; backed by SharedPreferences in the app and by a map in tests. */
interface KeyValueStore {
    fun read(key: String): String?

    /** Writes every entry at once; a null value removes the key. */
    fun write(values: Map<String, String?>)
}
