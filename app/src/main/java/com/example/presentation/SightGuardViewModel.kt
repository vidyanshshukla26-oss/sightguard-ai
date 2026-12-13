package com.example.presentation

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.example.ai.depth.ArCoreDepthEngine
import com.example.ai.depth.DepthAvailabilityStatus
import com.example.ai.detection.MlKitObjectDetectionEngine
import com.example.ai.detection.YoloLiteRtEngine
import com.example.ai.fusion.SensorFusionEngine
import com.example.ai.tracking.ObjectTracker
import com.example.core.audio.HapticFeedbackManager
import com.example.core.audio.ProximityBeepManager
import com.example.core.audio.SpeechAlertManager
import com.example.core.audio.SceneSummaryFormatter
import com.example.core.audio.TtsStatus
import com.example.core.audio.VoiceCommand
import com.example.core.audio.VoiceCommandManager
import com.example.core.audio.VoiceCommandStatus
import com.example.core.camera.CameraCaptureController
import com.example.core.camera.CameraPreviewHost
import com.example.core.diagnostics.DeviceDiagnosticsMonitor
import com.example.data.ai.GeminiCompanionRepository
import com.example.data.ai.LocationProvider
import com.example.data.ai.MapsAttributionSource
import com.example.data.local.DetectionEventEntity
import com.example.data.local.DetectionHistoryRepository
import com.example.data.local.SightGuardDatabase
import com.example.data.preferences.UserPreferencesRepository
import com.example.domain.model.AccessibilitySettings
import com.example.domain.model.AiResultState
import com.example.domain.model.AudioSettings
import com.example.domain.model.CompanionMessage
import com.example.domain.model.CompanionMode
import com.example.domain.model.DangerLevel
import com.example.domain.model.DepthSource
import com.example.domain.model.DiagnosticsSnapshot
import com.example.domain.model.FusedObstacle
import com.example.domain.model.SafetySettings
import com.example.safety.prioritization.HazardPrioritizationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class ActiveSheet {
    NONE,
    SETTINGS,
    DIAGNOSTICS,
    HELP,
    AI_COMPANION
}

data class LiveCameraUiState(
    val isAssistanceActive: Boolean = true,
    val isCameraBound: Boolean = false,
    val cameraError: String? = null,
    val isFrontCamera: Boolean = false,
    val isTorchEnabled: Boolean = false,
    val hasFlashUnit: Boolean = false,
    val detectedObstacles: List<FusedObstacle> = emptyList(),
    val primaryHazard: FusedObstacle? = null,
    val depthStatus: DepthAvailabilityStatus = DepthAvailabilityStatus(
        arCoreInstalledOrSupported = false,
        depthApiSupported = false,
        activeSource = DepthSource.UNAVAILABLE,
        statusText = "Checking depth hardware..."
    ),
    val activeSheet: ActiveSheet = ActiveSheet.NONE,
    val settingsTab: Int = 0 // 0 = Safety, 1 = Audio, 2 = Accessibility
)

class SightGuardViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = UserPreferencesRepository(application)
    private val historyRepo = DetectionHistoryRepository(
        SightGuardDatabase.getInstance(application).detectionEventDao()
    )

    private val mlKitEngine = MlKitObjectDetectionEngine()
    private val yoloSlotEngine = YoloLiteRtEngine(application)
    private val depthEngine = ArCoreDepthEngine(application)
    private val objectTracker = ObjectTracker()
    private val fusionEngine = SensorFusionEngine(depthEngine, objectTracker)
    private val hazardEngine = HazardPrioritizationEngine()

    private val speechManager = SpeechAlertManager(application)
    private val voiceCommandManager = VoiceCommandManager(application, ::handleVoiceCommand)
    private val proximityBeepManager = ProximityBeepManager()
    private val hapticManager = HapticFeedbackManager(application)
    private val diagnosticsMonitor = DeviceDiagnosticsMonitor(application)
    private val cameraController = CameraCaptureController(application)
    private val geminiRepo = GeminiCompanionRepository()
    private val locationProvider = LocationProvider(application)

    val safetySettings: StateFlow<SafetySettings> = prefsRepo.safetySettingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        SafetySettings()
    )

    val audioSettings: StateFlow<AudioSettings> = prefsRepo.audioSettingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        AudioSettings()
    )

    val accessibilitySettings: StateFlow<AccessibilitySettings> = prefsRepo.accessibilitySettingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        AccessibilitySettings()
    )

    val recentHistory: StateFlow<List<DetectionEventEntity>> = historyRepo.recentEvents.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val ttsStatus: StateFlow<TtsStatus> = speechManager.ttsStatus
    val isSpeaking: StateFlow<Boolean> = speechManager.isSpeaking
    val lastSpokenText: StateFlow<String> = speechManager.lastSpokenText
    val voiceCommandStatus: StateFlow<VoiceCommandStatus> = voiceCommandManager.status

    private val _uiState = MutableStateFlow(LiveCameraUiState())
    val uiState: StateFlow<LiveCameraUiState> = _uiState.asStateFlow()

    private val _diagnostics = MutableStateFlow(DiagnosticsSnapshot())
    val diagnostics: StateFlow<DiagnosticsSnapshot> = _diagnostics.asStateFlow()

    // Gemini Hybrid Companion State
    private val _companionMessages = MutableStateFlow<List<CompanionMessage>>(emptyList())
    val companionMessages: StateFlow<List<CompanionMessage>> = _companionMessages.asStateFlow()

    private val _companionState = MutableStateFlow<AiResultState>(AiResultState.Idle)
    val companionState: StateFlow<AiResultState> = _companionState.asStateFlow()

    private val _companionMode = MutableStateFlow(CompanionMode.STANDARD)
    val companionMode: StateFlow<CompanionMode> = _companionMode.asStateFlow()

    private val _mapsSources = MutableStateFlow<List<MapsAttributionSource>>(emptyList())
    val mapsSources: StateFlow<List<MapsAttributionSource>> = _mapsSources.asStateFlow()

    private val _pendingAttachmentPreview = MutableStateFlow<Bitmap?>(null)
    val pendingAttachmentPreview: StateFlow<Bitmap?> = _pendingAttachmentPreview.asStateFlow()

    private var lastHistoryLoggedAt = 0L
    private var companionJob: Job? = null

    init {
        initializeEngines()
        observeSettingsSync()
        startDiagnosticsTicker()
    }

    private fun initializeEngines() {
        viewModelScope.launch(Dispatchers.Default) {
            mlKitEngine.initialize()
            yoloSlotEngine.initialize()
            val depthAvailability = depthEngine.checkAvailability()
            _uiState.value = _uiState.value.copy(depthStatus = depthAvailability)
        }
    }

    private fun observeSettingsSync() {
        viewModelScope.launch {
            safetySettings.collect { settings ->
                val effectiveFps = diagnosticsMonitor.effectiveInferenceFps(settings.targetInferenceFps)
                cameraController.setTargetInferenceFps(effectiveFps)
                val initialActive = settings.autoStartAssistance
                if (!_uiState.value.isCameraBound) {
                    _uiState.value = _uiState.value.copy(
                        isAssistanceActive = initialActive,
                        isFrontCamera = settings.preferFrontCamera
                    )
                    cameraController.setAnalysisEnabled(initialActive)
                }
            }
        }
        viewModelScope.launch {
            audioSettings.collect { audio ->
                speechManager.applySettings(audio)
            }
        }
    }

    private fun startDiagnosticsTicker() {
        viewModelScope.launch {
            while (isActive) {
                val activeBackend = if (safetySettings.value.useCustomYoloModelWhenPresent && yoloSlotEngine.isReady) {
                    yoloSlotEngine.engineName
                } else {
                    mlKitEngine.engineName
                }
                val depthInfo = _uiState.value.depthStatus
                val snap = diagnosticsMonitor.snapshot(
                    detectionBackend = activeBackend,
                    customYoloModelStatus = yoloSlotEngine.statusDetail,
                    depthBackendStatus = depthInfo.statusText,
                    arCoreSupported = depthInfo.arCoreInstalledOrSupported
                )
                _diagnostics.value = snap

                val effectiveFps = diagnosticsMonitor.effectiveInferenceFps(safetySettings.value.targetInferenceFps)
                cameraController.setTargetInferenceFps(effectiveFps)
                delay(1000L)
            }
        }
    }

    fun bindCameraPreview(lifecycleOwner: LifecycleOwner, previewHost: CameraPreviewHost) {
        val front = _uiState.value.isFrontCamera
        cameraController.bindCamera(
            lifecycleOwner = lifecycleOwner,
            previewHost = previewHost,
            useFrontCamera = front,
            onCameraFrameTick = {
                diagnosticsMonitor.recordCameraFrame()
            },
            onFrameReadyForInference = { bitmap, rotation, timestampMs, depthFrame ->
                runPerceptionCycle(bitmap, rotation, timestampMs, depthFrame)
            },
            onCameraError = { errMsg ->
                proximityBeepManager.stop()
                depthEngine.clearLatestDepthFrame()
                objectTracker.reset()
                _uiState.value = _uiState.value.copy(
                    isCameraBound = false,
                    cameraError = errMsg,
                    detectedObstacles = emptyList(),
                    primaryHazard = null,
                    depthStatus = _uiState.value.depthStatus.copy(
                        activeSource = DepthSource.UNAVAILABLE,
                        statusText = "Live depth unavailable."
                    )
                )
                speechManager.speakConfirmation("Camera unavailable. $errMsg", audioSettings.value)
            },
            onBound = { hasFlash, depthSource, depthStatus ->
                _uiState.value = _uiState.value.copy(
                    isCameraBound = true,
                    cameraError = null,
                    hasFlashUnit = hasFlash,
                    isTorchEnabled = false,
                    depthStatus = _uiState.value.depthStatus.copy(
                        activeSource = depthSource,
                        statusText = depthStatus
                    )
                )
            }
        )
    }

    private suspend fun runPerceptionCycle(
        bitmap: Bitmap,
        rotationDegrees: Int,
        timestampMs: Long,
        depthFrame: com.example.domain.model.DepthMapFrame?
    ) = withContext(Dispatchers.Default) {
        if (!_uiState.value.isAssistanceActive) return@withContext
        val startNs = System.nanoTime()

        try {
            val currentSafety = safetySettings.value
            val activeEngine = if (currentSafety.useCustomYoloModelWhenPresent && yoloSlotEngine.isReady) {
                yoloSlotEngine
            } else {
                mlKitEngine
            }

            val detections = activeEngine.detect(
                bitmap = bitmap,
                rotationDegrees = rotationDegrees,
                timestampMs = timestampMs,
                confidenceThreshold = currentSafety.minConfidenceThreshold
            )

            if (depthFrame == null) {
                depthEngine.clearLatestDepthFrame()
            } else {
                depthEngine.updateLatestDepthFrame(depthFrame)
            }
            val fused = fusionEngine.fuseFrame(
                detections = detections,
                depthFrame = depthFrame,
                isFrontCamera = _uiState.value.isFrontCamera,
                timestampMs = timestampMs,
                settings = currentSafety
            )

            val prioritized = hazardEngine.evaluate(fused, currentSafety)

            _uiState.value = _uiState.value.copy(
                detectedObstacles = prioritized.obstacles,
                primaryHazard = prioritized.primaryHazard
            )

            val primary = prioritized.primaryHazard
            proximityBeepManager.update(primary)
            if (primary != null) {
                // Announce low-tier detections too. Without a depth sensor, the conservative
                // size-based fallback often classifies real obstacles as LOW; suppressing that
                // tier made the app appear silent even while detections were visible. The speech
                // manager debounces and deduplicates repeated alerts.
                speechManager.announceObstacle(
                    obstacle = primary,
                    useFineDirection = currentSafety.fineDirectionalZones,
                    settings = audioSettings.value
                )
                if (primary.dangerLevel != DangerLevel.LOW) {
                    hapticManager.triggerForDanger(primary.dangerLevel, currentSafety.hapticAlertsEnabled)
                }

                if (currentSafety.saveDetectionHistory && timestampMs - lastHistoryLoggedAt > 3000L) {
                    lastHistoryLoggedAt = timestampMs
                    historyRepo.logDetection(
                        category = primary.label,
                        direction = primary.fineZone.hudBadge,
                        distanceMeters = primary.distanceMeters,
                        dangerLevel = primary.dangerLevel.hudLabel
                    )
                }
            }

            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            diagnosticsMonitor.recordInferenceCycle(elapsedMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            proximityBeepManager.stop()
            Log.e(TAG, "Perception cycle error", e)
        }
    }

    fun toggleAssistance() {
        setAssistanceActive(!_uiState.value.isAssistanceActive)
    }

    private fun setAssistanceActive(active: Boolean) {
        if (_uiState.value.isAssistanceActive == active) return
        cameraController.setAnalysisEnabled(active)
        if (!active) {
            objectTracker.reset()
            speechManager.stopSpeaking()
            proximityBeepManager.stop()
            _uiState.value = _uiState.value.copy(
                isAssistanceActive = false,
                detectedObstacles = emptyList(),
                primaryHazard = null
            )
            if (accessibilitySettings.value.voiceConfirmations) {
                speechManager.speakConfirmation("Assistance paused.", audioSettings.value)
            }
        } else {
            _uiState.value = _uiState.value.copy(isAssistanceActive = true)
            if (accessibilitySettings.value.voiceConfirmations) {
                speechManager.speakConfirmation("Assistance active.", audioSettings.value)
            }
        }
        hapticManager.triggerActionConfirmation(safetySettings.value.hapticAlertsEnabled)
    }

    private fun handleVoiceCommand(command: VoiceCommand) {
        when (command) {
            VoiceCommand.PAUSE -> setAssistanceActive(false)
            VoiceCommand.RESUME -> setAssistanceActive(true)
            VoiceCommand.REPEAT -> repeatLastAnnouncement()
            VoiceCommand.SUMMARIZE_SCENE -> speechManager.speakConfirmation(
                SceneSummaryFormatter.format(
                    obstacles = _uiState.value.detectedObstacles,
                    useFineDirection = safetySettings.value.fineDirectionalZones
                ),
                audioSettings.value
            )
        }
    }

    fun startVoiceCommands() {
        voiceCommandManager.start()
    }

    fun stopVoiceCommands() {
        voiceCommandManager.stop()
    }

    fun reportVoiceCommandPermissionDenied() {
        voiceCommandManager.reportPermissionDenied()
    }

    fun repeatLastAnnouncement() {
        hapticManager.triggerActionConfirmation(safetySettings.value.hapticAlertsEnabled)
        speechManager.repeatLastOrSummary(
            primaryHazard = _uiState.value.primaryHazard,
            useFineDirection = safetySettings.value.fineDirectionalZones,
            settings = audioSettings.value
        )
    }

    fun toggleTorch() {
        val desired = !_uiState.value.isTorchEnabled
        if (cameraController.setTorchEnabled(desired)) {
            _uiState.value = _uiState.value.copy(isTorchEnabled = desired)
            hapticManager.triggerActionConfirmation(safetySettings.value.hapticAlertsEnabled)
            if (accessibilitySettings.value.voiceConfirmations) {
                speechManager.speakConfirmation(
                    if (desired) "Torch on." else "Torch off.",
                    audioSettings.value
                )
            }
        }
    }

    fun toggleCameraLens(lifecycleOwner: LifecycleOwner, previewHost: CameraPreviewHost) {
        val nextFront = !_uiState.value.isFrontCamera
        objectTracker.reset()
        _uiState.value = _uiState.value.copy(
            isFrontCamera = nextFront,
            isTorchEnabled = false,
            detectedObstacles = emptyList(),
            primaryHazard = null
        )
        bindCameraPreview(lifecycleOwner, previewHost)
        hapticManager.triggerActionConfirmation(safetySettings.value.hapticAlertsEnabled)
        if (accessibilitySettings.value.voiceConfirmations) {
            speechManager.speakConfirmation(
                if (nextFront) "Front camera active." else "Rear camera active.",
                audioSettings.value
            )
        }
    }

    fun openSheet(sheet: ActiveSheet, settingsTab: Int = _uiState.value.settingsTab) {
        _uiState.value = _uiState.value.copy(activeSheet = sheet, settingsTab = settingsTab)
        hapticManager.triggerActionConfirmation(safetySettings.value.hapticAlertsEnabled)
    }

    fun closeSheet() {
        _uiState.value = _uiState.value.copy(activeSheet = ActiveSheet.NONE)
    }

    fun selectSettingsTab(tab: Int) {
        _uiState.value = _uiState.value.copy(settingsTab = tab)
    }

    fun updateSafetySettings(transform: (SafetySettings) -> SafetySettings) {
        viewModelScope.launch { prefsRepo.updateSafetySettings(transform) }
    }

    fun updateAudioSettings(transform: (AudioSettings) -> AudioSettings) {
        viewModelScope.launch { prefsRepo.updateAudioSettings(transform) }
    }

    fun updateAccessibilitySettings(transform: (AccessibilitySettings) -> AccessibilitySettings) {
        viewModelScope.launch { prefsRepo.updateAccessibilitySettings(transform) }
    }

    fun clearDetectionHistory() {
        viewModelScope.launch {
            historyRepo.clearHistory()
            speechManager.speakConfirmation("Detection history cleared.", audioSettings.value)
        }
    }

    fun speakTutorialStep(text: String) {
        speechManager.speakConfirmation(text, audioSettings.value)
    }

    fun setCompanionMode(mode: CompanionMode) {
        _companionMode.value = mode
    }

    fun captureLiveFrameForCompanion() {
        val snap = cameraController.captureSingleSnapshotCopy()
        if (snap != null) {
            _pendingAttachmentPreview.value = snap
            hapticManager.triggerActionConfirmation(safetySettings.value.hapticAlertsEnabled)
        } else {
            _companionState.value = AiResultState.Error("Live camera frame is not ready yet.")
        }
    }

    fun attachPickedPhotoUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                @Suppress("DEPRECATION")
                MediaStore.Images.Media.getBitmap(getApplication<Application>().contentResolver, uri)
            }.onSuccess { bmp ->
                _pendingAttachmentPreview.value = bmp
            }.onFailure { err ->
                _companionState.value = AiResultState.Error(
                    "Unable to load selected photo: ${err.localizedMessage ?: "Unknown error"}"
                )
            }
        }
    }

    fun clearPendingAttachment() {
        _pendingAttachmentPreview.value = null
    }

    fun resetCompanionChat() {
        companionJob?.cancel()
        geminiRepo.resetConversations()
        _companionMessages.value = emptyList()
        _mapsSources.value = emptyList()
        _companionState.value = AiResultState.Idle
    }

    fun sendCompanionMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        val attachment = _pendingAttachmentPreview.value
        if (prompt.isBlank() && attachment == null) return

        val effectivePrompt = prompt.ifBlank {
            "Describe what is in this scene, identify any obstacles or hazards, and guide me safely."
        }
        val mode = _companionMode.value

        val userMsg = CompanionMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = effectivePrompt,
            mode = mode,
            hasImageAttachment = attachment != null
        )
        _companionMessages.value = _companionMessages.value + userMsg
        _pendingAttachmentPreview.value = null
        _mapsSources.value = emptyList()

        val localContext = _uiState.value.primaryHazard?.let { hazard ->
            val dist = hazard.distanceMeters?.let { String.format("%.1f meters", it) } ?: "distance unavailable"
            "Nearest local detection: ${hazard.label} ($dist, ${hazard.fineZone.spokenPhrase}, risk: ${hazard.dangerLevel.hudLabel})"
        }.orEmpty()

        companionJob?.cancel()
        companionJob = viewModelScope.launch {
            _companionState.value = AiResultState.Loading
            try {
                val coords = if (mode == CompanionMode.MAPS_GROUNDING) {
                    locationProvider.getCurrentCoordinates()
                } else {
                    null
                }

                var finalText = ""
                geminiRepo.sendChatStream(
                    userMessage = effectivePrompt,
                    mode = mode,
                    attachedImage = attachment,
                    coordinates = coords,
                    localObstacleContext = localContext
                ).collect { event ->
                    finalText = event.partialText
                    if (event.mapsSources.isNotEmpty()) {
                        _mapsSources.value = event.mapsSources
                    }
                    _companionState.value = if (event.isComplete) {
                        AiResultState.Success(event.partialText)
                    } else {
                        AiResultState.Streaming(event.partialText)
                    }
                }

                if (finalText.isNotBlank()) {
                    _companionMessages.value = _companionMessages.value + CompanionMessage(
                        id = UUID.randomUUID().toString(),
                        isUser = false,
                        text = finalText,
                        mode = mode
                    )
                    speakCompanionReply(finalText)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Companion request timed out", e)
                _companionState.value = AiResultState.Error(
                    "AI request timed out after 60 seconds. Local obstacle detection remains active."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Companion request failed", e)
                _companionState.value = AiResultState.Error(
                    e.localizedMessage ?: "Unable to reach Gemini AI. Check connectivity and App Check."
                )
            }
        }
    }

    fun speakCompanionReply(text: String) {
        if (!audioSettings.value.speechEnabled) return
        if (audioSettings.value.useGeminiTtsForCompanion && diagnosticsMonitor.isNetworkOnline()) {
            viewModelScope.launch {
                val ok = geminiRepo.speakWithGeminiTts(text)
                if (!ok) {
                    speechManager.speakConfirmation(text, audioSettings.value)
                }
            }
        } else {
            speechManager.speakConfirmation(text, audioSettings.value)
        }
    }

    fun hasLocationPermission(): Boolean = locationProvider.hasLocationPermission()

    override fun onCleared() {
        voiceCommandManager.stop()
        super.onCleared()
        cameraController.release()
        mlKitEngine.close()
        yoloSlotEngine.close()
        depthEngine.release()
        speechManager.shutdown()
        proximityBeepManager.shutdown()
    }

    companion object {
        private const val TAG = "SightGuardViewModel"
    }
}
