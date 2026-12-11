package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ai.configureAppCheck
import com.example.data.local.DetectionEventEntity
import com.example.data.local.DetectionHistoryCsv
import com.example.presentation.ActiveSheet
import com.example.presentation.SightGuardViewModel
import com.example.core.camera.CameraPreviewHost
import com.example.presentation.camera.CameraPermissionScreen
import com.example.presentation.camera.LiveCameraScreen
import com.example.presentation.sheets.DiagnosticsHistorySheet
import com.example.presentation.sheets.GeminiCompanionSheet
import com.example.presentation.sheets.HelpTutorialSheet
import com.example.presentation.sheets.SettingsSheet
import com.example.ui.theme.SightGuardTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check synchronously with launch intent before UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            val viewModel: SightGuardViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val safety by viewModel.safetySettings.collectAsStateWithLifecycle()
            val audio by viewModel.audioSettings.collectAsStateWithLifecycle()
            val accessibility by viewModel.accessibilitySettings.collectAsStateWithLifecycle()
            val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
            val ttsStatus by viewModel.ttsStatus.collectAsStateWithLifecycle()
            val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
            val lastSpokenText by viewModel.lastSpokenText.collectAsStateWithLifecycle()
            val voiceCommandStatus by viewModel.voiceCommandStatus.collectAsStateWithLifecycle()
            val history by viewModel.recentHistory.collectAsStateWithLifecycle()
            val companionMessages by viewModel.companionMessages.collectAsStateWithLifecycle()
            val companionState by viewModel.companionState.collectAsStateWithLifecycle()
            val companionMode by viewModel.companionMode.collectAsStateWithLifecycle()
            val mapsSources by viewModel.mapsSources.collectAsStateWithLifecycle()
            val pendingAttachment by viewModel.pendingAttachmentPreview.collectAsStateWithLifecycle()

            val historyExportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("text/csv")
            ) { uri ->
                if (uri != null) saveDetectionHistory(uri, history)
            }

            var hasCameraPermission by remember {
                mutableStateOf(
                    ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                )
            }
            var permanentlyDenied by remember { mutableStateOf(false) }
            var hasMicrophonePermission by remember {
                mutableStateOf(
                    ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                )
            }

            val cameraPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                hasCameraPermission = granted
                if (!granted) {
                    permanentlyDenied = !ActivityCompat.shouldShowRequestPermissionRationale(
                        this@MainActivity,
                        Manifest.permission.CAMERA
                    )
                }
            }

            val microphonePermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                hasMicrophonePermission = granted
                if (granted) {
                    viewModel.startVoiceCommands()
                } else {
                    viewModel.reportVoiceCommandPermissionDenied()
                }
            }

            // Re-check permission if returning from Android system settings
            LaunchedEffect(Unit) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                hasMicrophonePermission = ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            }

            SightGuardTheme(
                highContrast = accessibility.highContrastHud,
                largeText = accessibility.largeHudText
            ) {
                if (!hasCameraPermission) {
                    CameraPermissionScreen(
                        permanentlyDenied = permanentlyDenied,
                        onRequestCameraPermission = {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        onOpenDeviceSettings = {
                            val settingsIntent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", packageName, null)
                            )
                            startActivity(settingsIntent)
                        }
                    )
                } else {
                    LiveCameraScreen(
                        uiState = uiState,
                        diagnostics = diagnostics,
                        accessibility = accessibility,
                        isSpeaking = isSpeaking,
                        lastSpokenText = lastSpokenText,
                        voiceCommandStatus = voiceCommandStatus,
                        onBindCamera = { owner, previewHost ->
                            viewModel.bindCameraPreview(owner, previewHost)
                        },
                        onToggleAssistance = { viewModel.toggleAssistance() },
                        onRepeatVoice = { viewModel.repeatLastAnnouncement() },
                        onToggleVoiceCommands = {
                            if (voiceCommandStatus.isListening) {
                                viewModel.stopVoiceCommands()
                            } else if (hasMicrophonePermission) {
                                viewModel.startVoiceCommands()
                            } else {
                                microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onStopVoiceCommands = { viewModel.stopVoiceCommands() },
                        onToggleTorch = { viewModel.toggleTorch() },
                        onSwitchCamera = { owner, previewHost ->
                            viewModel.toggleCameraLens(owner, previewHost)
                        },
                        onOpenSheet = { sheet -> viewModel.openSheet(sheet) }
                    )

                    when (uiState.activeSheet) {
                        ActiveSheet.SETTINGS -> SettingsSheet(
                            selectedTab = uiState.settingsTab,
                            onSelectTab = { viewModel.selectSettingsTab(it) },
                            safety = safety,
                            audio = audio,
                            accessibility = accessibility,
                            ttsStatus = ttsStatus,
                            depthStatus = uiState.depthStatus,
                            diagnostics = diagnostics,
                            onUpdateSafety = { viewModel.updateSafetySettings(it) },
                            onUpdateAudio = { viewModel.updateAudioSettings(it) },
                            onUpdateAccessibility = { viewModel.updateAccessibilitySettings(it) },
                            onDismiss = { viewModel.closeSheet() }
                        )

                        ActiveSheet.DIAGNOSTICS -> DiagnosticsHistorySheet(
                            diagnostics = diagnostics,
                            ttsStatus = ttsStatus,
                            safety = safety,
                            history = history,
                            onToggleSaveHistory = { enabled ->
                                viewModel.updateSafetySettings { it.copy(saveDetectionHistory = enabled) }
                            },
                            onClearHistory = { viewModel.clearDetectionHistory() },
                            onExportHistory = {
                                historyExportLauncher.launch("sightguard-detection-history.csv")
                            },
                            onDismiss = { viewModel.closeSheet() }
                        )

                        ActiveSheet.HELP -> HelpTutorialSheet(
                            onSpeakTutorial = { viewModel.speakTutorialStep(it) },
                            onDismiss = { viewModel.closeSheet() }
                        )

                        ActiveSheet.AI_COMPANION -> GeminiCompanionSheet(
                            isOnline = diagnostics.isOnline,
                            mode = companionMode,
                            messages = companionMessages,
                            aiState = companionState,
                            mapsSources = mapsSources,
                            pendingImage = pendingAttachment,
                            hasLocationPermission = viewModel.hasLocationPermission(),
                            onSelectMode = { viewModel.setCompanionMode(it) },
                            onCaptureLiveFrame = { viewModel.captureLiveFrameForCompanion() },
                            onPickPhoto = { viewModel.attachPickedPhotoUri(it) },
                            onClearAttachment = { viewModel.clearPendingAttachment() },
                            onSendMessage = { viewModel.sendCompanionMessage(it) },
                            onSpeakMessage = { viewModel.speakCompanionReply(it) },
                            onResetChat = { viewModel.resetCompanionChat() },
                            onDismiss = { viewModel.closeSheet() }
                        )

                        ActiveSheet.NONE -> Unit
                    }
                }
            }
        }
    }

    private fun saveDetectionHistory(uri: Uri, history: List<DetectionEventEntity>) {
        if (history.isEmpty()) return

        val csv = DetectionHistoryCsv.encode(history)
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val output = contentResolver.openOutputStream(uri)
                        ?: throw IOException("Unable to open selected export destination.")
                    output.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                }
                Toast.makeText(this@MainActivity, "Detection history exported.", Toast.LENGTH_SHORT).show()
            } catch (error: IOException) {
                Log.e(TAG, "Failed to export detection history.", error)
                Toast.makeText(this@MainActivity, "Could not export detection history.", Toast.LENGTH_LONG).show()
            } catch (error: SecurityException) {
                Log.e(TAG, "Export destination permission was denied.", error)
                Toast.makeText(this@MainActivity, "Could not access the selected export location.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private companion object {
        const val TAG = "MainActivity"
    }
}
