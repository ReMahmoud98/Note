package com.note.journal.nativeapp

import android.content.Context
import android.util.Base64
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class NativeBackupSummary(
    val subscribers: Int,
    val notes: Int,
    val notebooks: Int
)

object NativeBackupManager {
    private const val FORMAT = "note-encrypted-backup"
    private const val VERSION = 1
    private const val ITERATIONS = 250_000
    private const val MAX_BYTES = 80 * 1024 * 1024

    suspend fun createEncryptedBackup(context: Context, password: String): String =
        withContext(Dispatchers.IO) {
            require(password.length >= 10) { "استخدم كلمة مرور من 10 أحرف على الأقل." }
            val db = NativeDatabase.get(context.applicationContext)
            val subscribers = db.subscriberDao().getAll()
            val notes = db.noteDao().getAll()
            val notebooks = db.notebookDao().getAll()
            val json = buildBackupJson(subscribers, notes, notebooks).toString()
            val plain = json.toByteArray(StandardCharsets.UTF_8)
            require(plain.size <= MAX_BYTES) { "حجم النسخة الاحتياطية أكبر من الحد المسموح." }

            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val key = deriveKey(password, salt, ITERATIONS)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val encrypted = cipher.doFinal(plain)
            JSONObject()
                .put("format", FORMAT)
                .put("version", VERSION)
                .put("kdf", "PBKDF2-SHA256")
                .put("iterations", ITERATIONS)
                .put("cipher", "AES-256-GCM")
                .put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                .put("payload", Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .toString()
        }

    suspend fun restoreEncryptedBackup(
        context: Context,
        envelopeText: String,
        password: String
    ): NativeBackupSummary = withContext(Dispatchers.IO) {
        require(envelopeText.toByteArray(StandardCharsets.UTF_8).size <= MAX_BYTES) {
            "ملف النسخة الاحتياطية أكبر من الحد المسموح."
        }
        val envelope = JSONObject(envelopeText)
        val root = if (envelope.optString("format") != FORMAT) {
            require(envelope.has("notes")) { "صيغة النسخة الاحتياطية غير مدعومة." }
            // Older Note versions also allowed a user-selected plain JSON export.
            envelope
        } else {
            require(password.length >= 10) { "كلمة المرور غير صالحة." }
            require(envelope.optInt("version") == VERSION) { "إصدار النسخة الاحتياطية غير مدعوم." }
            require(envelope.optString("kdf") == "PBKDF2-SHA256" &&
                envelope.optString("cipher") == "AES-256-GCM"
            ) { "إعدادات تشفير النسخة غير معروفة." }
            val iterations = envelope.optInt("iterations", -1)
            require(iterations in 100_000..1_000_000) { "عدد تكرارات التشفير غير صالح." }
            val salt = Base64.decode(envelope.getString("salt"), Base64.NO_WRAP)
            val iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)
            val encrypted = Base64.decode(envelope.getString("payload"), Base64.NO_WRAP)
            require(salt.size == 16 && iv.size == 12 && encrypted.size >= 16) {
                "محتوى النسخة الاحتياطية غير مكتمل."
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(128, iv))
            val plain = try {
                cipher.doFinal(encrypted)
            } catch (_: Exception) {
                error("كلمة المرور غير صحيحة أو أن ملف النسخة تالف.")
            }
            require(plain.size <= MAX_BYTES) { "محتوى النسخة أكبر من الحد المسموح." }
            JSONObject(String(plain, StandardCharsets.UTF_8))
        }
        val subscriberArray = root.optJSONArray("subscribers") ?: JSONArray()
        val noteArray = root.optJSONArray("notes") ?: JSONArray()
        val notebookArray = root.optJSONArray("notebooks") ?: JSONArray()
        require(noteArray.length() > 0 || subscriberArray.length() > 0 || notebookArray.length() > 0) {
            "النسخة لا تحتوي على بيانات قابلة للاستعادة."
        }

        val subscribers = buildList {
            for (index in 0 until subscriberArray.length()) {
                val item = subscriberArray.optJSONObject(index) ?: continue
                val name = item.optString("fullName").trim()
                if (name.isBlank()) continue
                add(
                    SubscriberEntity(
                        id = item.optString("id").ifBlank { "backup-subscriber-$index" },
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
                        id = item.optString("id").ifBlank { "backup-note-$index" },
                        title = item.optString("title").take(300),
                        body = item.optString("body").take(250_000),
                        category = item.optString("tag", item.optString("category")).take(100),
                        kind = item.optString("type", item.optString("kind"))
                            .takeIf { it in setOf("notes", "journal", "tasks") } ?: "notes",
                        priority = item.optString("priority").takeIf { it in setOf("low", "normal", "high") } ?: "normal",
                        pinned = item.optBoolean("pin", item.optBoolean("pinned")),
                        favorite = item.optBoolean("fav", item.optBoolean("favorite")),
                        archived = item.optBoolean("archived"),
                        deleted = item.optBoolean("deleted"),
                        tasksJson = item.optJSONArray("tasks")?.toString() ?: item.optString("tasksJson", "[]"),
                        imagesJson = item.optJSONArray("images")?.toString() ?: item.optString("imagesJson", "[]"),
                        audioJson = item.optJSONArray("audio")?.toString() ?: item.optString("audioJson", "[]"),
                        reminderAt = item.optLong("reminder", item.optLong("reminderAt", 0L)).coerceAtLeast(0L),
                        repeatRule = item.optString("repeat", item.optString("repeatRule"))
                            .takeIf { it in setOf("none", "daily", "weekly", "monthly") } ?: "none",
                        noteColor = item.optString("color", item.optString("noteColor")).take(16),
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
                val pages = item.optJSONArray("pages")?.toString() ?: item.optString("pagesJson", "[]")
                add(
                    NotebookEntity(
                        id = item.optString("id").ifBlank { "backup-notebook-$index" },
                        title = item.optString("title").take(160),
                        createdAt = item.time("created"),
                        updatedAt = item.time("updated"),
                        pagesJson = pages
                    )
                )
            }
        }

        val database = NativeDatabase.get(context.applicationContext)
        database.withTransaction {
            database.subscriberDao().deleteAll()
            database.noteDao().deleteAll()
            database.notebookDao().deleteAll()
            if (subscribers.isNotEmpty()) database.subscriberDao().upsertAll(subscribers)
            if (notes.isNotEmpty()) database.noteDao().upsertAll(notes)
            if (notebooks.isNotEmpty()) database.notebookDao().upsertAll(notebooks)
        }
        NativeBackupSummary(subscribers.size, notes.size, notebooks.size)
    }

    private fun buildBackupJson(
        subscribers: List<SubscriberEntity>,
        notes: List<NoteEntity>,
        notebooks: List<NotebookEntity>
    ): JSONObject {
        val subscriberJson = JSONArray().apply {
            subscribers.forEach { item ->
                put(
                    JSONObject()
                        .put("id", item.id)
                        .put("fullName", item.fullName)
                        .put("address", item.address)
                        .put("phone", item.phone)
                        .put("amount", item.amount)
                        .put("accumulated", item.accumulated)
                        .put("status", item.status)
                        .put("required", item.required)
                        .put("notes", item.notes)
                        .put("created", item.createdAt)
                        .put("updated", item.updatedAt)
                )
            }
        }
        val noteJson = JSONArray().apply {
            notes.forEach { item ->
                put(
                    JSONObject()
                        .put("id", item.id)
                        .put("title", item.title)
                        .put("body", item.body)
                        .put("tag", item.category)
                        .put("type", item.kind)
                        .put("priority", item.priority)
                        .put("pin", item.pinned)
                        .put("fav", item.favorite)
                        .put("archived", item.archived)
                        .put("deleted", item.deleted)
                        .put("tasks", jsonArrayOrEmpty(item.tasksJson))
                        .put("images", jsonArrayOrEmpty(item.imagesJson))
                        .put("audio", jsonArrayOrEmpty(item.audioJson))
                        .put("reminder", item.reminderAt)
                        .put("repeat", item.repeatRule)
                        .put("color", item.noteColor)
                        .put("locked", item.locked)
                        .put("created", item.createdAt)
                        .put("updated", item.updatedAt)
                )
            }
        }
        val notebookJson = JSONArray().apply {
            notebooks.forEach { item ->
                put(
                    JSONObject()
                        .put("id", item.id)
                        .put("title", item.title)
                        .put("created", item.createdAt)
                        .put("updated", item.updatedAt)
                        .put("pages", jsonArrayOrEmpty(item.pagesJson))
                )
            }
        }
        return JSONObject()
            .put("version", 3)
            .put("subscribers", subscriberJson)
            .put("notes", noteJson)
            .put("notebooks", notebookJson)
    }

    private fun jsonArrayOrEmpty(value: String): JSONArray =
        runCatching { JSONArray(value) }.getOrDefault(JSONArray())

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val specification = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        val key = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(specification).encoded
        } finally {
            specification.clearPassword()
        }
        return SecretKeySpec(key, "AES")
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

    private fun JSONObject.time(key: String): Long =
        opt(key).let { raw ->
            val value = when (raw) {
                is Number -> raw.toLong()
                is String -> raw.toDoubleOrNull()?.toLong() ?: 0L
                else -> 0L
            }
            value.takeIf { it > 0L } ?: System.currentTimeMillis()
        }
}
