package com.example.core.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.domain.model.AudioSettings
import com.example.domain.model.DangerLevel
import com.example.domain.model.FusedObstacle
import com.example.domain.model.MotionTrend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.PriorityQueue
import java.util.UUID
import kotlin.math.roundToInt

enum class SpeechPriority(val rank: Int) {
    CRITICAL(4),
    HIGH(3),
    CONFIRMATION(2),
    MODERATE(2),
    LOW(1)
}

data class SpeechAlertRequest(
    val id: String = UUID.randomUUID().toString(),
    val message: String,
    val signature: String,
    val priority: SpeechPriority,
    val timestampMs: Long = System.currentTimeMillis()
)

data class TtsStatus(
    val isInitialized: Boolean = false,
    val isAvailable: Boolean = true,
    val offlineVoiceCount: Int = 0,
    val availableVoices: List<String> = emptyList(),
    val activeVoiceName: String = "",
    val statusDetail: String = "Initializing speech engine..."
)

/**
 * Pure priority & debounce scheduler separated from Android [TextToSpeech] so unit tests
 * can deterministically validate priority preemption, duplicate suppression, and stale expiry.
 */
class SpeechPriorityScheduler(
    private val maxQueueAgeMs: Long = 2500L
) {
    private val queue = PriorityQueue<SpeechAlertRequest>(
        compareByDescending<SpeechAlertRequest> { it.priority.rank }
            .thenByDescending { it.timestampMs }
    )

    private val lastSignatureSpokenAt = mutableMapOf<String, Long>()
    private var lastAlertSpokenAt: Long? = null
    private var currentlySpeakingPriority: SpeechPriority? = null

    enum class DispatchAction {
        INTERRUPT_AND_SPEAK_NOW,
        ENQUEUE,
        SUPPRESS
    }

    @Synchronized
    fun evaluateIncoming(
        request: SpeechAlertRequest,
        settings: AudioSettings,
        isSpeakingNow: Boolean,
        nowMs: Long = request.timestampMs
    ): DispatchAction {
        if (!settings.speechEnabled || request.message.isBlank()) {
            return DispatchAction.SUPPRESS
        }

        // Confirmations always speak immediately unless a critical warning is active
        if (request.priority == SpeechPriority.CONFIRMATION) {
            return if (isSpeakingNow && currentlySpeakingPriority == SpeechPriority.CRITICAL) {
                DispatchAction.SUPPRESS
            } else {
                DispatchAction.INTERRUPT_AND_SPEAK_NOW
            }
        }

        val lastSameSig = lastSignatureSpokenAt[request.signature]
        val suppressionWindow = when (request.priority) {
            SpeechPriority.CRITICAL -> minOf(settings.duplicateSuppressionMs, 1600L)
            else -> settings.duplicateSuppressionMs
        }
        if (lastSameSig != null && nowMs - lastSameSig < suppressionWindow) {
            return DispatchAction.SUPPRESS
        }

        val requiredDebounce = when (request.priority) {
            SpeechPriority.CRITICAL -> 0L
            SpeechPriority.HIGH -> settings.alertDebounceMs
            SpeechPriority.MODERATE -> (settings.alertDebounceMs * 1.4f).toLong()
            SpeechPriority.LOW -> (settings.alertDebounceMs * 2.0f).toLong()
            SpeechPriority.CONFIRMATION -> 0L
        }

        val lastAny = lastAlertSpokenAt
        if (request.priority != SpeechPriority.CRITICAL && lastAny != null && nowMs - lastAny < requiredDebounce) {
            return DispatchAction.SUPPRESS
        }

        // Critical interruption preempts lower-priority speech and purges obsolete queued warnings
        if (request.priority == SpeechPriority.CRITICAL && settings.criticalInterruptEnabled) {
            if (!isSpeakingNow || currentlySpeakingPriority != SpeechPriority.CRITICAL) {
                queue.clear()
                return DispatchAction.INTERRUPT_AND_SPEAK_NOW
            }
        }

        if (!isSpeakingNow) {
            return DispatchAction.INTERRUPT_AND_SPEAK_NOW
        }

        // Keep only the freshest higher-priority pending alert so obsolete warnings never pile up
        queue.removeAll { it.priority.rank <= request.priority.rank || (nowMs - it.timestampMs > maxQueueAgeMs) }
        queue.offer(request)
        return DispatchAction.ENQUEUE
    }

    @Synchronized
    fun markStarted(request: SpeechAlertRequest, nowMs: Long = System.currentTimeMillis()) {
        currentlySpeakingPriority = request.priority
        if (request.priority != SpeechPriority.CONFIRMATION) {
            lastSignatureSpokenAt[request.signature] = nowMs
            lastAlertSpokenAt = nowMs
        }
    }

    @Synchronized
    fun pollNextValid(nowMs: Long = System.currentTimeMillis()): SpeechAlertRequest? {
        currentlySpeakingPriority = null
        while (queue.isNotEmpty()) {
            val next = queue.poll() ?: break
            if (nowMs - next.timestampMs <= maxQueueAgeMs) {
                return next
            }
        }
        return null
    }

    @Synchronized
    fun clearAll() {
        queue.clear()
        currentlySpeakingPriority = null
    }
}

