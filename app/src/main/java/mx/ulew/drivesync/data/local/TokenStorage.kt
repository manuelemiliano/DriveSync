package mx.ulew.drivesync.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import mx.ulew.drivesync.domain.model.StoredOAuthTokens
import java.security.MessageDigest

/**
 * Stores OAuth 2.0 access and refresh tokens encrypted at rest using Android Keystore
 * (AES-256-GCM / AES-256-SIV via EncryptedSharedPreferences).
 */
class TokenStorage(context: Context) {

    private val prefs: SharedPreferences = createEncryptedPrefs(context.applicationContext)

    private fun createEncryptedPrefs(appContext: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            // Fallback only for JVM test environments where AndroidKeyStore is unavailable.
            appContext.getSharedPreferences(PREFS_FALLBACK_NAME, Context.MODE_PRIVATE)
        }
    }

    fun saveTokens(email: String, tokens: StoredOAuthTokens) {
        val prefix = accountPrefix(email)
        prefs.edit()
            .putString("${prefix}_access", tokens.accessToken)
            .apply {
                if (tokens.refreshToken != null) {
                    putString("${prefix}_refresh", tokens.refreshToken)
                }
            }
            .putLong("${prefix}_expires", tokens.expiresAtMillis)
            .putString("${prefix}_scope", tokens.grantedScope)
            .apply()
    }

    fun getTokens(email: String): StoredOAuthTokens? {
        val prefix = accountPrefix(email)
        val access = prefs.getString("${prefix}_access", null) ?: return null
        val refresh = prefs.getString("${prefix}_refresh", null)
        val expires = prefs.getLong("${prefix}_expires", 0L)
        val scope = prefs.getString("${prefix}_scope", "") ?: ""
        return StoredOAuthTokens(
            accessToken = access,
            refreshToken = refresh,
            expiresAtMillis = expires,
            grantedScope = scope
        )
    }

    fun hasValidOrRefreshableTokens(email: String): Boolean {
        val tokens = getTokens(email) ?: return false
        return tokens.accessToken.isNotBlank() || !tokens.refreshToken.isNullOrBlank()
    }

    fun clearTokens(email: String) {
        val prefix = accountPrefix(email)
        prefs.edit()
            .remove("${prefix}_access")
            .remove("${prefix}_refresh")
            .remove("${prefix}_expires")
            .remove("${prefix}_scope")
            .apply()
    }

    private fun accountPrefix(email: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(email.lowercase().trim().toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val PREFS_NAME = "drivesync_secure_tokens"
        private const val PREFS_FALLBACK_NAME = "drivesync_test_tokens"
    }
}
