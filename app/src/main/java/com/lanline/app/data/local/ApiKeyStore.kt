package com.lanline.app.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.apiKeyDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "lanline_api_keys",
)

/**
 * Encrypts per-node API keys with an Android Keystore AES-256-GCM key and persists
 * the encrypted blobs in a dedicated Jetpack DataStore, keeping secrets out of the
 * plain Room SQLite database.
 */
class ApiKeyStore(context: Context) {

    private val dataStore = context.applicationContext.apiKeyDataStore

    val storedKeyNodeIds: Flow<Set<String>> = dataStore.data.map { prefs ->
        prefs.asMap().keys
            .map { it.name }
            .filter { it.startsWith(KEY_PREFIX) }
            .map { it.removePrefix(KEY_PREFIX) }
            .toSet()
    }

    suspend fun saveKey(nodeId: String, apiKey: String?) {
        val trimmed = apiKey?.trim().orEmpty()
        val prefKey = keyFor(nodeId)
        if (trimmed.isEmpty()) {
            dataStore.edit { it.remove(prefKey) }
            return
        }
        val encrypted = encrypt(trimmed)
        dataStore.edit { it[prefKey] = encrypted }
    }

    suspend fun getKey(nodeId: String): String? {
        val encoded = dataStore.data.first()[keyFor(nodeId)] ?: return null
        val decrypted = runCatching { decrypt(encoded) }.getOrNull()
        if (decrypted == null) {
            // Remove unreadable blobs (for example after a keystore reset) so the UI
            // does not falsely indicate that a working key is still stored.
            deleteKey(nodeId)
        }
        return decrypted
    }

    suspend fun deleteKey(nodeId: String) {
        dataStore.edit { it.remove(keyFor(nodeId)) }
    }

    private fun keyFor(nodeId: String): Preferences.Key<String> =
        stringPreferencesKey("$KEY_PREFIX$nodeId")

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))

        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > 2) { "Corrupted encrypted API key blob" }
        val ivLength = combined[0].toInt() and 0xFF
        require(ivLength in 12..16 && combined.size > 1 + ivLength) { "Invalid GCM IV length" }

        val iv = combined.copyOfRange(1, 1 + ivLength)
        val ciphertext = combined.copyOfRange(1 + ivLength, combined.size)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintextBytes = cipher.doFinal(ciphertext)
        return String(plaintextBytes, StandardCharsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "lanline_api_key_master_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val KEY_PREFIX = "node_api_key_"
    }
}
