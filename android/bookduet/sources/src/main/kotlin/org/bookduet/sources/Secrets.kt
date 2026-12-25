package org.bookduet.sources

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Passwords and keys, one file for each source. Never in the database, a backup or a log. */
interface Secrets {
    suspend fun of(source: String): Map<String, String>

    suspend fun keep(source: String, secrets: Map<String, String>)

    suspend fun forget(source: String)
}

/** Encrypted with a key that never leaves the phone's own key store. */
class KeystoreSecrets(private val context: Context) : Secrets {

    override suspend fun of(source: String): Map<String, String> = withContext(Dispatchers.IO) {
        val file = fileOf(source)
        if (!file.exists()) return@withContext emptyMap()
        try {
            val kept = file.readBytes()
            val cipher = Cipher.getInstance(Method)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TagBits, kept, 0, IvBytes))
            val json = JSONObject(String(cipher.doFinal(kept, IvBytes, kept.size - IvBytes)))
            json.keys().asSequence().associateWith(json::getString)
        } catch (_: GeneralSecurityException) {
            // The key went with a reset of the phone's lock. The reader signs in again.
            emptyMap()
        }
    }

    override suspend fun keep(source: String, secrets: Map<String, String>) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(Method)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        fileOf(source).writeBytes(cipher.iv + cipher.doFinal(JSONObject(secrets).toString().toByteArray()))
    }

    override suspend fun forget(source: String) {
        withContext(Dispatchers.IO) { fileOf(source).delete() }
    }

    private fun fileOf(source: String) = File(context.noBackupFilesDir, "secrets").apply { mkdirs() }.resolve(source)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(Store).apply { load(null) }
        (store.getKey(KeyName, null) as? SecretKey)?.let { return it }
        val made = KeyGenParameterSpec
            .Builder(KeyName, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, Store).apply { init(made) }.generateKey()
    }

    private companion object {
        const val Store = "AndroidKeyStore"
        const val KeyName = "bookduet-sources"
        const val Method = "AES/GCM/NoPadding"
        const val TagBits = 128
        const val IvBytes = 12
    }
}
