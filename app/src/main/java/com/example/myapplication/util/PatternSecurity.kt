package com.example.myapplication.util

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The app-lock pattern is a secret we only ever need to *compare*, never read back - so it's
 * stored as a salted PBKDF2 hash instead of the raw digit string. A stolen prefs file or backup
 * blob then yields nothing an attacker can directly reuse.
 */
object PatternSecurity {
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH = 256

    fun generateSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return Base64.getEncoder().encodeToString(bytes)
    }

    fun hash(pattern: String, salt: String): String {
        val saltBytes = Base64.getDecoder().decode(salt)
        val spec = PBEKeySpec(pattern.toCharArray(), saltBytes, ITERATIONS, KEY_LENGTH)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val hashBytes = factory.generateSecret(spec).encoded
        return Base64.getEncoder().encodeToString(hashBytes)
    }

    fun verify(pattern: String, salt: String, expectedHash: String): Boolean {
        return hash(pattern, salt) == expectedHash
    }
}
