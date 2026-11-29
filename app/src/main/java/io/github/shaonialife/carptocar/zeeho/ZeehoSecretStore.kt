package io.github.shaonialife.carptocar.zeeho

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Encrypts opt-in network credentials and the existing PXC private key at rest. */
class ZeehoSecretStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("zeeho_secrets", Context.MODE_PRIVATE)
    private val random = SecureRandom()

    fun put(name: String, plain: String) {
        val sealed = ZeehoSecretEnvelope.seal(key(), name, plain, random)
        prefs.edit().putString(name, sealed).apply()
    }

    fun get(name: String): String? {
        val sealed = prefs.getString(name, null) ?: return null
        return ZeehoSecretEnvelope.open(key(), name, sealed)
    }

    fun contains(name: String): Boolean = prefs.contains(name)
    fun remove(name: String) { prefs.edit().remove(name).apply() }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        return generator.generateKey()
    }

    companion object { private const val ALIAS = "zeeho_bridge_secrets_v1" }
}
