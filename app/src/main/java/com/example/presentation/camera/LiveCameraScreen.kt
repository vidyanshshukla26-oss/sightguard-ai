package com.example.presentation.camera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.core.audio.VoiceCommandStatus
import com.example.R
import com.example.domain.model.AccessibilitySettings
import com.example.domain.model.DepthSource
import com.example.domain.model.DiagnosticsSnapshot
import com.example.domain.model.FusedObstacle
import com.example.domain.model.MotionTrend
import com.example.core.camera.CameraPreviewHost
import com.example.presentation.ActiveSheet
import com.example.presentation.LiveCameraUiState
import com.example.presentation.components.DangerBadge
import com.example.presentation.components.DetectionOverlayCanvas
import com.example.presentation.components.VoiceStatusWidget
import com.example.presentation.components.HudStatusPill
import com.example.presentation.components.dangerColor
import com.example.ui.theme.CyberCardBg
import com.example.ui.theme.CyberPanelBg
import com.example.ui.theme.CyberVoidBg
import com.example.ui.theme.HazardAmber
import com.example.ui.theme.HazardCrimson
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.TelemetryTextStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

/**
 * Camera-first HUD with live preview, depth-aware detection overlays, nearest-obstacle status,
 * voice activity, and accessible camera controls.
 */
@Composable
fun LiveCameraScreen(
    uiState: LiveCameraUiState,
    diagnostics: DiagnosticsSnapshot,
    accessibility: AccessibilitySettings,
    isSpeaking: Boolean,
    lastSpokenText: String,
    voiceCommandStatus: VoiceCommandStatus,
    onBindCamera: (androidx.lifecycle.LifecycleOwner, CameraPreviewHost) -> Unit,
    onToggleAssistance: () -> Unit,
    onRepeatVoice: () -> Unit,
    onToggleVoiceCommands: () -> Unit,
    onStopVoiceCommands: () -> Unit,
    onToggleTorch: () -> Unit,
    onSwitchCamera: (androidx.lifecycle.LifecycleOwner, CameraPreviewHost) -> Unit,
    onOpenSheet: (ActiveSheet) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewHost = remember { CameraPreviewHost(context) }

    DisposableEffect(lifecycleOwner, previewHost) {
        onBindCamera(lifecycleOwner, previewHost)
        onDispose { }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) onStopVoiceCommands()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onStopVoiceCommands()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CyberVoidBg)
    ) {
        // CAMERA VIEWPORT (~80% height)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(CyberVoidBg)
        ) {
            AndroidView(
                factory = { previewHost },
                modifier = Modifier.fillMaxSize()
            )

            // Real-time detection bounding boxes + directional guides
            DetectionOverlayCanvas(
                obstacles = uiState.detectedObstacles,
                simplifiedHud = accessibility.simplifiedHud,
                modifier = Modifier.fillMaxSize()
            )

            // Camera unavailable / error banner
            if (uiState.cameraError != null) {
                Surface(
                    color = HazardCrimson.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                ) {
                    Text(
                        text = "Camera feed unavailable: ${uiState.cameraError}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            // TOP TRANSPARENT DARK HUD
            TopTelemetryHud(
                uiState = uiState,
                diagnostics = diagnostics,
                onOpenCompanion = { onOpenSheet(ActiveSheet.AI_COMPANION) },
                onOpenDiagnostics = { onOpenSheet(ActiveSheet.DIAGNOSTICS) },
                onOpenHelp = { onOpenSheet(ActiveSheet.HELP) },
                onOpenSettings = { onOpenSheet(ActiveSheet.SETTINGS) },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(CyberVoidBg.copy(alpha = 0.86f), CyberVoidBg.copy(alpha = 0f))
                        )
                    )
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )

            // Voice activity stays visible without covering the camera's center.
            if (!accessibility.simplifiedHud) {
                VoiceStatusWidget(
                    isSpeaking = isSpeaking,
                    spokenText = lastSpokenText,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 124.dp)
                )
            }

            // CLOSEST OBSTACLE FLOATING HUD
            NearestObstacleHudPanel(
                primaryHazard = uiState.primaryHazard,
                isAssistanceActive = uiState.isAssistanceActive,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }

        // BOTTOM ACCESSIBLE CONTROL DOCK
        BottomControlDock(
            isAssistanceActive = uiState.isAssistanceActive,
            isTorchEnabled = uiState.isTorchEnabled,
            hasFlashUnit = uiState.hasFlashUnit,
            onToggleAssistance = onToggleAssistance,
            onRepeatVoice = onRepeatVoice,
            voiceCommandStatus = voiceCommandStatus,
            onToggleVoiceCommands = onToggleVoiceCommands,
            onOpenSettings = { onOpenSheet(ActiveSheet.SETTINGS) },
            onToggleTorch = onToggleTorch,
            onSwitchCamera = { onSwitchCamera(lifecycleOwner, previewHost) },
            modifier = Modifier
                .fillMaxWidth()
                .background(CyberPanelBg)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun TopTelemetryHud(
    uiState: LiveCameraUiState,
    diagnostics: DiagnosticsSnapshot,
    onOpenCompanion: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = stringResource(R.string.brand_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = NeonCyan,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (diagnostics.isOnline) "ONLINE" else "ON-DEVICE",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (diagnostics.isOnline) SafeEmerald else TextSecondary
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = onOpenCompanion,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("hud_ai_companion_button"),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = NeonViolet.copy(alpha = 0.22f),
                        contentColor = NeonViolet
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = stringResource(R.string.action_ai_companion)
                    )
                }
                FilledTonalIconButton(
                    onClick = onOpenDiagnostics,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("hud_diagnostics_button"),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = CyberCardBg.copy(alpha = 0.9f),
                        contentColor = NeonCyan
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Memory,
                        contentDescription = stringResource(R.string.action_diagnostics)
                    )
                }
                FilledTonalIconButton(
                    onClick = onOpenHelp,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("hud_help_button"),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = CyberCardBg.copy(alpha = 0.9f),
                        contentColor = TextPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                        contentDescription = stringResource(R.string.action_help)
                    )
                }
                FilledTonalIconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("hud_settings_button"),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = CyberCardBg.copy(alpha = 0.9f),
                        contentColor = TextPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.action_settings)
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HudStatusPill(
                label = if (uiState.isAssistanceActive) {
                    stringResource(R.string.status_ai_online)
                } else {
                    stringResource(R.string.status_ai_paused)
                },
                accentColor = if (uiState.isAssistanceActive) SafeEmerald else HazardAmber,
                isActive = uiState.isAssistanceActive
            )

            val depthBadge = when (uiState.depthStatus.activeSource) {
                DepthSource.ARCORE -> stringResource(R.string.status_depth_arcore)
                DepthSource.HARDWARE_SENSOR -> stringResource(R.string.status_depth_sensor)
                DepthSource.CALIBRATED_FALLBACK,
                DepthSource.UNAVAILABLE -> stringResource(R.string.status_depth_unavailable)
            }
            HudStatusPill(
                label = depthBadge,
                accentColor = if (uiState.depthStatus.activeSource == DepthSource.UNAVAILABLE) {
                    HazardAmber
                } else {
                    NeonCyan
                }
            )

            HudStatusPill(
                label = "BAT ${diagnostics.batteryPercent}%",
                accentColor = if (diagnostics.batteryPercent <= 15) HazardCrimson else SafeEmerald
            )
        }
    }
}

