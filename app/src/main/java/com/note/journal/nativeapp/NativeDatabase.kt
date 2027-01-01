package com.note.journal.nativeapp

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Entity(tableName = "subscribers")
data class SubscriberEntity(
    @PrimaryKey val id: String,
    val fullName: String,
    val address: String = "",
    val phone: String = "",
    val amount: Double = 0.0,
    val accumulated: Double = 0.0,
    val status: String = "active",
    val required: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey val id: String,
    val title: String,
    val body: String = "",
    val category: String = "",
    val kind: String = "notes",
    val priority: String = "normal",
    val pinned: Boolean = false,
    val favorite: Boolean = false,
    val archived: Boolean = false,
    val deleted: Boolean = false,
    val tasksJson: String = "[]",
    val imagesJson: String = "[]",
    val audioJson: String = "[]",
    val reminderAt: Long = 0L,
    val repeatRule: String = "none",
    val noteColor: String = "",
    val locked: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface SubscriberDao {
    @Query("SELECT * FROM subscribers ORDER BY fullName COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<SubscriberEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(subscriber: SubscriberEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(subscribers: List<SubscriberEntity>)

    @Query("SELECT * FROM subscribers")
    suspend fun getAll(): List<SubscriberEntity>

    @Query("DELETE FROM subscribers")
    suspend fun deleteAll()

    @Query("DELETE FROM subscribers WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COUNT(*) FROM subscribers")
    fun observeCount(): Flow<Int>
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY pinned DESC, updatedAt DESC")
    fun observeAll(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE deleted = 0 AND archived = 0 ORDER BY pinned DESC, updatedAt DESC")
    fun observeActive(): Flow<List<NoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: NoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(notes: List<NoteEntity>)

    @Query("SELECT * FROM notes")
    suspend fun getAll(): List<NoteEntity>

    @Query("DELETE FROM notes")
    suspend fun deleteAll()

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): NoteEntity?

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COUNT(*) FROM notes WHERE deleted = 0 AND archived = 0")
    fun observeCount(): Flow<Int>
}

@Entity(tableName = "notebooks")
data class NotebookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pagesJson: String = "[]"
)

@Dao
interface NotebookDao {
    @Query("SELECT * FROM notebooks ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<NotebookEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(notebook: NotebookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(notebooks: List<NotebookEntity>)

    @Query("SELECT * FROM notebooks")
    suspend fun getAll(): List<NotebookEntity>

    @Query("DELETE FROM notebooks")
    suspend fun deleteAll()

    @Query("DELETE FROM notebooks WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(
    entities = [SubscriberEntity::class, NoteEntity::class, NotebookEntity::class],
    version = 1,
    exportSchema = true
)
abstract class NativeDatabase : RoomDatabase() {
    abstract fun subscriberDao(): SubscriberDao
    abstract fun noteDao(): NoteDao
    abstract fun notebookDao(): NotebookDao

    companion object {
        @Volatile private var INSTANCE: NativeDatabase? = null

        fun get(context: Context): NativeDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: run {
                System.loadLibrary("sqlcipher")
                val passphrase = DatabasePassphrase.getOrCreate(context.applicationContext)
                val factory = SupportOpenHelperFactory(passphrase)
                Room.databaseBuilder(
                    context.applicationContext,
                    NativeDatabase::class.java,
                    "note-native.db"
                )
                    .openHelperFactory(factory)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

/**
 * Creates a random SQLCipher password and wraps it with an Android Keystore AES key.
 * A failed unwrap is surfaced to the caller; an existing database is never silently
 * replaced with a fresh empty database.
 */
private object DatabasePassphrase {
    private const val PREFS = "note_native_database_security"
    private const val WRAPPED_KEY = "wrapped_sqlcipher_passphrase"
    private const val KEY_ALIAS = "note_native_database_wrapping_key"
    private const val IV_BYTES = 12

    @Synchronized
    fun getOrCreate(context: Context): ByteArray {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(WRAPPED_KEY, null)
        if (stored != null) return unwrap(stored)

        val passphrase = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateWrappingKey())
        val encrypted = cipher.doFinal(passphrase)
        val payload = cipher.iv + encrypted
        val encoded = Base64.encodeToString(payload, Base64.NO_WRAP)
        check(prefs.edit().putString(WRAPPED_KEY, encoded).commit()) {
            "Could not persist the encrypted local database key"
        }
        return passphrase
    }

    private fun unwrap(encoded: String): ByteArray {
        val payload = Base64.decode(encoded, Base64.NO_WRAP)
        require(payload.size > IV_BYTES) { "Encrypted local database key is damaged" }
        val iv = payload.copyOfRange(0, IV_BYTES)
        val ciphertext = payload.copyOfRange(IV_BYTES, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateWrappingKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun getOrCreateWrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