/**
 * Offline-first Android [TextToSpeech] alert engine with priority interruption,
 * debounce, offline voice selection, and spoken message composition.
 */
class SpeechAlertManager(context: Context) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private val scheduler = SpeechPriorityScheduler()

    private val _ttsStatus = MutableStateFlow(TtsStatus())
    val ttsStatus: StateFlow<TtsStatus> = _ttsStatus.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _lastSpokenText = MutableStateFlow("")
    val lastSpokenText: StateFlow<String> = _lastSpokenText.asStateFlow()

    private var currentSettings = AudioSettings()
    private var availableVoiceObjects: List<Voice> = emptyList()

    init {
        runCatching {
            tts = TextToSpeech(appContext, this)
        }.onFailure { err ->
            _ttsStatus.value = TtsStatus(
                isInitialized = false,
                isAvailable = false,
                statusDetail = "TTS unavailable: ${err.localizedMessage ?: "Init failed"}"
            )
        }
    }

    override fun onInit(status: Int) {
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) {
            _ttsStatus.value = TtsStatus(
                isInitialized = false,
                isAvailable = false,
                statusDetail = "Android TTS engine unavailable (code $status)"
            )
            return
        }

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _isSpeaking.value = true
            }

            override fun onDone(utteranceId: String?) {
                _isSpeaking.value = false
                val next = scheduler.pollNextValid()
                if (next != null) {
                    speakNow(next)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _isSpeaking.value = false
                scheduler.pollNextValid()?.let { speakNow(it) }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _isSpeaking.value = false
                scheduler.pollNextValid()?.let { speakNow(it) }
            }
        })

        applySettings(currentSettings)
    }

    fun applySettings(settings: AudioSettings) {
        currentSettings = settings
        val engine = tts ?: return

        val locale = Locale.forLanguageTag(settings.languageTag.ifBlank { "en-US" })
        val langResult = engine.setLanguage(locale)
        engine.setSpeechRate(settings.speechRate.coerceIn(0.6f, 2.0f))

        val voices = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        val localeVoices = voices.filter { v ->
            v.locale.language.equals(locale.language, ignoreCase = true)
        }.ifEmpty { voices }

        val offlineVoices = localeVoices.filter { !it.isNetworkConnectionRequired }
        availableVoiceObjects = (offlineVoices + localeVoices).distinctBy { it.name }

        val chosenVoice = if (settings.selectedVoiceName.isNotBlank()) {
            availableVoiceObjects.firstOrNull { it.name == settings.selectedVoiceName }
        } else {
            offlineVoices.firstOrNull() ?: availableVoiceObjects.firstOrNull()
        }
        chosenVoice?.let { runCatching { engine.voice = it } }

        val langUnavailable = langResult == TextToSpeech.LANG_MISSING_DATA ||
            langResult == TextToSpeech.LANG_NOT_SUPPORTED

        _ttsStatus.value = TtsStatus(
            isInitialized = true,
            isAvailable = !langUnavailable,
            offlineVoiceCount = offlineVoices.size,
            availableVoices = availableVoiceObjects.map { it.name }.take(12),
            activeVoiceName = chosenVoice?.name.orEmpty(),
            statusDetail = when {
                langUnavailable -> "Selected language offline voice unavailable"
                offlineVoices.isNotEmpty() -> "Offline TTS Ready (${offlineVoices.size} local voices)"
                else -> "TTS Ready (System default voice)"
            }
        )
    }

    fun announceObstacle(
        obstacle: FusedObstacle,
        useFineDirection: Boolean,
        settings: AudioSettings
    ) {
        currentSettings = settings
        val message = formatObstacleAnnouncement(obstacle, useFineDirection)
        val priority = when (obstacle.dangerLevel) {
            DangerLevel.CRITICAL -> SpeechPriority.CRITICAL
            DangerLevel.HIGH -> SpeechPriority.HIGH
            DangerLevel.MODERATE -> SpeechPriority.MODERATE
            DangerLevel.LOW -> SpeechPriority.LOW
        }
        val signature = "${obstacle.label.lowercase()}_${obstacle.direction.name}_${obstacle.dangerLevel.name}"
        val request = SpeechAlertRequest(
            message = message,
            signature = signature,
            priority = priority
        )
        submitRequest(request)
    }

    fun speakConfirmation(message: String, settings: AudioSettings) {
        currentSettings = settings
        submitRequest(
            SpeechAlertRequest(
                message = message,
                signature = "confirm_${message.hashCode()}",
                priority = SpeechPriority.CONFIRMATION
            )
        )
    }

    fun repeatLastOrSummary(primaryHazard: FusedObstacle?, useFineDirection: Boolean, settings: AudioSettings) {
        currentSettings = settings
        val text = if (primaryHazard != null) {
            formatObstacleAnnouncement(primaryHazard, useFineDirection)
        } else {
            _lastSpokenText.value.ifBlank { "Path appears clear ahead." }
        }
        submitRequest(
            SpeechAlertRequest(
                message = text,
                signature = "repeat_${System.currentTimeMillis()}",
                priority = SpeechPriority.CONFIRMATION
            )
        )
    }

    fun stopSpeaking() {
        scheduler.clearAll()
        runCatching { tts?.stop() }
        _isSpeaking.value = false
    }

    fun shutdown() {
        scheduler.clearAll()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }

    private fun submitRequest(request: SpeechAlertRequest) {
        val action = scheduler.evaluateIncoming(
            request = request,
            settings = currentSettings,
            isSpeakingNow = _isSpeaking.value
        )
        if (action == SpeechPriorityScheduler.DispatchAction.INTERRUPT_AND_SPEAK_NOW) {
            speakNow(request)
        }
    }

    private fun speakNow(request: SpeechAlertRequest) {
        val engine = tts ?: return
        if (!_ttsStatus.value.isInitialized) return
        scheduler.markStarted(request)
        _lastSpokenText.value = request.message
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentSettings.speechVolume.coerceIn(0f, 1f))
        }
        runCatching {
            engine.speak(request.message, TextToSpeech.QUEUE_FLUSH, params, request.id)
        }
    }

    companion object {
        fun formatObstacleAnnouncement(
            obstacle: FusedObstacle,
            useFineDirection: Boolean
        ): String {
            val dirPhrase = if (useFineDirection) {
                obstacle.fineZone.spokenPhrase
            } else {
                obstacle.direction.spokenLabel
            }

            val distancePart = if (obstacle.isDistanceReliable && obstacle.distanceMeters != null) {
                val rounded = ((obstacle.distanceMeters * 10f).roundToInt() / 10f)
                "$rounded meters"
            } else {
                null
            }

            if (obstacle.dangerLevel == DangerLevel.CRITICAL) {
                return if (distancePart != null) {
                    "Warning! ${obstacle.label} very close, $distancePart, $dirPhrase."
                } else {
                    "Warning! ${obstacle.label} very close $dirPhrase."
                }
            }

            if (obstacle.motionTrend == MotionTrend.APPROACHING) {
                return if (distancePart != null) {
                    "${obstacle.label} approaching, $distancePart, $dirPhrase."
                } else {
                    "${obstacle.label} approaching $dirPhrase."
                }
            }

            return if (distancePart != null) {
                "${obstacle.label}, $distancePart, $dirPhrase."
            } else {
                "${obstacle.label} detected $dirPhrase. Distance unavailable."
            }
        }
    }
}
