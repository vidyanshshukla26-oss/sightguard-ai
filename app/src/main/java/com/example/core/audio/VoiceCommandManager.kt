package com.example.core.audio

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class VoiceCommandStatus(
    val isListening: Boolean = false,
    val message: String = "Voice commands are off."
)

class VoiceCommandManager(
    context: Context,
    private val onCommand: (VoiceCommand) -> Unit
) {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var shouldListen = false

    private val _status = MutableStateFlow(VoiceCommandStatus())
    val status: StateFlow<VoiceCommandStatus> = _status.asStateFlow()

    private val restartListening = Runnable { startRecognitionRequest() }

    fun start() {
        if (shouldListen) return

        if (appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _status.value = VoiceCommandStatus(
                message = "Microphone permission is required for voice commands."
            )
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            _status.value = VoiceCommandStatus(
                message = "Private voice commands require Android 12 or later."
            )
            return
        }
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)) {
            _status.value = VoiceCommandStatus(
                message = "On-device speech recognition is unavailable on this device."
            )
            return
        }

        recognizer = try {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
        } catch (error: IllegalStateException) {
            _status.value = VoiceCommandStatus(
                message = "Could not start on-device speech recognition: ${error.message ?: "service unavailable"}"
            )
            return
        }
        recognizer?.setRecognitionListener(createRecognitionListener())
        shouldListen = true
        _status.value = VoiceCommandStatus(
            isListening = true,
            message = "Listening on this device. Say pause, resume, repeat, or summarize scene."
        )
        startRecognitionRequest()
    }

    fun stop() {
        if (!shouldListen && recognizer == null) {
            _status.value = VoiceCommandStatus()
            return
        }
        shouldListen = false
        handler.removeCallbacks(restartListening)
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        _status.value = VoiceCommandStatus()
    }

    fun reportPermissionDenied() {
        stop()
        _status.value = VoiceCommandStatus(
            message = "Microphone permission was denied. Allow it to use voice commands."
        )
    }

    private fun startRecognitionRequest() {
        if (!shouldListen) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        try {
            recognizer?.startListening(intent)
        } catch (error: IllegalStateException) {
            stop()
            _status.value = VoiceCommandStatus(
                message = "Voice recognition stopped: ${error.message ?: "service unavailable"}"
            )
        }
    }

    private fun createRecognitionListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: android.os.Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit

        override fun onError(error: Int) {
            if (!shouldListen) return
            if (error == SpeechRecognizer.ERROR_NO_MATCH ||
                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
            ) {
                scheduleRecognitionRestart()
            } else {
                shouldListen = false
                recognizer?.destroy()
                recognizer = null
                _status.value = VoiceCommandStatus(
                    message = "Voice recognition stopped (error $error). Tap the mic to retry."
                )
            }
        }

        override fun onResults(results: android.os.Bundle?) {
            if (!shouldListen) return
            val transcript = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
            val command = VoiceCommandParser.parse(transcript)
            if (command == null) {
                _status.value = VoiceCommandStatus(
                    isListening = true,
                    message = "No supported command heard. Listening for pause, resume, repeat, or summarize scene."
                )
            } else {
                _status.value = VoiceCommandStatus(
                    isListening = true,
                    message = "Command recognized: ${command.name.lowercase(Locale.ROOT)}."
                )
                onCommand(command)
            }
            scheduleRecognitionRestart()
        }

        override fun onPartialResults(partialResults: android.os.Bundle?) = Unit
        override fun onEvent(eventType: Int, params: android.os.Bundle?) = Unit
    }

    private fun scheduleRecognitionRestart() {
        handler.removeCallbacks(restartListening)
        handler.postDelayed(restartListening, RESTART_DELAY_MS)
    }

    companion object {
        private const val RESTART_DELAY_MS = 500L
    }
}
