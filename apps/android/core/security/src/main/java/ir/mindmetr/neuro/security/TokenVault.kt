package ir.mindmetr.neuro.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

data class Session(val access: String, val refresh: String, val accountId: String, val consent: Boolean = false)

class TokenVault(context: Context) {
    private val preferences = context.getSharedPreferences("encrypted_session", Context.MODE_PRIVATE)
    private val alias = "mindmetr-session"
    private val keys = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(): SecretKey {
        (keys.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
            generateKey()
        }
    }

    @Synchronized fun read(): Session? {
        val stored = preferences.getString("session", null) ?: return null
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            val data = JSONObject(cipher.doFinal(bytes.copyOfRange(12, bytes.size)).decodeToString())
            Session(data.getString("access"), data.getString("refresh"), data.getString("account"), data.optBoolean("consent"))
        } catch (_: Exception) {
            clear()
            null
        }
    }

    @Synchronized fun save(session: Session) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = JSONObject().put("access", session.access).put("refresh", session.refresh).put("account", session.accountId).put("consent", session.consent)
        val encrypted = cipher.iv + cipher.doFinal(data.toString().encodeToByteArray())
        check(preferences.edit().putString("session", Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit())
    }

    @Synchronized fun clear() {
        check(preferences.edit().remove("session").commit())
    }
}
