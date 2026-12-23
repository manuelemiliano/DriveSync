package mx.ulew.drivesync.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import mx.ulew.drivesync.domain.model.DriveScopeOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.driveSyncDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "drivesync_preferences"
)

class PreferencesDataStore(private val context: Context) {

    val preferredScope: Flow<DriveScopeOption> = context.driveSyncDataStore.data.map { prefs ->
        DriveScopeOption.fromScopeUri(prefs[KEY_DRIVE_SCOPE])
    }

    val defaultWifiOnly: Flow<Boolean> = context.driveSyncDataStore.data.map { prefs ->
        prefs[KEY_DEFAULT_WIFI_ONLY] ?: true
    }

    val defaultChargingOnly: Flow<Boolean> = context.driveSyncDataStore.data.map { prefs ->
        prefs[KEY_DEFAULT_CHARGING_ONLY] ?: false
    }

    suspend fun setPreferredScope(scope: DriveScopeOption) {
        context.driveSyncDataStore.edit { prefs ->
            prefs[KEY_DRIVE_SCOPE] = scope.scopeUri
        }
    }

    suspend fun setDefaultConstraints(wifiOnly: Boolean, chargingOnly: Boolean) {
        context.driveSyncDataStore.edit { prefs ->
            prefs[KEY_DEFAULT_WIFI_ONLY] = wifiOnly
            prefs[KEY_DEFAULT_CHARGING_ONLY] = chargingOnly
        }
    }

    companion object {
        private val KEY_DRIVE_SCOPE = stringPreferencesKey("drive_scope_uri")
        private val KEY_DEFAULT_WIFI_ONLY = booleanPreferencesKey("default_wifi_only")
        private val KEY_DEFAULT_CHARGING_ONLY = booleanPreferencesKey("default_charging_only")
    }
}
