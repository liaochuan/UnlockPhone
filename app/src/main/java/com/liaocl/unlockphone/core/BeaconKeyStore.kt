package com.liaocl.unlockphone.core

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 配对密钥存储：16 字节配对密钥由 Android Keystore 内的 AES 密钥（alias
 * [KEY_ALIAS]）以 AES/GCM/NoPadding 加密，密文与每次新生成的 12 字节 IV
 * 以 `Base64(iv || ciphertext)` 保存到私有 SharedPreferences。
 *
 * - 不保存明文密钥，不打印密钥 / IV / 密文 / 异常细节；
 * - 解密失败（Keystore 密钥被清除、数据损坏等）返回 null，由 [ensureKey]
 *   生成新密钥覆盖，旧密钥随之失效，需要在电脑端重新配对；
 * - [clear] 仅应在用户二次确认重置配对后调用，不会自动调用。
 */
object BeaconKeyStore {
    const val PREFS_NAME = "unlockphone_beacon"

    private const val KEY_BLOB = "key_blob_v1"
    private const val KEY_ALIAS = "unlockphone_beacon_key_v1"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEY_SIZE = 16
    private const val IV_SIZE = 12
    private const val GCM_TAG_BITS = 128
    private const val GCM_TAG_SIZE = 16
    private const val STORED_BLOB_SIZE = IV_SIZE + KEY_SIZE + GCM_TAG_SIZE
    private const val WRAPPING_KEY_SIZE_BITS = 256

    private const val GENERATE_ERROR = "无法生成或保存配对密钥，请重试"
    private const val SAVE_ERROR = "无法保存配对密钥，请重试"
    private const val CLEAR_ERROR = "无法清除配对密钥，请重试"

    private val secureRandom = SecureRandom()

    /** 读取并解密已保存的配对密钥；未保存或解密失败时返回 null，不抛出底层异常细节。 */
    @Synchronized
    fun loadOrNull(context: Context): ByteArray? {
        val stored = try {
            prefs(context).getString(KEY_BLOB, null)
        } catch (e: Exception) {
            null
        } ?: return null

        return try {
            val blob = Base64.getDecoder().decode(stored)
            if (blob.size != STORED_BLOB_SIZE) return null
            val iv = blob.copyOfRange(0, IV_SIZE)
            val ciphertext = blob.copyOfRange(IV_SIZE, blob.size)
            val wrappingKey = keyStore().getKey(KEY_ALIAS, null) as? SecretKey ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plaintext = cipher.doFinal(ciphertext)
            if (plaintext.size != KEY_SIZE) {
                plaintext.fill(0)
                return null
            }
            plaintext
        } catch (e: Exception) {
            null
        }
    }

    /** 已存在可解密密钥则返回；否则用 [SecureRandom] 生成 16 字节新密钥并加密保存。 */
    @Synchronized
    fun ensureKey(context: Context): ByteArray {
        loadOrNull(context)?.let { return it }
        return try {
            val key = ByteArray(KEY_SIZE)
            secureRandom.nextBytes(key)
            save(context, key)
            key
        } catch (e: Exception) {
            throw IllegalStateException(GENERATE_ERROR)
        }
    }

    /** 仅接受 16 字节密钥；每次用新 IV 加密并覆盖保存。失败抛出可读异常，不包含敏感数据。 */
    @Synchronized
    fun save(context: Context, key: ByteArray) {
        require(key.size == KEY_SIZE) { "Pairing key must be 16 bytes" }
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, loadOrCreateWrappingKey())
            val iv = cipher.iv
            if (iv == null || iv.size != IV_SIZE) throw IllegalStateException("Invalid IV length")
            val ciphertext = cipher.doFinal(key)
            if (ciphertext.size != KEY_SIZE + GCM_TAG_SIZE) {
                throw IllegalStateException("Invalid ciphertext length")
            }
            val encoded = Base64.getEncoder().encodeToString(iv + ciphertext)
            val committed = prefs(context).edit().putString(KEY_BLOB, encoded).commit()
            if (!committed) throw IllegalStateException("SharedPreferences commit failed")
        } catch (e: Exception) {
            throw IllegalStateException(SAVE_ERROR)
        }
    }

    /** 仅供用户在界面二次确认重置配对后调用；移除密文并尽力删除 Keystore 包装密钥。 */
    @Synchronized
    fun clear(context: Context) {
        try {
            val committed = prefs(context).edit().remove(KEY_BLOB).commit()
            if (!committed) throw IllegalStateException("SharedPreferences commit failed")
        } catch (e: Exception) {
            throw IllegalStateException(CLEAR_ERROR)
        }
        // 密文已清除；即使旧包装密钥删除失败，也无法再从中解出任何配对密钥。
        runCatching { keyStore().deleteEntry(KEY_ALIAS) }
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun keyStore(): KeyStore =
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun loadOrCreateWrappingKey(): SecretKey {
        val store = keyStore()
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(WRAPPING_KEY_SIZE_BITS)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }
}
