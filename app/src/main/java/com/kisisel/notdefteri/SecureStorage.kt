package com.kisisel.notdefteri

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class NoteItem(
    val id: String,
    val title: String,
    val body: String,
    val folderId: String?,
    val colorId: String,
    val starred: Boolean,
    val trashed: Boolean,
    val updatedAt: Long,
    val reminderAt: Long? = null
)

data class FolderItem(
    val id: String,
    val name: String
)

data class AppState(
    val notes: List<NoteItem>,
    val folders: List<FolderItem>,
    val isDark: Boolean = true,
    val fontSizeSp: Int = 16
)

/**
 * Notları sadece uygulamanın özel dahili dizininde (filesDir)
 * Android Keystore destekli AES-256-GCM anahtarıyla şifreli saklar.
 */
object SecureStorage {
    private const val KEY_ALIAS = "not_defteri_aes_key_v1"
    private const val FILE_NAME = "notes_vault.enc"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun save(context: Context, state: AppState) {
        val root = JSONObject().apply {
            put("isDark", state.isDark)
            put("fontSizeSp", state.fontSizeSp)
            put("folders", JSONArray().apply {
                state.folders.forEach { f ->
                    put(JSONObject().apply {
                        put("id", f.id)
                        put("name", f.name)
                    })
                }
            })
            put("notes", JSONArray().apply {
                state.notes.forEach { n ->
                    put(JSONObject().apply {
                        put("id", n.id)
                        put("title", n.title)
                        put("body", n.body)
                        put("folderId", n.folderId ?: JSONObject.NULL)
                        put("colorId", n.colorId)
                        put("starred", n.starred)
                        put("trashed", n.trashed)
                        put("updatedAt", n.updatedAt)
                        put("reminderAt", n.reminderAt ?: JSONObject.NULL)
                    })
                }
            })
        }

        val plainBytes = root.toString().toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainBytes)

        val file = File(context.filesDir, FILE_NAME)
        file.outputStream().use { out ->
            out.write(iv.size)
            out.write(iv)
            out.write(encrypted)
        }
    }

    fun load(context: Context): AppState {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) {
            return AppState(
                notes = listOf(
                    NoteItem(
                        id = "n_welcome",
                        title = "Günlük Notlarım",
                        body = "Bu notlar yalnızca bu uygulamanın içinde AES-256-GCM ile şifrelenerek saklanır.\n\nÜst araç çubuğundan Kes/Kopyala/Yapıştır kullanabilir, alarm kurabilir veya PDF'ye aktarabilirsiniz.",
                        folderId = null,
                        colorId = "amber",
                        starred = true,
                        trashed = false,
                        updatedAt = System.currentTimeMillis(),
                        reminderAt = null
                    )
                ),
                folders = emptyList()
            )
        }

        return try {
            val all = file.readBytes()
            val ivLen = all[0].toInt() and 0xFF
            val iv = all.copyOfRange(1, 1 + ivLen)
            val ct = all.copyOfRange(1 + ivLen, all.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val json = JSONObject(String(cipher.doFinal(ct), Charsets.UTF_8))

            val folders = mutableListOf<FolderItem>()
            val fa = json.optJSONArray("folders") ?: JSONArray()
            for (i in 0 until fa.length()) {
                val o = fa.getJSONObject(i)
                folders.add(FolderItem(o.getString("id"), o.getString("name")))
            }

            val notes = mutableListOf<NoteItem>()
            val na = json.optJSONArray("notes") ?: JSONArray()
            for (i in 0 until na.length()) {
                val o = na.getJSONObject(i)
                notes.add(
                    NoteItem(
                        id = o.getString("id"),
                        title = o.optString("title", ""),
                        body = o.optString("body", ""),
                        folderId = if (o.isNull("folderId")) null else o.optString("folderId"),
                        colorId = o.optString("colorId", "default"),
                        starred = o.optBoolean("starred", false),
                        trashed = o.optBoolean("trashed", false),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                        reminderAt = if (o.isNull("reminderAt")) null else o.optLong("reminderAt")
                    )
                )
            }

            AppState(
                notes = notes,
                folders = folders,
                isDark = json.optBoolean("isDark", true),
                fontSizeSp = json.optInt("fontSizeSp", 16)
            )
        } catch (_: Exception) {
            AppState(notes = emptyList(), folders = emptyList())
        }
    }
}
