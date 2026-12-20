package dev.axtell.kimaiwidget.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dev.axtell.kimaiwidget.BuildConfig
import java.security.KeyStore
import java.time.DayOfWeek
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts small secrets. The real one uses a non-exportable AES key in the Android Keystore. */
interface SecretCipher {
    fun encrypt(plain: String): String
    fun decrypt(blob: String): String?
}

/**
 * AES-256-GCM with a key generated inside the Android Keystore (hardware-backed where the phone
 * has it; StrongBox is not required). The key never leaves the Keystore, so the stored blob is
 * useless if copied off the device. Blob format: base64(iv) + ":" + base64(ciphertext+tag).
 */
class KeystoreCipher(private val alias: String = "kimai_api_token_v1") : SecretCipher {
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    override fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
    }

    override fun decrypt(blob: String): String? = try {
        val (ivB64, ctB64) = blob.split(':', limit = 2).let { it[0] to it[1] }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP)))
        String(c.doFinal(Base64.decode(ctB64, Base64.NO_WRAP)), Charsets.UTF_8)
    } catch (e: Exception) {
        // Key lost (e.g. app data restored to another phone) or blob damaged: ask for the token again.
        null
    }
}

data class AppSettings(
    val serverUrl: String,
    val hasToken: Boolean,
    val weekStart: DayOfWeek,
)

/**
 * Server URL, week start and the encrypted API token in private SharedPreferences.
 * Backups are off for the whole app (manifest), so the token blob never leaves the phone.
 */
class SettingsStore(context: Context, private val cipher: SecretCipher = KeystoreCipher()) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        serverUrl = prefs.getString(KEY_URL, null) ?: BuildConfig.DEFAULT_SERVER_URL,
        hasToken = prefs.contains(KEY_TOKEN),
        weekStart = TimeMath.parseDayOfWeek(prefs.getString(KEY_WEEK_START, null), defaultWeekStart()),
    )

    fun token(): String? = prefs.getString(KEY_TOKEN, null)?.let { cipher.decrypt(it) }

    fun save(serverUrl: String, weekStart: DayOfWeek, newToken: String?) {
        val e = prefs.edit()
            .putString(KEY_URL, serverUrl.trim())
            .putString(KEY_WEEK_START, weekStart.name)
        if (!newToken.isNullOrBlank()) e.putString(KEY_TOKEN, cipher.encrypt(newToken.trim()))
        e.apply()
    }

    fun clearToken() {
        prefs.edit().remove(KEY_TOKEN).apply()
    }

    companion object {
        private const val KEY_URL = "server_url"
        private const val KEY_TOKEN = "api_token_enc"
        private const val KEY_WEEK_START = "week_start"
        fun defaultWeekStart(): DayOfWeek = TimeMath.parseDayOfWeek(BuildConfig.DEFAULT_WEEK_START, DayOfWeek.MONDAY)
    }
}
