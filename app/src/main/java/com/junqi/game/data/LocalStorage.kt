package com.junqi.game.data

import android.content.Context
import android.content.SharedPreferences
import com.junqi.game.engine.GameSerializer
import com.junqi.game.engine.GameSettings
import com.junqi.game.engine.GameState
import com.junqi.game.engine.MatchRecord
import com.junqi.game.engine.PlayerDataBundle
import com.junqi.game.engine.PlayerStats
import com.junqi.game.engine.SavedSetup

/**
 * Purely offline persistence backed by private SharedPreferences.
 */
class LocalStorage(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveActiveGame(state: GameState) {
        prefs.edit().putString(KEY_ACTIVE_GAME, GameSerializer.serializeGameState(state)).apply()
    }

    fun loadActiveGame(): GameState? {
        val raw = prefs.getString(KEY_ACTIVE_GAME, null) ?: return null
        return GameSerializer.deserializeGameState(raw)
    }

    fun hasActiveGame(): Boolean = loadActiveGame() != null

    fun clearActiveGame() {
        prefs.edit().remove(KEY_ACTIVE_GAME).apply()
    }

    fun saveSettings(settings: GameSettings) {
        prefs.edit().putString(KEY_SETTINGS, GameSerializer.serializeSettings(settings)).apply()
    }

    fun loadSettings(): GameSettings =
        GameSerializer.deserializeSettings(prefs.getString(KEY_SETTINGS, null))

    fun saveStats(stats: PlayerStats) {
        prefs.edit().putString(KEY_STATS, GameSerializer.serializeStats(stats)).apply()
    }

    fun loadStats(): PlayerStats =
        GameSerializer.deserializeStats(prefs.getString(KEY_STATS, null))

    fun saveMatchHistory(records: List<MatchRecord>) {
        val trimmed = records
            .sortedByDescending { it.finishedAtMillis }
            .take(PlayerDataBundle.MAX_MATCH_HISTORY)
        prefs.edit().putString(KEY_MATCH_HISTORY, GameSerializer.serializeMatchHistory(trimmed)).apply()
    }

    fun loadMatchHistory(): List<MatchRecord> =
        GameSerializer.deserializeMatchHistory(prefs.getString(KEY_MATCH_HISTORY, null))
            .sortedByDescending { it.finishedAtMillis }
            .take(PlayerDataBundle.MAX_MATCH_HISTORY)

    fun saveCustomSetup(setup: SavedSetup) {
        prefs.edit()
            .putString("$KEY_SETUP_PREFIX${setup.slot}", GameSerializer.serializeSavedSetup(setup))
            .apply()
    }

    fun loadCustomSetups(): List<SavedSetup> {
        val list = mutableListOf<SavedSetup>()
        for (slot in 0 until MAX_SETUP_SLOTS) {
            val raw = prefs.getString("$KEY_SETUP_PREFIX$slot", null) ?: continue
            GameSerializer.deserializeSavedSetup(raw)?.let { list.add(it) }
        }
        return list
    }

    fun saveLastAutoBackupTime(timeMillis: Long) {
        prefs.edit().putLong(KEY_LAST_AUTO_BACKUP, timeMillis).apply()
    }

    fun loadLastAutoBackupTime(): Long = prefs.getLong(KEY_LAST_AUTO_BACKUP, 0L)

    fun saveLastManualBackupTime(timeMillis: Long) {
        prefs.edit().putLong(KEY_LAST_MANUAL_BACKUP, timeMillis).apply()
    }

    fun loadLastManualBackupTime(): Long = prefs.getLong(KEY_LAST_MANUAL_BACKUP, 0L)

    fun saveAutoBackupUri(uriString: String?) {
        val editor = prefs.edit()
        if (uriString.isNullOrBlank()) {
            editor.remove(KEY_AUTO_BACKUP_URI)
        } else {
            editor.putString(KEY_AUTO_BACKUP_URI, uriString)
        }
        editor.apply()
    }

    fun loadAutoBackupUri(): String? = prefs.getString(KEY_AUTO_BACKUP_URI, null)

    fun savePlayerName(name: String) {
        val clean = name.trim().take(12).ifEmpty { DEFAULT_PLAYER_NAME }
        prefs.edit().putString(KEY_PLAYER_NAME, clean).apply()
    }

    fun loadPlayerName(): String =
        prefs.getString(KEY_PLAYER_NAME, null)?.trim()?.ifEmpty { DEFAULT_PLAYER_NAME }
            ?: DEFAULT_PLAYER_NAME

    fun exportBundle(nowMillis: Long = System.currentTimeMillis()): PlayerDataBundle =
        PlayerDataBundle(
            version = PlayerDataBundle.CURRENT_VERSION,
            exportedAtMillis = nowMillis,
            stats = loadStats(),
            matchHistory = loadMatchHistory(),
            savedSetups = loadCustomSetups(),
            settings = loadSettings(),
            activeGame = loadActiveGame()
        )

    fun applyBundle(bundle: PlayerDataBundle) {
        val editor = prefs.edit()
        editor.putString(KEY_STATS, GameSerializer.serializeStats(bundle.stats))
        editor.putString(KEY_SETTINGS, GameSerializer.serializeSettings(bundle.settings))

        val trimmedHistory = bundle.matchHistory
            .sortedByDescending { it.finishedAtMillis }
            .take(PlayerDataBundle.MAX_MATCH_HISTORY)
        editor.putString(KEY_MATCH_HISTORY, GameSerializer.serializeMatchHistory(trimmedHistory))

        for (slot in 0 until MAX_SETUP_SLOTS) {
            editor.remove("$KEY_SETUP_PREFIX$slot")
        }
        for (setup in bundle.savedSetups) {
            if (setup.slot in 0 until MAX_SETUP_SLOTS) {
                editor.putString("$KEY_SETUP_PREFIX${setup.slot}", GameSerializer.serializeSavedSetup(setup))
            }
        }

        if (bundle.activeGame != null) {
            editor.putString(KEY_ACTIVE_GAME, GameSerializer.serializeGameState(bundle.activeGame))
        } else {
            editor.remove(KEY_ACTIVE_GAME)
        }
        editor.apply()
    }

    companion object {
        private const val PREFS_NAME = "junqi_offline_prefs"
        private const val KEY_ACTIVE_GAME = "active_game_v1"
        private const val KEY_SETTINGS = "settings_v1"
        private const val KEY_STATS = "stats_v1"
        private const val KEY_MATCH_HISTORY = "match_history_v1"
        private const val KEY_SETUP_PREFIX = "custom_setup_v1_"
        private const val KEY_LAST_AUTO_BACKUP = "last_auto_backup_v1"
        private const val KEY_LAST_MANUAL_BACKUP = "last_manual_backup_v1"
        private const val KEY_AUTO_BACKUP_URI = "auto_backup_uri_v1"
        private const val KEY_PLAYER_NAME = "player_name_v1"
        const val DEFAULT_PLAYER_NAME = "指挥官"
        const val MAX_SETUP_SLOTS = 3
    }
}
