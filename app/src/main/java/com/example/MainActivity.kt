package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ai.configureAppCheck
import com.example.presentation.ActiveSheet
import com.example.presentation.SightGuardViewModel
import com.example.presentation.camera.CameraPermissionScreen
import com.example.presentation.camera.LiveCameraScreen
import com.example.presentation.sheets.DiagnosticsHistorySheet
import com.example.presentation.sheets.GeminiCompanionSheet
import com.example.presentation.sheets.HelpTutorialSheet
import com.example.presentation.sheets.SettingsSheet
import com.example.ui.theme.SightGuardTheme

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
            val history by viewModel.recentHistory.collectAsStateWithLifecycle()
            val companionMessages by viewModel.companionMessages.collectAsStateWithLifecycle()
            val companionState by viewModel.companionState.collectAsStateWithLifecycle()
            val companionMode by viewModel.companionMode.collectAsStateWithLifecycle()
            val mapsSources by viewModel.mapsSources.collectAsStateWithLifecycle()
            val pendingAttachment by viewModel.pendingAttachmentPreview.collectAsStateWithLifecycle()

            var hasCameraPermission by remember {
                mutableStateOf(
                    ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                )
            }
            var permanentlyDenied by remember { mutableStateOf(false) }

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

            // Re-check permission if returning from Android system settings
            LaunchedEffect(Unit) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.CAMERA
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
                        onBindCamera = { owner, previewView ->
                            viewModel.bindCameraPreview(owner, previewView)
                        },
                        onToggleAssistance = { viewModel.toggleAssistance() },
                        onRepeatVoice = { viewModel.repeatLastAnnouncement() },
                        onToggleTorch = { viewModel.toggleTorch() },
                        onSwitchCamera = { owner, previewView ->
                            viewModel.toggleCameraLens(owner, previewView)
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
}
