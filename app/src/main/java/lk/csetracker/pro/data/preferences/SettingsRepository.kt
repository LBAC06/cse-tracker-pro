package lk.csetracker.pro.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import lk.csetracker.pro.domain.model.AppSettings
import lk.csetracker.pro.domain.validation.Validators
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "cse_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val POLL_SEC = intPreferencesKey("poll_sec")
        val FEE_LEG_PCT = doublePreferencesKey("fee_leg_pct")
        val NOTIFY_ENABLED = booleanPreferencesKey("notify_enabled")
        val AUTO_POLL_FG = booleanPreferencesKey("auto_poll_fg")
        val BG_SYNC_ENABLED = booleanPreferencesKey("bg_sync_enabled")
        val BG_SYNC_INTERVAL_MIN = intPreferencesKey("bg_sync_interval_min")
        val MIN_TURNOVER = doublePreferencesKey("min_turnover")
        val DIP_THRESHOLD = doublePreferencesKey("dip_threshold_pct")
        val SURGE_THRESHOLD = doublePreferencesKey("surge_threshold_pct")
        val TRUSTED_SYMBOLS = stringSetPreferencesKey("trusted_symbols")
        val CLOSED_SESSION_DATE = stringPreferencesKey("closed_session_date")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data
        .catch { e ->
            if (e is IOException) emit(androidx.datastore.preferences.core.emptyPreferences())
            else throw e
        }
        .map { prefs ->
            Validators.sanitizeSettings(
                AppSettings(
                    pollSec = prefs[Keys.POLL_SEC] ?: 15,
                    feeLegPct = prefs[Keys.FEE_LEG_PCT] ?: 1.12,
                    notifyEnabled = prefs[Keys.NOTIFY_ENABLED] ?: true,
                    autoPollForeground = prefs[Keys.AUTO_POLL_FG] ?: true,
                    bgSyncEnabled = prefs[Keys.BG_SYNC_ENABLED] ?: false,
                    bgSyncIntervalMin = prefs[Keys.BG_SYNC_INTERVAL_MIN] ?: 15,
                    minTurnover = prefs[Keys.MIN_TURNOVER] ?: 500_000.0,
                    dipThresholdPct = prefs[Keys.DIP_THRESHOLD] ?: -2.0,
                    surgeThresholdPct = prefs[Keys.SURGE_THRESHOLD] ?: 2.5,
                    trustedSymbols = prefs[Keys.TRUSTED_SYMBOLS] ?: AppSettings.DEFAULT_TRUSTED
                )
            )
        }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun updateSettings(settings: AppSettings) {
        val clean = Validators.sanitizeSettings(settings)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.POLL_SEC] = clean.pollSec
            prefs[Keys.FEE_LEG_PCT] = clean.feeLegPct
            prefs[Keys.NOTIFY_ENABLED] = clean.notifyEnabled
            prefs[Keys.AUTO_POLL_FG] = clean.autoPollForeground
            prefs[Keys.BG_SYNC_ENABLED] = clean.bgSyncEnabled
            prefs[Keys.BG_SYNC_INTERVAL_MIN] = clean.bgSyncIntervalMin
            prefs[Keys.MIN_TURNOVER] = clean.minTurnover
            prefs[Keys.DIP_THRESHOLD] = clean.dipThresholdPct
            prefs[Keys.SURGE_THRESHOLD] = clean.surgeThresholdPct
            prefs[Keys.TRUSTED_SYMBOLS] = clean.trustedSymbols
        }
    }

    suspend fun getClosedSessionDate(): String? =
        context.settingsDataStore.data.first()[Keys.CLOSED_SESSION_DATE]

    suspend fun setClosedSessionDate(dateIso: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CLOSED_SESSION_DATE] = dateIso
        }
    }
}