@Composable
private fun NearestObstacleHudPanel(
    primaryHazard: FusedObstacle?,
    isAssistanceActive: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = primaryHazard?.let { dangerColor(it.dangerLevel) } ?: NeonCyan
    val semanticSummary = when {
        !isAssistanceActive -> "Obstacle assistance is paused."
        primaryHazard == null -> "No immediate hazards detected in view."
        else -> {
            val dist = if (primaryHazard.isDistanceReliable && primaryHazard.distanceMeters != null) {
                "${(primaryHazard.distanceMeters * 10f).roundToInt() / 10f} meters"
            } else {
                "distance unavailable"
            }
            "Nearest obstacle: ${primaryHazard.label}, $dist, ${primaryHazard.fineZone.spokenPhrase}, danger level ${primaryHazard.dangerLevel.hudLabel}"
        }
    }

    Surface(
        modifier = modifier
            .testTag("nearest_obstacle_hud")
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = semanticSummary
            },
        color = CyberPanelBg.copy(alpha = 0.90f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.85f))
    ) {
        if (!isAssistanceActive) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "ASSISTANCE PAUSED",
                        style = MaterialTheme.typography.titleMedium,
                        color = HazardAmber,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tap RESUME below to restart real-time hazard detection.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        } else if (primaryHazard == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.path_clear_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = SafeEmerald,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.path_clear_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
                HudStatusPill(label = "CLEAR", accentColor = SafeEmerald)
            }
        } else {
            val distDisplay = if (primaryHazard.isDistanceReliable && primaryHazard.distanceMeters != null) {
                "${(primaryHazard.distanceMeters * 10f).roundToInt() / 10f} METERS"
            } else {
                "DISTANCE UNAVAILABLE"
            }
            val approachText = if (primaryHazard.motionTrend == MotionTrend.APPROACHING) {
                " • APPROACHING"
            } else {
                ""
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.nearest_obstacle_header),
                        style = TelemetryTextStyle,
                        color = TextSecondary
                    )
                    DangerBadge(level = primaryHazard.dangerLevel)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = primaryHazard.label.uppercase(),
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = distDisplay,
                        style = MaterialTheme.typography.titleLarge,
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "${primaryHazard.fineZone.hudBadge}$approachText",
                    style = TelemetryTextStyle,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun BottomControlDock(
    isAssistanceActive: Boolean,
    isTorchEnabled: Boolean,
    hasFlashUnit: Boolean,
    voiceCommandStatus: VoiceCommandStatus,
    onToggleAssistance: () -> Unit,
    onRepeatVoice: () -> Unit,
    onToggleVoiceCommands: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleTorch: () -> Unit,
    onSwitchCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Oversized PAUSE / RESUME primary action
            Button(
                onClick = onToggleAssistance,
                modifier = Modifier
                    .weight(1.45f)
                    .height(62.dp)
                    .testTag("pause_resume_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isAssistanceActive) HazardAmber else NeonCyan,
                    contentColor = CyberVoidBg
                )
            ) {
                Icon(
                    imageVector = if (isAssistanceActive) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isAssistanceActive) {
                        stringResource(R.string.action_pause_assistance)
                    } else {
                        stringResource(R.string.action_resume_assistance)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            // 2. VOICE REPEAT
            Button(
                onClick = onRepeatVoice,
                modifier = Modifier
                    .weight(1.1f)
                    .height(62.dp)
                    .testTag("voice_repeat_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyberCardBg,
                    contentColor = NeonCyan
                ),
                border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.65f))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.action_voice_repeat),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }

            // 3. SETTINGS
            Button(
                onClick = onOpenSettings,
                modifier = Modifier
                    .weight(1.05f)
                    .height(62.dp)
                    .testTag("settings_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyberCardBg,
                    contentColor = TextPrimary
                ),
                border = BorderStroke(1.dp, NeonViolet.copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.action_settings),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
        }

        // Secondary quick camera utility strip (Torch + Switch Camera)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconButton(
                onClick = onToggleTorch,
                enabled = hasFlashUnit,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("torch_toggle_button"),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (isTorchEnabled) NeonCyan.copy(alpha = 0.25f) else CyberCardBg,
                    contentColor = if (isTorchEnabled) NeonCyan else TextSecondary
                )
            ) {
                Icon(
                    imageVector = if (isTorchEnabled) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                    contentDescription = stringResource(R.string.action_torch)
                )
            }

            val voiceCommandAction = stringResource(
                if (voiceCommandStatus.isListening) {
                    R.string.action_voice_commands_stop
                } else {
                    R.string.action_voice_commands_start
                }
            )
            FilledTonalIconButton(
                onClick = onToggleVoiceCommands,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("voice_commands_button")
                    .semantics {
                        contentDescription = "$voiceCommandAction. ${voiceCommandStatus.message}"
                        liveRegion = LiveRegionMode.Polite
                    },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (voiceCommandStatus.isListening) {
                        NeonCyan.copy(alpha = 0.25f)
                    } else {
                        CyberCardBg
                    },
                    contentColor = if (voiceCommandStatus.isListening) NeonCyan else TextSecondary
                )
            ) {
                Icon(
                    imageVector = if (voiceCommandStatus.isListening) {
                        Icons.Filled.Mic
                    } else {
                        Icons.Filled.MicOff
                    },
                    contentDescription = null
                )
            }
            if (voiceCommandStatus.isListening) {
                Text(
                    text = stringResource(R.string.status_voice_commands_listening),
                    style = MaterialTheme.typography.labelSmall,
                    color = HazardCrimson,
                    maxLines = 1
                )
            }

            Text(
                text = stringResource(R.string.safety_disclaimer_short),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
            )

            FilledTonalIconButton(
                onClick = onSwitchCamera,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("switch_camera_button"),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = CyberCardBg,
                    contentColor = TextPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Filled.Cameraswitch,
                    contentDescription = stringResource(R.string.action_switch_camera)
                )
            }
        }
    }
}
