package com.example.jarvis.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "jarvis_preferences")

data class UserSettings(
    val voiceResponseEnabled: Boolean = true,
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val storeConversationHistory: Boolean = true,
    val preferOfflineSpeech: Boolean = true,
    val userName: String = "Sir",
    val aiGenerativeModelEnabled: Boolean = false
)

interface IUserPreferencesRepository {
    val userSettingsFlow: Flow<UserSettings>
    suspend fun setVoiceResponseEnabled(enabled: Boolean)
    suspend fun setSpeechRate(rate: Float)
    suspend fun setSpeechPitch(pitch: Float)
    suspend fun setStoreConversationHistory(enabled: Boolean)
    suspend fun setPreferOfflineSpeech(enabled: Boolean)
    suspend fun setUserName(name: String)
    suspend fun setAiGenerativeModelEnabled(enabled: Boolean)
}

open class UserPreferencesRepository(private val context: Context) : IUserPreferencesRepository {

    private object PreferencesKeys {
        val KEY_VOICE_ENABLED = booleanPreferencesKey("voice_response_enabled")
        val KEY_SPEECH_RATE = floatPreferencesKey("speech_rate")
        val KEY_SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val KEY_STORE_HISTORY = booleanPreferencesKey("store_conversation_history")
        val KEY_PREFER_OFFLINE = booleanPreferencesKey("prefer_offline_speech")
        val KEY_USER_NAME = stringPreferencesKey("user_name")
        val KEY_AI_GENERATIVE = booleanPreferencesKey("ai_generative_enabled")
    }

    override val userSettingsFlow: Flow<UserSettings> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            UserSettings(
                voiceResponseEnabled = preferences[PreferencesKeys.KEY_VOICE_ENABLED] ?: true,
                speechRate = preferences[PreferencesKeys.KEY_SPEECH_RATE] ?: 1.0f,
                speechPitch = preferences[PreferencesKeys.KEY_SPEECH_PITCH] ?: 1.0f,
                storeConversationHistory = preferences[PreferencesKeys.KEY_STORE_HISTORY] ?: true,
                preferOfflineSpeech = preferences[PreferencesKeys.KEY_PREFER_OFFLINE] ?: true,
                userName = preferences[PreferencesKeys.KEY_USER_NAME] ?: "Sir",
                aiGenerativeModelEnabled = preferences[PreferencesKeys.KEY_AI_GENERATIVE] ?: false
            )
        }

    override suspend fun setVoiceResponseEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_VOICE_ENABLED] = enabled
        }
    }

    override suspend fun setSpeechRate(rate: Float) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_SPEECH_RATE] = rate
        }
    }

    override suspend fun setSpeechPitch(pitch: Float) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_SPEECH_PITCH] = pitch
        }
    }

    override suspend fun setStoreConversationHistory(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_STORE_HISTORY] = enabled
        }
    }

    override suspend fun setPreferOfflineSpeech(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_PREFER_OFFLINE] = enabled
        }
    }

    override suspend fun setUserName(name: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_USER_NAME] = name
        }
    }

    override suspend fun setAiGenerativeModelEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_AI_GENERATIVE] = enabled
        }
    }
}
