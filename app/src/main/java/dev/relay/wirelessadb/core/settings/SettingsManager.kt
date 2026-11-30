package dev.relay.wirelessadb.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.relay.wirelessadb.core.model.AppSettings
import dev.relay.wirelessadb.core.model.BatPairingCodePolicy
import dev.relay.wirelessadb.core.model.TerminalType
import dev.relay.wirelessadb.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.relayDataStore: DataStore<Preferences> by preferencesDataStore(name = "relay_settings")

/**
 * Persists user preferences and last successful connection metadata using Jetpack DataStore.
 * Security invariant: Never stores temporary pairing codes or credentials.
 */
class SettingsManager(context: Context) {

    private val dataStore = context.applicationContext.relayDataStore

    val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            autoRefreshIntervalSeconds = prefs[KEY_AUTO_REFRESH_SECONDS] ?: 10,
            preferredTerminal = prefs[KEY_PREFERRED_TERMINAL]
                ?.let { runCatching { TerminalType.valueOf(it) }.getOrNull() }
                ?: TerminalType.PowerShell,
            includePathGuidanceInExport = prefs[KEY_INCLUDE_PATH_GUIDANCE] ?: true,
            includeVerificationInExport = prefs[KEY_INCLUDE_VERIFICATION] ?: true,
            batPairingCodePolicy = prefs[KEY_BAT_PAIRING_POLICY]
                ?.let { runCatching { BatPairingCodePolicy.valueOf(it) }.getOrNull() }
                ?: BatPairingCodePolicy.PromptAtRuntime,
            keepScreenAwakeDuringSetup = prefs[KEY_KEEP_SCREEN_AWAKE] ?: true,
            hapticFeedbackEnabled = prefs[KEY_HAPTIC_FEEDBACK] ?: true,
            themeMode = prefs[KEY_THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.System,
            dynamicColorEnabled = prefs[KEY_DYNAMIC_COLOR] ?: true,
            lastSuccessfulEndpoint = prefs[KEY_LAST_SUCCESS_ENDPOINT],
            lastSuccessfulAtMillis = prefs[KEY_LAST_SUCCESS_TIME],
        )
    }

    suspend fun setAutoRefreshInterval(seconds: Int) {
        dataStore.edit { it[KEY_AUTO_REFRESH_SECONDS] = seconds.coerceIn(0, 300) }
    }

    suspend fun setPreferredTerminal(terminal: TerminalType) {
        dataStore.edit { it[KEY_PREFERRED_TERMINAL] = terminal.name }
    }

    suspend fun setIncludePathGuidanceInExport(enabled: Boolean) {
        dataStore.edit { it[KEY_INCLUDE_PATH_GUIDANCE] = enabled }
    }

    suspend fun setIncludeVerificationInExport(enabled: Boolean) {
        dataStore.edit { it[KEY_INCLUDE_VERIFICATION] = enabled }
    }

    suspend fun setBatPairingCodePolicy(policy: BatPairingCodePolicy) {
        dataStore.edit { it[KEY_BAT_PAIRING_POLICY] = policy.name }
    }

    suspend fun setKeepScreenAwakeDuringSetup(enabled: Boolean) {
        dataStore.edit { it[KEY_KEEP_SCREEN_AWAKE] = enabled }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_HAPTIC_FEEDBACK] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_DYNAMIC_COLOR] = enabled }
    }

    suspend fun recordSuccessfulConnection(endpoint: String, timestampMillis: Long = System.currentTimeMillis()) {
        dataStore.edit {
            it[KEY_LAST_SUCCESS_ENDPOINT] = endpoint
            it[KEY_LAST_SUCCESS_TIME] = timestampMillis
        }
    }

    companion object {
        private val KEY_AUTO_REFRESH_SECONDS = intPreferencesKey("auto_refresh_seconds")
        private val KEY_PREFERRED_TERMINAL = stringPreferencesKey("preferred_terminal")
        private val KEY_INCLUDE_PATH_GUIDANCE = booleanPreferencesKey("include_path_guidance")
        private val KEY_INCLUDE_VERIFICATION = booleanPreferencesKey("include_verification")
        private val KEY_BAT_PAIRING_POLICY = stringPreferencesKey("bat_pairing_policy")
        private val KEY_KEEP_SCREEN_AWAKE = booleanPreferencesKey("keep_screen_awake")
        private val KEY_HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val KEY_LAST_SUCCESS_ENDPOINT = stringPreferencesKey("last_success_endpoint")
        private val KEY_LAST_SUCCESS_TIME = longPreferencesKey("last_success_time")
    }
}
