package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.SizeThresholdMode
import com.example.model.VideoSortOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.videoPrefsDataStore by preferencesDataStore(name = "video_recovery_prefs")

class VideoPreferencesRepository(private val context: Context) {

    companion object {
        private val KEY_THRESHOLD_MODE = stringPreferencesKey("size_threshold_mode")
        private val KEY_SORT_OPTION = stringPreferencesKey("default_sort_option")
    }

    val thresholdModeFlow: Flow<SizeThresholdMode> = context.videoPrefsDataStore.data.map { prefs ->
        SizeThresholdMode.fromName(prefs[KEY_THRESHOLD_MODE])
    }

    val sortOptionFlow: Flow<VideoSortOption> = context.videoPrefsDataStore.data.map { prefs ->
        VideoSortOption.fromName(prefs[KEY_SORT_OPTION])
    }

    suspend fun setThresholdMode(mode: SizeThresholdMode) {
        context.videoPrefsDataStore.edit { prefs ->
            prefs[KEY_THRESHOLD_MODE] = mode.name
        }
    }

    suspend fun setSortOption(option: VideoSortOption) {
        context.videoPrefsDataStore.edit { prefs ->
            prefs[KEY_SORT_OPTION] = option.name
        }
    }
}
