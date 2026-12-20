package com.example.androidmaiden.platform.litert

import android.content.*
import android.security.keystore.*
import android.util.Base64
import java.security.*
import javax.crypto.*
import javax.crypto.spec.*

/** Stores only AES-GCM ciphertext in app preferences. The key stays in Android Keystore. */
internal class AndroidModelVault(context: Context) : ModelVault {
    private val storage = context.getSharedPreferences("hub", Context.MODE_PRIVATE)
    private val alias = "androidmaiden.hub"
    /** Finds or creates a non-exportable platform key. */
    private fun key(): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return keys.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    /** Authenticates ciphertext before returning the token. */
    override fun read(): String? {
        val encoded = storage.getString("secret", null) ?: return null
        val data = Base64.decode(encoded, Base64.NO_WRAP)
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
            doFinal(data, 12, data.size - 12).decodeToString()
        }
    }

    /** Generates a fresh IV on each replacement. */
    override fun save(value: String?) {
        val encrypted = value?.let {
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.ENCRYPT_MODE, key())
                Base64.encodeToString(iv + doFinal(it.encodeToByteArray()), Base64.NO_WRAP)
            }
        }
        check(storage.edit().putString("secret", encrypted).commit()) { "Could not save credential." }
    }
}
