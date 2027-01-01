package com.note.journal.nativeapp

import android.content.Context
import org.json.JSONArray
import android.util.Base64
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LegacyImportSummary(
    val subscribers: Int,
    val notes: Int,
    val notebooks: Int
)

object LegacyDataImporter {
    private const val PREFS = "note_native_migration"
    private const val COMPLETED = "legacy_data_imported"
    private const val LEGACY_DATA_KEY_ALIAS = "note_local_data_aes_gcm"

    fun isCompleted(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(COMPLETED, false)

    fun isAutomaticAttempted(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("automatic_attempted", false)

    fun markAutomaticAttempted(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("automatic_attempted", true)
            .apply()
    }

    suspend fun importEncryptedFile(context: Context, path: String): LegacyImportSummary {
        val file = File(path)
        try {
            val encrypted = withContext(Dispatchers.IO) { file.readText(StandardCharsets.UTF_8) }
            val json = decryptLegacyPayload(encrypted)
            return import(context, json)
        } finally {
            file.delete()
        }
    }

    private fun decryptLegacyPayload(encoded: String): String {
        val payload = Base64.decode(encoded, Base64.NO_WRAP)
        require(payload.size >= 1 + 12 + 16 && payload[0].toInt() == 1) {
            "ملف نقل البيانات غير صالح."
        }
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = keyStore.getKey(LEGACY_DATA_KEY_ALIAS, null) as? SecretKey
            ?: error("مفتاح تشفير الإصدار السابق غير موجود على هذا الجهاز.")
        val iv = payload.copyOfRange(1, 13)
        val ciphertext = payload.copyOfRange(13, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
    }

    suspend fun import(context: Context, json: String): LegacyImportSummary = withContext(Dispatchers.IO) {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        check(!preferences.getBoolean(COMPLETED, false)) {
            "تم استيراد بيانات الإصدار السابق من قبل."
        }

        val root = JSONObject(json)
        val subscriberArray = root.optJSONArray("subscribers") ?: JSONArray()
        val noteArray = root.optJSONArray("notes") ?: JSONArray()
        val notebookArray = root.optJSONArray("notebooks") ?: JSONArray()

        val subscribers = buildList {
            for (index in 0 until subscriberArray.length()) {
                val item = subscriberArray.optJSONObject(index) ?: continue
                val name = item.optString("fullName").trim()
                if (name.isBlank()) continue
                add(
                    SubscriberEntity(
                        id = item.optString("id").ifBlank { "legacy-sub-$index" },
                        fullName = name.take(160),
                        address = item.optString("address").take(500),
                        phone = item.optString("phone").take(60),
                        amount = item.number("amount").coerceIn(0.0, 1_000_000_000_000.0),
                        accumulated = item.number("accumulated").coerceIn(-1_000_000_000_000.0, 1_000_000_000_000.0),
                        status = if (item.optString("status") == "disconnected") "disconnected" else "active",
                        required = item.optString("required").take(1200),
                        notes = item.optString("notes").take(4000),
                        createdAt = item.time("created"),
                        updatedAt = item.time("updated")
                    )
                )
            }
        }

        val notes = buildList {
            for (index in 0 until noteArray.length()) {
                val item = noteArray.optJSONObject(index) ?: continue
                add(
                    NoteEntity(
                        id = item.optString("id").ifBlank { "legacy-note-$index" },
                        title = item.optString("title").take(300),
                        body = item.optString("body").take(250_000),
                        category = item.optString("tag").take(100),
                        kind = item.optString("type").takeIf { it in setOf("notes", "journal", "tasks") } ?: "notes",
                        priority = item.optString("priority").takeIf { it in setOf("low", "normal", "high") } ?: "normal",
                        pinned = item.optBoolean("pin"),
                        favorite = item.optBoolean("fav"),
                        archived = item.optBoolean("archived"),
                        deleted = item.optBoolean("deleted"),
                        tasksJson = item.optJSONArray("tasks")?.toString() ?: "[]",
                        imagesJson = item.optJSONArray("images")?.toString() ?: "[]",
                        audioJson = item.optJSONArray("audio")?.toString() ?: "[]",
                        reminderAt = item.time("reminder", 0L),
                        repeatRule = item.optString("repeat").takeIf { it in setOf("none", "daily", "weekly", "monthly") } ?: "none",
                        noteColor = item.optString("color").take(16),
                        locked = item.optBoolean("locked") && NativePinSecurity.isConfigured(context),
                        createdAt = item.time("created"),
                        updatedAt = item.time("updated")
                    )
                )
            }
        }

        val notebooks = buildList {
            for (index in 0 until notebookArray.length()) {
                val item = notebookArray.optJSONObject(index) ?: continue
                val pages = item.optJSONArray("pages") ?: JSONArray()
                add(
                    NotebookEntity(
                        id = item.optString("id").ifBlank { "legacy-book-$index" },
                        title = item.optString("title").take(160),
                        createdAt = item.time("created"),
                        updatedAt = item.time("updated"),
                        pagesJson = pages.toString()
                    )
                )
            }
        }

        val database = NativeDatabase.get(context.applicationContext)
        database.withTransaction {
            if (subscribers.isNotEmpty()) database.subscriberDao().upsertAll(subscribers)
            if (notes.isNotEmpty()) database.noteDao().upsertAll(notes)
            if (notebooks.isNotEmpty()) database.notebookDao().upsertAll(notebooks)
        }
        check(preferences.edit().putBoolean(COMPLETED, true).commit()) {
            "تعذّر تأكيد اكتمال استيراد البيانات."
        }
        LegacyImportSummary(subscribers.size, notes.size, notebooks.size)
    }

    private fun JSONObject.number(key: String): Double {
        val raw = opt(key)
        val value = when (raw) {
            is Number -> raw.toDouble()
            is String -> raw.replace(',', '.').toDoubleOrNull() ?: 0.0
            else -> 0.0
        }
        return if (value.isFinite()) value else 0.0
    }

    private fun JSONObject.time(
        key: String,
        defaultValue: Long = System.currentTimeMillis()
    ): Long = opt(key).let { raw ->
        val value = when (raw) {
            is Number -> raw.toLong()
            is String -> raw.toDoubleOrNull()?.toLong() ?: 0L
            else -> 0L
        }
        value.takeIf { it > 0L } ?: defaultValue
    }
}
