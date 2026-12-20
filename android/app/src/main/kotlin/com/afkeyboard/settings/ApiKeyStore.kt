package com.afkeyboard.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The Deepgram and Groq keys, encrypted with a key that never leaves Android Keystore. */
class ApiKeyStore(directory: File, private val encryptionKey: () -> SecretKey) {
    // noBackupFilesDir is left out of both cloud backup and device transfer.
    constructor(context: Context) : this(context.noBackupFilesDir, ::androidKeystoreKey)

    private val file = File(directory, "keys.bin")

    fun load(): ApiKeys? {
        if (!file.exists()) return null
        val bytes = file.readBytes()
        if (bytes.size <= IV_BYTES) return null
        return try {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
            val (deepgram, groq) = cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString().split('\n')
            ApiKeys(deepgram, groq)
        } catch (_: GeneralSecurityException) {
            null // corrupt, or the Keystore key is gone: ask for the keys again
        } catch (_: ProviderException) {
            null // Android Keystore itself failed
        }
    }

    /** The keys must have been accepted: an accepted key has no line breaks. */
    fun save(keys: ApiKeys) {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        file.writeBytes(cipher.iv + cipher.doFinal("${keys.deepgram}\n${keys.groq}".encodeToByteArray()))
    }

    private companion object {
        const val CIPHER = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}

private fun androidKeystoreKey(): SecretKey {
    val alias = "api-keys"
    val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (keystore.getKey(alias, null) as SecretKey?)?.let { return it }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    generator.init(
        KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
    )
    return generator.generateKey()
}
