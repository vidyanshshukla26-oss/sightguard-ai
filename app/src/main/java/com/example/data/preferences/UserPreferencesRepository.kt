package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AccessibilitySettings
import com.example.domain.model.AudioSettings
import com.example.domain.model.SafetySettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sightGuardDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sightguard_settings"
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val CRITICAL_METERS = floatPreferencesKey("critical_distance_meters")
        val HIGH_METERS = floatPreferencesKey("high_distance_meters")
        val MODERATE_METERS = floatPreferencesKey("moderate_distance_meters")
        val MIN_CONFIDENCE = floatPreferencesKey("min_confidence_threshold")
        val SENSITIVITY = floatPreferencesKey("sensitivity_multiplier")
        val TARGET_INFERENCE_FPS = intPreferencesKey("target_inference_fps")
        val AUTO_START = booleanPreferencesKey("auto_start_assistance")
        val HAPTIC_ALERTS = booleanPreferencesKey("haptic_alerts_enabled")
        val FINE_ZONES = booleanPreferencesKey("fine_directional_zones")
        val PREFER_FRONT_CAMERA = booleanPreferencesKey("prefer_front_camera")
        val SAVE_HISTORY = booleanPreferencesKey("save_detection_history")
        val USE_YOLO_WHEN_PRESENT = booleanPreferencesKey("use_yolo_when_present")
        val ENABLED_CATEGORIES = stringSetPreferencesKey("enabled_categories")

        val SPEECH_ENABLED = booleanPreferencesKey("speech_enabled")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_VOLUME = floatPreferencesKey("speech_volume")
        val SELECTED_VOICE = stringPreferencesKey("selected_voice_name")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        val ALERT_DEBOUNCE_MS = longPreferencesKey("alert_debounce_ms")
        val DUPLICATE_SUPPRESS_MS = longPreferencesKey("duplicate_suppression_ms")
        val CRITICAL_INTERRUPT = booleanPreferencesKey("critical_interrupt_enabled")
        val GEMINI_TTS_COMPANION = booleanPreferencesKey("use_gemini_tts_companion")

        val HIGH_CONTRAST_HUD = booleanPreferencesKey("high_contrast_hud")
        val LARGE_HUD_TEXT = booleanPreferencesKey("large_hud_text")
        val SIMPLIFIED_HUD = booleanPreferencesKey("simplified_hud")
        val VOICE_CONFIRMATIONS = booleanPreferencesKey("voice_confirmations")
    }

    val safetySettingsFlow: Flow<SafetySettings> = context.sightGuardDataStore.data.map { prefs ->
        SafetySettings(
            criticalDistanceMeters = prefs[Keys.CRITICAL_METERS] ?: 0.8f,
            highDistanceMeters = prefs[Keys.HIGH_METERS] ?: 1.5f,
            moderateDistanceMeters = prefs[Keys.MODERATE_METERS] ?: 2.5f,
            minConfidenceThreshold = prefs[Keys.MIN_CONFIDENCE] ?: 0.45f,
            sensitivityMultiplier = prefs[Keys.SENSITIVITY] ?: 1.0f,
            targetInferenceFps = prefs[Keys.TARGET_INFERENCE_FPS] ?: 12,
            autoStartAssistance = prefs[Keys.AUTO_START] ?: true,
            hapticAlertsEnabled = prefs[Keys.HAPTIC_ALERTS] ?: true,
            fineDirectionalZones = prefs[Keys.FINE_ZONES] ?: true,
            preferFrontCamera = prefs[Keys.PREFER_FRONT_CAMERA] ?: false,
            saveDetectionHistory = prefs[Keys.SAVE_HISTORY] ?: false,
            useCustomYoloModelWhenPresent = prefs[Keys.USE_YOLO_WHEN_PRESENT] ?: true,
            enabledCategories = prefs[Keys.ENABLED_CATEGORIES] ?: emptySet()
        )
    }

    val audioSettingsFlow: Flow<AudioSettings> = context.sightGuardDataStore.data.map { prefs ->
        AudioSettings(
            speechEnabled = prefs[Keys.SPEECH_ENABLED] ?: true,
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.05f,
            speechVolume = prefs[Keys.SPEECH_VOLUME] ?: 1.0f,
            selectedVoiceName = prefs[Keys.SELECTED_VOICE] ?: "",
            languageTag = prefs[Keys.LANGUAGE_TAG] ?: "en-US",
            alertDebounceMs = prefs[Keys.ALERT_DEBOUNCE_MS] ?: 2200L,
            duplicateSuppressionMs = prefs[Keys.DUPLICATE_SUPPRESS_MS] ?: 4500L,
            criticalInterruptEnabled = prefs[Keys.CRITICAL_INTERRUPT] ?: true,
            useGeminiTtsForCompanion = prefs[Keys.GEMINI_TTS_COMPANION] ?: false
        )
    }

    val accessibilitySettingsFlow: Flow<AccessibilitySettings> = context.sightGuardDataStore.data.map { prefs ->
        AccessibilitySettings(
            highContrastHud = prefs[Keys.HIGH_CONTRAST_HUD] ?: false,
            largeHudText = prefs[Keys.LARGE_HUD_TEXT] ?: false,
            simplifiedHud = prefs[Keys.SIMPLIFIED_HUD] ?: false,
            voiceConfirmations = prefs[Keys.VOICE_CONFIRMATIONS] ?: true
        )
    }

    suspend fun updateSafetySettings(transform: (SafetySettings) -> SafetySettings) {
        context.sightGuardDataStore.edit { prefs ->
            val current = SafetySettings(
                criticalDistanceMeters = prefs[Keys.CRITICAL_METERS] ?: 0.8f,
                highDistanceMeters = prefs[Keys.HIGH_METERS] ?: 1.5f,
                moderateDistanceMeters = prefs[Keys.MODERATE_METERS] ?: 2.5f,
                minConfidenceThreshold = prefs[Keys.MIN_CONFIDENCE] ?: 0.45f,
                sensitivityMultiplier = prefs[Keys.SENSITIVITY] ?: 1.0f,
                targetInferenceFps = prefs[Keys.TARGET_INFERENCE_FPS] ?: 12,
                autoStartAssistance = prefs[Keys.AUTO_START] ?: true,
                hapticAlertsEnabled = prefs[Keys.HAPTIC_ALERTS] ?: true,
                fineDirectionalZones = prefs[Keys.FINE_ZONES] ?: true,
                preferFrontCamera = prefs[Keys.PREFER_FRONT_CAMERA] ?: false,
                saveDetectionHistory = prefs[Keys.SAVE_HISTORY] ?: false,
                useCustomYoloModelWhenPresent = prefs[Keys.USE_YOLO_WHEN_PRESENT] ?: true,
                enabledCategories = prefs[Keys.ENABLED_CATEGORIES] ?: emptySet()
            )
            val next = transform(current)
            prefs[Keys.CRITICAL_METERS] = next.criticalDistanceMeters
            prefs[Keys.HIGH_METERS] = next.highDistanceMeters
            prefs[Keys.MODERATE_METERS] = next.moderateDistanceMeters
            prefs[Keys.MIN_CONFIDENCE] = next.minConfidenceThreshold
            prefs[Keys.SENSITIVITY] = next.sensitivityMultiplier
            prefs[Keys.TARGET_INFERENCE_FPS] = next.targetInferenceFps
            prefs[Keys.AUTO_START] = next.autoStartAssistance
            prefs[Keys.HAPTIC_ALERTS] = next.hapticAlertsEnabled
            prefs[Keys.FINE_ZONES] = next.fineDirectionalZones
            prefs[Keys.PREFER_FRONT_CAMERA] = next.preferFrontCamera
            prefs[Keys.SAVE_HISTORY] = next.saveDetectionHistory
            prefs[Keys.USE_YOLO_WHEN_PRESENT] = next.useCustomYoloModelWhenPresent
            prefs[Keys.ENABLED_CATEGORIES] = next.enabledCategories
        }
    }

    suspend fun updateAudioSettings(transform: (AudioSettings) -> AudioSettings) {
        context.sightGuardDataStore.edit { prefs ->
            val current = AudioSettings(
                speechEnabled = prefs[Keys.SPEECH_ENABLED] ?: true,
                speechRate = prefs[Keys.SPEECH_RATE] ?: 1.05f,
                speechVolume = prefs[Keys.SPEECH_VOLUME] ?: 1.0f,
                selectedVoiceName = prefs[Keys.SELECTED_VOICE] ?: "",
                languageTag = prefs[Keys.LANGUAGE_TAG] ?: "en-US",
                alertDebounceMs = prefs[Keys.ALERT_DEBOUNCE_MS] ?: 2200L,
                duplicateSuppressionMs = prefs[Keys.DUPLICATE_SUPPRESS_MS] ?: 4500L,
                criticalInterruptEnabled = prefs[Keys.CRITICAL_INTERRUPT] ?: true,
                useGeminiTtsForCompanion = prefs[Keys.GEMINI_TTS_COMPANION] ?: false
            )
            val next = transform(current)
            prefs[Keys.SPEECH_ENABLED] = next.speechEnabled
            prefs[Keys.SPEECH_RATE] = next.speechRate
            prefs[Keys.SPEECH_VOLUME] = next.speechVolume
            prefs[Keys.SELECTED_VOICE] = next.selectedVoiceName
            prefs[Keys.LANGUAGE_TAG] = next.languageTag
            prefs[Keys.ALERT_DEBOUNCE_MS] = next.alertDebounceMs
            prefs[Keys.DUPLICATE_SUPPRESS_MS] = next.duplicateSuppressionMs
            prefs[Keys.CRITICAL_INTERRUPT] = next.criticalInterruptEnabled
            prefs[Keys.GEMINI_TTS_COMPANION] = next.useGeminiTtsForCompanion
        }
    }

    suspend fun updateAccessibilitySettings(transform: (AccessibilitySettings) -> AccessibilitySettings) {
        context.sightGuardDataStore.edit { prefs ->
            val current = AccessibilitySettings(
                highContrastHud = prefs[Keys.HIGH_CONTRAST_HUD] ?: false,
                largeHudText = prefs[Keys.LARGE_HUD_TEXT] ?: false,
                simplifiedHud = prefs[Keys.SIMPLIFIED_HUD] ?: false,
                voiceConfirmations = prefs[Keys.VOICE_CONFIRMATIONS] ?: true
            )
            val next = transform(current)
            prefs[Keys.HIGH_CONTRAST_HUD] = next.highContrastHud
            prefs[Keys.LARGE_HUD_TEXT] = next.largeHudText
            prefs[Keys.SIMPLIFIED_HUD] = next.simplifiedHud
            prefs[Keys.VOICE_CONFIRMATIONS] = next.voiceConfirmations
        }
    }
}
