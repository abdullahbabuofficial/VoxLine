package com.voxline.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.voxline.app.data.model.LocalOperatorDraft
import com.voxline.app.data.model.RadioSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.voxLineDataStore: DataStore<Preferences> by preferencesDataStore(name = "voxline_prefs")

class UserPreferencesRepository(context: Context) {
  private val appContext = context.applicationContext

  private object Keys {
    val SFX_ENABLED = booleanPreferencesKey("sfx_enabled")
    val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
    val OUTPUT_VOLUME = floatPreferencesKey("output_volume")
    val IS_MUTED = booleanPreferencesKey("is_muted")
    val MIC_MONITOR = booleanPreferencesKey("mic_monitor")

    fun callSignKey(uid: String) = stringPreferencesKey("call_sign_$uid")
    fun photoKey(uid: String) = stringPreferencesKey("photo_b64_$uid")
    fun onboardedKey(uid: String) = booleanPreferencesKey("onboarded_$uid")
  }

  val radioSettings: Flow<RadioSettings> =
    appContext.voxLineDataStore.data.map { prefs ->
      RadioSettings(
        sfxEnabled = prefs[Keys.SFX_ENABLED] ?: true,
        hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
        outputVolume = (prefs[Keys.OUTPUT_VOLUME] ?: 0.85f).coerceIn(0f, 1f),
        isMuted = prefs[Keys.IS_MUTED] ?: false,
        micMonitorEnabled = prefs[Keys.MIC_MONITOR] ?: false,
      )
    }

  fun observeOperatorDraft(uid: String): Flow<LocalOperatorDraft> =
    appContext.voxLineDataStore.data.map { prefs ->
      LocalOperatorDraft(
        callSign = prefs[Keys.callSignKey(uid)] ?: "",
        photoBase64 = prefs[Keys.photoKey(uid)] ?: "",
        isOnboarded = prefs[Keys.onboardedKey(uid)] ?: false,
      )
    }

  suspend fun saveOperatorDraft(uid: String, callSign: String, photoBase64: String, onboarded: Boolean) {
    appContext.voxLineDataStore.edit { prefs ->
      prefs[Keys.callSignKey(uid)] = callSign
      prefs[Keys.photoKey(uid)] = photoBase64
      prefs[Keys.onboardedKey(uid)] = onboarded
    }
  }

  suspend fun setSfxEnabled(enabled: Boolean) {
    appContext.voxLineDataStore.edit { it[Keys.SFX_ENABLED] = enabled }
  }

  suspend fun setHapticsEnabled(enabled: Boolean) {
    appContext.voxLineDataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
  }

  suspend fun setOutputVolume(volume: Float) {
    appContext.voxLineDataStore.edit { it[Keys.OUTPUT_VOLUME] = volume.coerceIn(0f, 1f) }
  }

  suspend fun setMuted(muted: Boolean) {
    appContext.voxLineDataStore.edit { it[Keys.IS_MUTED] = muted }
  }

  suspend fun setMicMonitorEnabled(enabled: Boolean) {
    appContext.voxLineDataStore.edit { it[Keys.MIC_MONITOR] = enabled }
  }
}
