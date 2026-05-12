package com.studypur.quizx.common

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Returns a [SharedPreferences] backed by AES-256 / Tink-encrypted keys + values.
 *
 * Why: the legacy `app_session` prefs file stored userId, role, sessionId, and
 * pending-email in plaintext under `/data/data/com.studypur.quizx/shared_prefs/`,
 * accessible to any process with root or to anyone who pulls a backup. Even
 * non-rooted devices can leak prefs through `adb backup`. Encrypted prefs raise
 * the bar significantly: the master key sits in the AndroidKeyStore (hardware-
 * backed where available), and the on-disk file is opaque ciphertext.
 *
 * The first call after upgrade migrates any existing plaintext prefs into the
 * encrypted store and clears the old file, so existing logged-in users don't
 * have to re-authenticate.
 */
object SecurePrefs {

    private const val LEGACY_PREFS = "app_session"
    private const val ENCRYPTED_PREFS = "app_session_secure"

    @Volatile
    private var cached: SharedPreferences? = null

    fun get(context: Context): SharedPreferences {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val app = context.applicationContext
            val masterKey = MasterKey.Builder(app)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            val secure = EncryptedSharedPreferences.create(
                app,
                ENCRYPTED_PREFS,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            migrateLegacyPrefs(app, secure)
            cached = secure
            return secure
        }
    }

    private fun migrateLegacyPrefs(context: Context, secure: SharedPreferences) {
        val legacy = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val legacyAll = legacy.all
        if (legacyAll.isEmpty()) return
        val editor = secure.edit()
        for ((key, value) in legacyAll) {
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                else -> Unit // ignore unsupported types
            }
        }
        editor.apply()
        legacy.edit().clear().apply()
    }
}
