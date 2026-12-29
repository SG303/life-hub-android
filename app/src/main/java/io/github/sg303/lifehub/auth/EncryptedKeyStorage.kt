package io.github.sg303.lifehub.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// Kept in its own file so Android backup can exclude it (see data_extraction_rules.xml).
private val Context.accessStore by preferencesDataStore(
    name = "access",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** The device key, encrypted with an AES key that never leaves the Android Keystore. */
class EncryptedKeyStorage(context: Context) : KeyStorage {
    private val store: DataStore<Preferences> = context.applicationContext.accessStore

    // Whatever goes wrong, the app gets itself a new key with the session (see Access).
    override suspend fun read(): DeviceKey? = try {
        store.data.first()[KEY]?.let { Json.decodeFromString<DeviceKey>(decrypt(it).decodeToString()) }
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: ProviderException) {
        null
    }

    override suspend fun write(key: DeviceKey?) {
        val sealed = try {
            key?.let { encrypt(Json.encodeToString(it).encodeToByteArray()) }
        } catch (_: GeneralSecurityException) {
            null // Not saved, never in plain text: works until the app restarts, then it gets a new one.
        } catch (_: ProviderException) {
            null
        }
        try {
            store.edit { if (sealed == null) it.remove(KEY) else it[KEY] = sealed }
        } catch (_: IOException) {
            // Storage full: as above.
        }
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secret() ?: createSecret())
        return cipher.iv + cipher.doFinal(plain)
    }

    private fun decrypt(sealed: ByteArray): ByteArray {
        val secret = secret()
        if (secret == null || sealed.size <= IV_BYTES) throw GeneralSecurityException("Not decryptable")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
        return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }

    private fun secret(): SecretKey? =
        KeyStore.getInstance(PROVIDER).apply { load(null) }.getKey(ALIAS, null) as? SecretKey

    private fun createSecret(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
        init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generateKey()
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "device_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        val KEY = byteArrayPreferencesKey("device_key")
    }
}
