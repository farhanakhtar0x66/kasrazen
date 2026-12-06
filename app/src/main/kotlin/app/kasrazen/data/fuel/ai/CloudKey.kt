package app.kasrazen.data.fuel.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import app.kasrazen.BuildConfig
import app.kasrazen.fuel.Dishware
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Settings for reading plates: the user's own Gemini key (encrypted with an Android Keystore key that never leaves the
 * phone), whether Gemini reading is on, and the plate/katori/glass sizes.
 *
 * Debug builds may also take a key from `local.properties` (GEMINI_API_KEY, git-ignored) for the developer's own
 * testing; release builds never contain one.
 */
class CloudKey(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("fuel_cloud", Context.MODE_PRIVATE)

    /** The key to use: the one pasted in settings, else the developer's debug key. Null when there's none. */
    fun get(): String? = own()?.let(app.kasrazen.fuel.Cloud::cleanKey) ?: BuildConfig.DEV_GEMINI_KEY.takeIf { it.isNotBlank() }

    /** A key was pasted in settings (as opposed to only the developer's debug key). */
    val hasOwn: Boolean get() = prefs.contains("key")
    val hasBuildKey: Boolean get() = BuildConfig.DEV_GEMINI_KEY.isNotBlank()

    fun set(key: String) {
        val c = Cipher.getInstance(AES).apply { init(Cipher.ENCRYPT_MODE, secret()) }
        val sealed = c.doFinal(app.kasrazen.fuel.Cloud.cleanKey(key).toByteArray())
        prefs.edit { putString("key", b64(sealed)); putString("iv", b64(c.iv)) }
    }

    fun clear() = prefs.edit { remove("key"); remove("iv") }

    private fun own(): String? = runCatching {
        val k = prefs.getString("key", null) ?: return null
        val iv = Base64.decode(prefs.getString("iv", null) ?: return null, Base64.NO_WRAP)
        val c = Cipher.getInstance(AES).apply { init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, iv)) }
        String(c.doFinal(Base64.decode(k, Base64.NO_WRAP)))
    }.getOrNull()

    /** Precise reading is on by default only when a debug key came with the build. */
    var enabled: Boolean
        get() = prefs.getBoolean("enabled", hasBuildKey)
        set(v) = prefs.edit { putBoolean("enabled", v) }

    /** Ready to call Gemini: switched on and a key available. */
    val ready: Boolean get() = enabled && get() != null

    var dishware: Dishware
        get() = Dishware(prefs.getInt("plate_cm", 26), prefs.getInt("katori_ml", 150), prefs.getInt("glass_ml", 250))
        set(d) = prefs.edit { putInt("plate_cm", d.plateCm.coerceIn(15, 40)); putInt("katori_ml", d.katoriMl.coerceIn(60, 400)); putInt("glass_ml", d.glassMl.coerceIn(100, 600)) }

    private fun secret(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

    private companion object {
        const val ALIAS = "kasrazen_gemini_key"
        const val AES = "AES/GCM/NoPadding"
    }
}
