package com.sora.ide

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed encrypted secret storage using Android Keystore AES-256-GCM.
 * Stores keystore signing passwords, GitHub personal access tokens, and future AI keys
 * without ever writing plaintext secrets to disk or logs.
 */
object SecretStore {
    private const val PREFS_NAME = "sora_secrets"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "sora_ide_secrets_v1"
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val KEY_GITHUB_PAT = "github_pat"

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun putSecret(context: Context, key: String, plaintext: String) {
        if (plaintext.isEmpty()) {
            removeSecret(context, key)
            return
        }
        runCatching {
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + ct.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(ct, 0, combined, 1 + iv.size, ct.size)
            val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
            prefs(context).edit().putString(key, encoded).apply()
        }
    }

    fun getSecret(context: Context, key: String): String {
        val encoded = prefs(context).getString(key, null) ?: return ""
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            val ivLen = combined[0].toInt() and 0xFF
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ct = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun hasSecret(context: Context, key: String): Boolean =
        !prefs(context).getString(key, null).isNullOrEmpty()

    fun removeSecret(context: Context, key: String) {
        prefs(context).edit().remove(key).apply()
    }

    fun setKeystorePasswords(context: Context, keystoreId: String, storePass: String, keyPass: String) {
        putSecret(context, "ks_store_$keystoreId", storePass)
        putSecret(context, "ks_key_$keystoreId", keyPass)
    }

    fun getKeystorePasswords(context: Context, keystoreId: String): Pair<String, String> =
        getSecret(context, "ks_store_$keystoreId") to getSecret(context, "ks_key_$keystoreId")

    fun deleteKeystorePasswords(context: Context, keystoreId: String) {
        removeSecret(context, "ks_store_$keystoreId")
        removeSecret(context, "ks_key_$keystoreId")
    }

    fun setGithubToken(context: Context, token: String) = putSecret(context, KEY_GITHUB_PAT, token.trim())
    fun getGithubToken(context: Context): String = getSecret(context, KEY_GITHUB_PAT)
    fun hasGithubToken(context: Context): Boolean = hasSecret(context, KEY_GITHUB_PAT)
    fun clearGithubToken(context: Context) = removeSecret(context, KEY_GITHUB_PAT)

    fun setAiApiKey(context: Context, providerId: String, key: String) =
        putSecret(context, "ai_key_${providerId.trim().lowercase()}", key.trim())
    fun getAiApiKey(context: Context, providerId: String): String =
        getSecret(context, "ai_key_${providerId.trim().lowercase()}")
    fun hasAiApiKey(context: Context, providerId: String): Boolean =
        hasSecret(context, "ai_key_${providerId.trim().lowercase()}")
    fun clearAiApiKey(context: Context, providerId: String) =
        removeSecret(context, "ai_key_${providerId.trim().lowercase()}")
}
