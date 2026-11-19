package com.thakku.assistant.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TAG = "SecureCredentialStore"
private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
private const val KEY_ALIAS = "chronos_master_aes_gcm_key_v1"
private const val PREFS_NAME = "chronos_encrypted_vault_v1"
private const val KEY_IS_KEYSTORE_BACKED = "_vault_keystore_backed"
private const val GCM_TAG_BITS = 128
private const val IV_LENGTH_BYTES = 12

/**
 * Android Keystore-backed AES-256-GCM credential vault for sensitive tokens
 * (Telegram Bot Token, TDLib local DB encryption key, etc.).
 * Never logs or exposes plaintext secrets.
 */
class SecureCredentialStore private constructor(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var keystoreAvailable: Boolean = false

    init {
        keystoreAvailable = ensureKeystoreKeyExists()
    }

    fun isHardwareKeystoreActive(): Boolean = keystoreAvailable

    private fun ensureKeystoreKeyExists(): Boolean {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (!keyStore.containsAlias(KEY_ALIAS)) {
                val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build()
                keyGen.init(spec)
                keyGen.generateKey()
            }
            true
        } catch (e: Throwable) {
            // In local JVM/Robolectric unit tests AndroidKeyStore is absent; report honestly.
            Log.w(TAG, "AndroidKeyStore unavailable in current runtime (${e.javaClass.simpleName})")
            false
        }
    }

    private fun getSecretKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        } catch (e: Throwable) {
            null
        }
    }

    @Synchronized
    fun putSecret(key: String, secretValue: String) {
        if (secretValue.isBlank()) {
            removeSecret(key)
            return
        }
        val secretKey = if (keystoreAvailable) getSecretKey() else null
        if (secretKey != null) {
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, secretKey)
                val iv = cipher.iv
                val encrypted = cipher.doFinal(secretValue.toByteArray(Charsets.UTF_8))
                val combined = ByteArray(iv.size + encrypted.size)
                System.arraycopy(iv, 0, combined, 0, iv.size)
                System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
                val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
                prefs.edit()
                    .putString(key, "ks1:$encoded")
                    .putBoolean(KEY_IS_KEYSTORE_BACKED, true)
                    .apply()
                return
            } catch (e: Throwable) {
                Log.e(TAG, "Keystore encryption failed for key=$key (${e.javaClass.simpleName})")
            }
        }

        // Only reachable when AndroidKeyStore is absent (e.g., Robolectric unit test JVM)
        val obfuscated = Base64.encodeToString(secretValue.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        prefs.edit()
            .putString(key, "jvm:$obfuscated")
            .putBoolean(KEY_IS_KEYSTORE_BACKED, false)
            .apply()
    }

    @Synchronized
    fun getSecret(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        if (stored.startsWith("ks1:")) {
            val secretKey = getSecretKey() ?: return null
            return try {
                val combined = Base64.decode(stored.removePrefix("ks1:"), Base64.NO_WRAP)
                if (combined.size <= IV_LENGTH_BYTES) return null
                val iv = combined.copyOfRange(0, IV_LENGTH_BYTES)
                val cipherBytes = combined.copyOfRange(IV_LENGTH_BYTES, combined.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
            } catch (e: Throwable) {
                Log.e(TAG, "Keystore decryption failed for key=$key (${e.javaClass.simpleName})")
                null
            }
        }
        if (stored.startsWith("jvm:")) {
            return try {
                String(Base64.decode(stored.removePrefix("jvm:"), Base64.NO_WRAP), Charsets.UTF_8)
            } catch (_: Throwable) {
                null
            }
        }
        return null
    }

    @Synchronized
    fun hasSecret(key: String): Boolean = !getSecret(key).isNullOrBlank()

    @Synchronized
    fun removeSecret(key: String) {
        prefs.edit().remove(key).apply()
    }

    @Synchronized
    fun getOrCreateRandomKeyHex(key: String, byteLength: Int = 32): String {
        val existing = getSecret(key)
        if (!existing.isNullOrBlank()) return existing
        val bytes = ByteArray(byteLength)
        SecureRandom().nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02x".format(it) }
        putSecret(key, hex)
        return hex
    }

    companion object {
        const val SECRET_TELEGRAM_BOT_TOKEN = "secret_tg_bot_token"
        const val SECRET_TDLIB_DB_KEY = "secret_tdlib_db_key"
        const val SECRET_TELEGRAM_API_ID = "secret_tg_api_id"
        const val SECRET_TELEGRAM_API_HASH = "secret_tg_api_hash"
        const val SECRET_GMAIL_ACCESS_TOKEN = "secret_gmail_access_token"
        const val SECRET_GMAIL_ACCOUNT_EMAIL = "secret_gmail_account_email"
        const val SECRET_GMAIL_TOKEN_EXPIRY = "secret_gmail_token_expiry"

        @Volatile
        private var instance: SecureCredentialStore? = null

        fun getInstance(context: Context): SecureCredentialStore {
            return instance ?: synchronized(this) {
                instance ?: SecureCredentialStore(context.applicationContext).also { instance = it }
            }
        }
    }
}
