package mx.ulew.drivesync.data.auth

import android.accounts.Account
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import mx.ulew.drivesync.data.local.AccountDao
import mx.ulew.drivesync.data.local.GoogleAccountEntity
import mx.ulew.drivesync.data.local.TokenStorage
import mx.ulew.drivesync.domain.model.DriveScopeOption
import mx.ulew.drivesync.domain.model.GoogleAccountInfo
import mx.ulew.drivesync.domain.model.StoredOAuthTokens
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

sealed class DriveAuthResult {
    data class Authorized(val email: String, val accessToken: String) : DriveAuthResult()
    data class ResolutionRequired(
        val email: String,
        val scopeOption: DriveScopeOption,
        val pendingIntent: PendingIntent
    ) : DriveAuthResult()
    data class Error(val message: String) : DriveAuthResult()
}

/**
 * Coordinates Google account selection (system AccountPicker) and Google Drive API v3
 * OAuth 2.0 authorization via Play Services Identity AuthorizationClient, persisting
 * tokens in EncryptedSharedPreferences for multi-account background sync.
 */
class GoogleAuthManager(
    private val appContext: Context,
    private val accountDao: AccountDao,
    private val tokenStorage: TokenStorage,
    private val userInfoApi: GoogleUserInfoApi
) {
    private val authorizationClient = Identity.getAuthorizationClient(appContext)

    fun getAppPackageName(): String = appContext.packageName

    @Suppress("DEPRECATION")
    fun getSigningSha1Fingerprint(): String {
        return try {
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = appContext.packageManager.getPackageInfo(
                    appContext.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                info.signingInfo?.apkContentsSigners
            } else {
                val info = appContext.packageManager.getPackageInfo(
                    appContext.packageName,
                    PackageManager.GET_SIGNATURES
                )
                info.signatures
            }
            val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return "No disponible"
            val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
            digest.joinToString(":") { "%02X".format(it) }
        } catch (_: Exception) {
            "No disponible"
        }
    }

    /**
     * Registers a Google account selected via Android's native zero-permission Account Picker
     * so Drive API authorization can immediately proceed.
     */
    suspend fun registerChosenGoogleAccount(
        email: String,
        preferredScope: DriveScopeOption
    ): GoogleAccountInfo {
        val cleanEmail = email.trim()
        val existing = accountDao.getAccountByEmail(cleanEmail)
        val entity = GoogleAccountEntity(
            email = cleanEmail,
            displayName = existing?.displayName?.takeIf { it.isNotBlank() }
                ?: cleanEmail.substringBefore("@"),
            photoUrl = existing?.photoUrl,
            driveAuthorized = existing?.driveAuthorized ?: false,
            grantedScope = existing?.grantedScope ?: preferredScope.scopeUri,
            isActive = true,
            addedAtMillis = existing?.addedAtMillis ?: System.currentTimeMillis()
        )
        accountDao.upsertAccount(entity)
        accountDao.setActiveAccount(cleanEmail)
        return entity.toDomain()
    }

    /**
     * Requests OAuth 2.0 authorization for Google Drive API (`DriveScopes.DRIVE` or `DRIVE_FILE`)
     * plus `userinfo.email` and `userinfo.profile` scopes via Play Services `AuthorizationClient`.
     * Works directly with the Android OAuth 2.0 Client ID (package name + SHA-1) in Google Cloud Console.
     */
    suspend fun requestDriveAuthorization(
        email: String,
        scopeOption: DriveScopeOption
    ): DriveAuthResult {
        val scopes = listOf(
            Scope(scopeOption.scopeUri),
            Scope(SCOPE_USERINFO_EMAIL),
            Scope(SCOPE_USERINFO_PROFILE)
        )
        val account = Account(email, GOOGLE_ACCOUNT_TYPE)

        val authResult = try {
            val standardRequest = AuthorizationRequest.Builder()
                .setRequestedScopes(scopes)
                .setAccount(account)
                .build()
            authorizationClient.authorize(standardRequest).await()
        } catch (apiEx: ApiException) {
            return DriveAuthResult.Error(formatApiException(apiEx))
        } catch (e: Exception) {
            return DriveAuthResult.Error(
                "Error al autorizar Google Drive: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
        }

        return if (authResult.hasResolution()) {
            val pendingIntent = authResult.pendingIntent
            if (pendingIntent != null) {
                DriveAuthResult.ResolutionRequired(email, scopeOption, pendingIntent)
            } else {
                DriveAuthResult.Error("Google Play Services no devolvió un diálogo de consentimiento válido.")
            }
        } else {
            val accessToken = authResult.accessToken
            if (accessToken.isNullOrBlank()) {
                DriveAuthResult.Error("No se obtuvo un token de acceso de Google Drive.")
            } else {
                val resolvedEmail = persistAuthorizedSession(
                    fallbackEmail = email,
                    accessToken = accessToken,
                    scopeOption = scopeOption
                )
                DriveAuthResult.Authorized(resolvedEmail, accessToken)
            }
        }
    }

    /**
     * Completes Drive authorization after the user responds to the OAuth consent IntentSender.
     */
    suspend fun handleDriveAuthorizationIntent(
        email: String,
        scopeOption: DriveScopeOption,
        resultCode: Int,
        intentData: Intent?
    ): DriveAuthResult {
        if (resultCode != Activity.RESULT_OK && intentData == null) {
            return DriveAuthResult.Error(
                "Consentimiento de Google Drive cancelado. Asegúrate de aprobar los permisos solicitados."
            )
        }
        if (intentData == null) {
            return DriveAuthResult.Error("No se recibieron datos de autorización desde Google Play Services.")
        }
        return try {
            val result = authorizationClient.getAuthorizationResultFromIntent(intentData)
            val accessToken = result.accessToken
            if (accessToken.isNullOrBlank()) {
                DriveAuthResult.Error("No se recibió el token de acceso tras el consentimiento.")
            } else {
                val resolvedEmail = persistAuthorizedSession(
                    fallbackEmail = email,
                    accessToken = accessToken,
                    scopeOption = scopeOption
                )
                DriveAuthResult.Authorized(resolvedEmail, accessToken)
            }
        } catch (apiEx: ApiException) {
            DriveAuthResult.Error(formatApiException(apiEx))
        } catch (e: Exception) {
            DriveAuthResult.Error(
                "Fallo al completar la autorización de Drive: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
        }
    }

    /**
     * Returns a fresh, valid OAuth 2.0 Bearer access token for [email], transparently renewing
     * silently via Play Services AuthorizationClient so WorkManager and restarts never re-prompt.
     */
    suspend fun getValidAccessToken(
        email: String,
        forceRefresh: Boolean = false
    ): String {
        val stored = tokenStorage.getTokens(email)
        if (!forceRefresh && stored != null && !stored.isExpired() && stored.accessToken.isNotBlank()) {
            return stored.accessToken
        }

        val accountEntity = accountDao.getAccountByEmail(email)
        val scopeOption = DriveScopeOption.fromScopeUri(
            accountEntity?.grantedScope ?: stored?.grantedScope
        )

        val silentRequest = AuthorizationRequest.Builder()
            .setRequestedScopes(
                listOf(
                    Scope(scopeOption.scopeUri),
                    Scope(SCOPE_USERINFO_EMAIL),
                    Scope(SCOPE_USERINFO_PROFILE)
                )
            )
            .setAccount(Account(email, GOOGLE_ACCOUNT_TYPE))
            .build()

        val authResult = runCatching {
            authorizationClient.authorize(silentRequest).await()
        }.getOrNull()

        if (authResult != null && !authResult.hasResolution() && !authResult.accessToken.isNullOrBlank()) {
            val freshToken = authResult.accessToken!!
            persistAuthorizedSession(
                fallbackEmail = email,
                accessToken = freshToken,
                scopeOption = scopeOption
            )
            return freshToken
        }

        throw IllegalStateException(
            "La sesión de Google Drive para $email expiró o requiere reautorización desde la pestaña Cuentas."
        )
    }

    suspend fun signOutAccount(email: String) {
        tokenStorage.clearTokens(email)
        accountDao.deleteAccount(email)
        val remaining = accountDao.getAllAccounts()
        if (remaining.isNotEmpty() && remaining.none { it.isActive }) {
            accountDao.setActiveAccount(remaining.first().email)
        }
    }

    private suspend fun persistAuthorizedSession(
        fallbackEmail: String,
        accessToken: String,
        scopeOption: DriveScopeOption
    ): String {
        val profile = runCatching {
            userInfoApi.getUserInfo("Bearer $accessToken")
        }.getOrNull()

        val effectiveEmail = profile?.email?.takeIf { it.isNotBlank() } ?: fallbackEmail
        val existing = accountDao.getAccountByEmail(effectiveEmail)
            ?: accountDao.getAccountByEmail(fallbackEmail)

        val updatedEntity = GoogleAccountEntity(
            email = effectiveEmail,
            displayName = profile?.name?.takeIf { it.isNotBlank() }
                ?: existing?.displayName?.takeIf { it.isNotBlank() }
                ?: effectiveEmail.substringBefore("@"),
            photoUrl = profile?.picture?.takeIf { it.isNotBlank() } ?: existing?.photoUrl,
            driveAuthorized = true,
            grantedScope = scopeOption.scopeUri,
            isActive = true,
            addedAtMillis = existing?.addedAtMillis ?: System.currentTimeMillis()
        )
        accountDao.upsertAccount(updatedEntity)
        accountDao.setActiveAccount(effectiveEmail)

        val tokens = StoredOAuthTokens(
            accessToken = accessToken,
            refreshToken = null,
            expiresAtMillis = System.currentTimeMillis() + DEFAULT_TOKEN_TTL_MILLIS,
            grantedScope = scopeOption.scopeUri
        )
        tokenStorage.saveTokens(effectiveEmail, tokens)
        return effectiveEmail
    }

    private fun formatApiException(apiEx: ApiException): String {
        val rawMessage = apiEx.localizedMessage.orEmpty()
        if (apiEx.statusCode == 10 || rawMessage.contains("UNREGISTERED_ON_API_CONSOLE", ignoreCase = true)) {
            return "App no registrada en Google Cloud Console (${apiEx.statusCode}): crea un ID de cliente OAuth Android con paquete '${getAppPackageName()}' y SHA-1 '${getSigningSha1Fingerprint()}'."
        }
        return when (apiEx.statusCode) {
            7 -> "Error de red (7): verifica la conexión a Internet del dispositivo."
            16 -> "Autorización cancelada por el usuario (16)."
            else -> "Error de Google Play Services (${apiEx.statusCode}): ${rawMessage.ifBlank { "verifica la configuración OAuth en Cloud Console" }}"
        }
    }

    companion object {
        private const val GOOGLE_ACCOUNT_TYPE = "com.google"
        private const val SCOPE_USERINFO_EMAIL = "https://www.googleapis.com/auth/userinfo.email"
        private const val SCOPE_USERINFO_PROFILE = "https://www.googleapis.com/auth/userinfo.profile"
        private const val DEFAULT_TOKEN_TTL_MILLIS = 50L * 60L * 1000L
    }
}
