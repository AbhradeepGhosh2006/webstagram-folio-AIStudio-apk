package com.example.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.folioDataStore: DataStore<Preferences> by preferencesDataStore(name = "folio_prefs")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class FeedSortMode(val label: String) {
    FOR_YOU("For You"),
    LATEST("Latest"),
    UNREAD("Unread"),
    VIDEOS("Videos Only")
}

class PreferencesStore(private val context: Context) {

    private object Keys {
        val ACTIVE_FEED_ID = longPreferencesKey("active_feed_id") // -1L means Main Feed (All)
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val FEED_SORT_MODE = stringPreferencesKey("feed_sort_mode")
        val HAS_SEEN_SWITCHER_HINT = booleanPreferencesKey("has_seen_switcher_hint")
    }

    val activeFeedId: Flow<Long?> = context.folioDataStore.data.map { prefs ->
        val raw = prefs[Keys.ACTIVE_FEED_ID] ?: ALL_FEED_ID
        if (raw == ALL_FEED_ID) null else raw
    }

    val themeMode: Flow<ThemeMode> = context.folioDataStore.data.map { prefs ->
        val raw = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.SYSTEM)
    }

    val feedSortMode: Flow<FeedSortMode> = context.folioDataStore.data.map { prefs ->
        val raw = prefs[Keys.FEED_SORT_MODE] ?: FeedSortMode.FOR_YOU.name
        runCatching { FeedSortMode.valueOf(raw) }.getOrDefault(FeedSortMode.FOR_YOU)
    }

    val hasSeenSwitcherHint: Flow<Boolean> = context.folioDataStore.data.map { prefs ->
        prefs[Keys.HAS_SEEN_SWITCHER_HINT] ?: false
    }

    suspend fun setActiveFeedId(feedId: Long?) {
        context.folioDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_FEED_ID] = feedId ?: ALL_FEED_ID
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.folioDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setFeedSortMode(mode: FeedSortMode) {
        context.folioDataStore.edit { prefs ->
            prefs[Keys.FEED_SORT_MODE] = mode.name
        }
    }

    suspend fun markSwitcherHintSeen() {
        context.folioDataStore.edit { prefs ->
            prefs[Keys.HAS_SEEN_SWITCHER_HINT] = true
        }
    }

    companion object {
        const val ALL_FEED_ID = -1L
    }
}
