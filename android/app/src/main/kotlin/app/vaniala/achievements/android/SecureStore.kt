package app.vaniala.achievements.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.vaniala.achievements.SessionStore
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Guarda um texto cifrado (a sessão ou o login salvo) com uma chave que não sai do Android Keystore. */
class SecureStore(context: Context, name: String = "session") : SessionStore {
    private val preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    override fun read(): String? = runCatching {
        val (iv, data) = preferences.getString("value", null)!!.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance(MODE).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        cipher.doFinal(data).decodeToString()
    }.getOrNull()

    override fun write(value: String?) {
        if (value == null) {
            preferences.edit().clear().apply()
            return
        }
        val cipher = Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val data = cipher.doFinal(value.encodeToByteArray())
        val stored = listOf(cipher.iv, data).joinToString(":") { Base64.encodeToString(it, Base64.NO_WRAP) }
        preferences.edit().putString("value", stored).apply()
    }

    private fun key(): SecretKey {
        val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keystore.getKey(ALIAS, null) as SecretKey?)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val ALIAS = "session"
        const val MODE = "AES/GCM/NoPadding"
    }
}
