package com.note.journal.nativeapp

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class NativePinCheck(
    val accepted: Boolean,
    val blockedUntil: Long = 0L
)

object NativePinSecurity {
    private const val PREFS = "note_lock"
    private const val SALT = "salt"
    private const val HASH = "hash"
    private const val FAILED = "failed_attempts"
    private const val BLOCKED_UNTIL = "blocked_until"

    fun isConfigured(context: Context): Boolean {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return preferences.contains(SALT) && preferences.contains(HASH)
    }

    fun verify(context: Context, pin: String): NativePinCheck {
        if (!pin.matches(Regex("[0-9]{4,12}"))) return NativePinCheck(false)
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val blockedUntil = preferences.getLong(BLOCKED_UNTIL, 0L)
        if (blockedUntil > now) return NativePinCheck(false, blockedUntil)

        return try {
            val saltText = preferences.getString(SALT, null) ?: return NativePinCheck(false)
            val hashText = preferences.getString(HASH, null) ?: return NativePinCheck(false)
            val salt = Base64.decode(saltText, Base64.NO_WRAP)
            val expected = Base64.decode(hashText, Base64.NO_WRAP)
            val actual = derive(pin, salt)
            if (constantTimeEquals(expected, actual)) {
                preferences.edit().remove(FAILED).remove(BLOCKED_UNTIL).apply()
                NativePinCheck(true)
            } else {
                val attempts = preferences.getInt(FAILED, 0) + 1
                val editor = preferences.edit().putInt(FAILED, attempts)
                val nextBlocked = if (attempts >= 5) {
                    now + minOf(300_000L, 30_000L * (attempts - 4))
                } else 0L
                if (nextBlocked > 0L) editor.putLong(BLOCKED_UNTIL, nextBlocked)
                editor.apply()
                NativePinCheck(false, nextBlocked)
            }
        } catch (_: Exception) {
            NativePinCheck(false)
        }
    }

    fun set(context: Context, pin: String): Boolean {
        if (!pin.matches(Regex("[0-9]{4,12}"))) return false
        return runCatching {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val hash = derive(pin, salt)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString(HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
                .remove(FAILED)
                .remove(BLOCKED_UNTIL)
                .commit()
        }.getOrDefault(false)
    }

    fun clear(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun constantTimeEquals(first: ByteArray, second: ByteArray): Boolean {
        if (first.size != second.size) return false
        return MessageDigest.isEqual(first, second)
    }
}
