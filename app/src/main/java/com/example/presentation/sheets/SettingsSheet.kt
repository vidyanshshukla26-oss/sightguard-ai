package com.example.presentation.sheets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ai.depth.DepthAvailabilityStatus
import com.example.ai.detection.ClassCatalog
import com.example.core.audio.TtsStatus
import com.example.domain.model.AccessibilitySettings
import com.example.domain.model.AudioSettings
import com.example.domain.model.DiagnosticsSnapshot
import com.example.domain.model.SafetySettings
import com.example.ui.theme.CyberCardBg
import com.example.ui.theme.CyberPanelBg
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.TelemetryTextStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    safety: SafetySettings,
    audio: AudioSettings,
    accessibility: AccessibilitySettings,
    ttsStatus: TtsStatus,
    depthStatus: DepthAvailabilityStatus,
    diagnostics: DiagnosticsSnapshot,
    onUpdateSafety: ((SafetySettings) -> SafetySettings) -> Unit,
    onUpdateAudio: ((AudioSettings) -> AudioSettings) -> Unit,
    onUpdateAccessibility: ((AccessibilitySettings) -> AccessibilitySettings) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CyberPanelBg,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "SIGHTGUARD SETTINGS",
                style = MaterialTheme.typography.headlineMedium,
                color = NeonCyan
            )
            Spacer(modifier = Modifier.height(10.dp))

            val tabs = listOf("SAFETY & AI", "VOICE", "ACCESSIBILITY")
            TabRow(
                selectedTabIndex = selectedTab.coerceIn(0, 2),
                containerColor = CyberCardBg,
                contentColor = NeonCyan
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { onSelectTab(index) },
                        text = {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> SafetyAndDetectionTab(
                        safety = safety,
                        depthStatus = depthStatus,
                        diagnostics = diagnostics,
                        onUpdateSafety = onUpdateSafety
                    )
                    1 -> VoiceAndAudioTab(
                        audio = audio,
                        ttsStatus = ttsStatus,
                        onUpdateAudio = onUpdateAudio
                    )
                    else -> AccessibilityTab(
                        accessibility = accessibility,
                        onUpdateAccessibility = onUpdateAccessibility
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SafetyAndDetectionTab(
    safety: SafetySettings,
    depthStatus: DepthAvailabilityStatus,
    diagnostics: DiagnosticsSnapshot,
    onUpdateSafety: ((SafetySettings) -> SafetySettings) -> Unit
) {
    SettingsSectionCard(title = "GENERAL & CAMERA") {
        SettingsToggleRow(
            title = "Automatic Assistance on Launch",
            subtitle = "Begin obstacle detection immediately when camera opens",
            checked = safety.autoStartAssistance,
            onCheckedChange = { checked -> onUpdateSafety { it.copy(autoStartAssistance = checked) } }
        )
        SettingsToggleRow(
            title = "Haptic Vibration Alerts",
            subtitle = "Distinct pulse patterns for critical and high-risk obstacles",
            checked = safety.hapticAlertsEnabled,
            onCheckedChange = { checked -> onUpdateSafety { it.copy(hapticAlertsEnabled = checked) } }
        )
        SettingsToggleRow(
            title = "Fine Directional Zones",
            subtitle = "Use Slightly Left / Directly Ahead / Slightly Right phrasing",
            checked = safety.fineDirectionalZones,
            onCheckedChange = { checked -> onUpdateSafety { it.copy(fineDirectionalZones = checked) } }
        )
        SettingsToggleRow(
            title = "Default to Front Camera",
            subtitle = "Use front-facing lens on launch (rear recommended)",
            checked = safety.preferFrontCamera,
            onCheckedChange = { checked -> onUpdateSafety { it.copy(preferFrontCamera = checked) } }
        )
    }

    SettingsSectionCard(title = "DANGER & DISTANCE THRESHOLDS") {
        SettingsSliderRow(
            label = "Critical Warning Distance",
            valueText = "${((safety.criticalDistanceMeters * 10).roundToInt() / 10f)} m",
            value = safety.criticalDistanceMeters,
            range = 0.4f..1.4f,
            onValueChange = { v ->
                onUpdateSafety {
                    it.copy(
                        criticalDistanceMeters = v,
                        highDistanceMeters = maxOf(it.highDistanceMeters, v + 0.3f)
                    )
                }
            }
        )
        SettingsSliderRow(
            label = "High Risk Distance",
            valueText = "${((safety.highDistanceMeters * 10).roundToInt() / 10f)} m",
            value = safety.highDistanceMeters,
            range = 1.0f..2.6f,
            onValueChange = { v ->
                onUpdateSafety {
                    it.copy(
                        highDistanceMeters = maxOf(v, it.criticalDistanceMeters + 0.3f),
                        moderateDistanceMeters = maxOf(it.moderateDistanceMeters, v + 0.4f)
                    )
                }
            }
        )
        SettingsSliderRow(
            label = "Moderate Caution Distance",
            valueText = "${((safety.moderateDistanceMeters * 10).roundToInt() / 10f)} m",
            value = safety.moderateDistanceMeters,
            range = 1.8f..4.5f,
            onValueChange = { v ->
                onUpdateSafety { it.copy(moderateDistanceMeters = maxOf(v, it.highDistanceMeters + 0.3f)) }
            }
        )
        Text(
            text = "Depth Source: ${depthStatus.statusText}",
            style = TelemetryTextStyle,
            color = NeonCyan
        )
    }

    SettingsSectionCard(title = "AI DETECTION & PERFORMANCE") {
        SettingsSliderRow(
            label = "Confidence Threshold",
            valueText = "${(safety.minConfidenceThreshold * 100).roundToInt()}%",
            value = safety.minConfidenceThreshold,
            range = 0.30f..0.85f,
            onValueChange = { v -> onUpdateSafety { it.copy(minConfidenceThreshold = v) } }
        )
        SettingsSliderRow(
            label = "Hazard Sensitivity",
            valueText = "${((safety.sensitivityMultiplier * 10).roundToInt() / 10f)}x",
            value = safety.sensitivityMultiplier,
            range = 0.7f..1.4f,
            onValueChange = { v -> onUpdateSafety { it.copy(sensitivityMultiplier = v) } }
        )
        SettingsSliderRow(
            label = "Target Inference Rate",
            valueText = "${safety.targetInferenceFps} FPS",
            value = safety.targetInferenceFps.toFloat(),
            range = 5f..15f,
            onValueChange = { v -> onUpdateSafety { it.copy(targetInferenceFps = v.roundToInt()) } }
        )
        SettingsToggleRow(
            title = "Use Custom YOLO Model When Installed",
            subtitle = diagnostics.customYoloModelStatus,
            checked = safety.useCustomYoloModelWhenPresent,
            onCheckedChange = { checked -> onUpdateSafety { it.copy(useCustomYoloModelWhenPresent = checked) } }
        )
    }

    SettingsSectionCard(title = "ENABLED OBSTACLE CATEGORIES") {
        Text(
            text = if (safety.enabledCategories.isEmpty()) "All categories monitored" else "${safety.enabledCategories.size} categories selected",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ClassCatalog.canonicalCategoryNames().forEach { category ->
                val selected = safety.enabledCategories.isEmpty() || category in safety.enabledCategories
                FilterChip(
                    selected = selected,
                    onClick = {
                        onUpdateSafety { current ->
                            val base = if (current.enabledCategories.isEmpty()) {
                                ClassCatalog.canonicalCategoryNames().toSet()
                            } else {
                                current.enabledCategories
                            }
                            val updated = if (category in base) base - category else base + category
                            current.copy(enabledCategories = updated)
                        }
                    },
                    label = { Text(category) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = NeonCyan.copy(alpha = 0.22f),
                        selectedLabelColor = NeonCyan
                    )
                )
            }
        }
    }
}

@Composable
private fun VoiceAndAudioTab(
    audio: AudioSettings,
    ttsStatus: TtsStatus,
    onUpdateAudio: ((AudioSettings) -> AudioSettings) -> Unit
) {
    SettingsSectionCard(title = "SPEECH OUTPUT") {
        Text(
            text = ttsStatus.statusDetail,
            style = TelemetryTextStyle,
            color = NeonCyan
        )
        SettingsToggleRow(
            title = "Voice Guidance Enabled",
            subtitle = "Speak prioritized obstacle and navigation warnings",
            checked = audio.speechEnabled,
            onCheckedChange = { checked -> onUpdateAudio { it.copy(speechEnabled = checked) } }
        )
        SettingsSliderRow(
            label = "Speech Rate",
            valueText = "${((audio.speechRate * 100).roundToInt() / 100f)}x",
            value = audio.speechRate,
            range = 0.7f..1.7f,
            onValueChange = { v -> onUpdateAudio { it.copy(speechRate = v) } }
        )
        SettingsSliderRow(
            label = "Speech Volume",
            valueText = "${(audio.speechVolume * 100).roundToInt()}%",
            value = audio.speechVolume,
            range = 0.2f..1.0f,
            onValueChange = { v -> onUpdateAudio { it.copy(speechVolume = v) } }
        )
    }

    SettingsSectionCard(title = "ALERT PRIORITY & DEBOUNCE") {
        SettingsToggleRow(
            title = "Critical Alert Interruption",
            subtitle = "Immediately interrupt lower-priority speech when critical danger appears",
            checked = audio.criticalInterruptEnabled,
            onCheckedChange = { checked -> onUpdateAudio { it.copy(criticalInterruptEnabled = checked) } }
        )
        SettingsSliderRow(
            label = "Alert Debounce Interval",
            valueText = "${(audio.alertDebounceMs / 1000f)} s",
            value = audio.alertDebounceMs.toFloat(),
            range = 1000f..5000f,
            onValueChange = { v -> onUpdateAudio { it.copy(alertDebounceMs = v.toLong()) } }
        )
        SettingsSliderRow(
            label = "Duplicate Alert Suppression",
            valueText = "${(audio.duplicateSuppressionMs / 1000f)} s",
            value = audio.duplicateSuppressionMs.toFloat(),
            range = 2000f..10000f,
            onValueChange = { v -> onUpdateAudio { it.copy(duplicateSuppressionMs = v.toLong()) } }
        )
        SettingsToggleRow(
            title = "Gemini AI Voice for Companion",
            subtitle = "Use Gemini 3.1 Flash TTS when online for AI Companion replies",
            checked = audio.useGeminiTtsForCompanion,
            onCheckedChange = { checked -> onUpdateAudio { it.copy(useGeminiTtsForCompanion = checked) } }
        )
    }

    SettingsSectionCard(title = "LANGUAGE & OFFLINE VOICE") {
        val languages = listOf("en-US" to "English (US)", "en-GB" to "English (UK)", "ja-JP" to "Japanese", "es-ES" to "Spanish")
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            languages.forEach { (tag, label) ->
                FilterChip(
                    selected = audio.languageTag == tag,
                    onClick = { onUpdateAudio { it.copy(languageTag = tag, selectedVoiceName = "") } },
                    label = { Text(label) }
                )
            }
        }
        if (ttsStatus.availableVoices.isNotEmpty()) {
            Text(
                text = "Installed Voices (${ttsStatus.offlineVoiceCount} offline)",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ttsStatus.availableVoices.forEach { voiceName ->
                    FilterChip(
                        selected = ttsStatus.activeVoiceName == voiceName,
                        onClick = { onUpdateAudio { it.copy(selectedVoiceName = voiceName) } },
                        label = { Text(voiceName.take(18)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AccessibilityTab(
    accessibility: AccessibilitySettings,
    onUpdateAccessibility: ((AccessibilitySettings) -> AccessibilitySettings) -> Unit
) {
    SettingsSectionCard(title = "VISUAL & TALKBACK ADAPTATIONS") {
        SettingsToggleRow(
            title = "High-Contrast HUD Mode",
            subtitle = "Pure black background with maximum luminance cyan borders and text",
            checked = accessibility.highContrastHud,
            onCheckedChange = { checked -> onUpdateAccessibility { it.copy(highContrastHud = checked) } }
        )
        SettingsToggleRow(
            title = "Large HUD Typography",
            subtitle = "Increase HUD and settings text scale by 18%",
            checked = accessibility.largeHudText,
            onCheckedChange = { checked -> onUpdateAccessibility { it.copy(largeHudText = checked) } }
        )
        SettingsToggleRow(
            title = "Simplified Camera HUD",
            subtitle = "Hide guide lines, avatar, and box labels; keep Nearest Obstacle card",
            checked = accessibility.simplifiedHud,
            onCheckedChange = { checked -> onUpdateAccessibility { it.copy(simplifiedHud = checked) } }
        )
        SettingsToggleRow(
            title = "Voice Button Confirmations",
            subtitle = "Speak audio confirmation when pausing, toggling torch, or switching camera",
            checked = accessibility.voiceConfirmations,
            onCheckedChange = { checked -> onUpdateAccessibility { it.copy(voiceConfirmations = checked) } }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        color = CyberCardBg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, DividerSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = TelemetryTextStyle,
                color = NeonViolet
            )
            HorizontalDivider(color = DividerSubtle)
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = CyberPanelBg,
                checkedTrackColor = NeonCyan
            )
        )
    }
}

@Composable
private fun SettingsSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            Text(text = valueText, style = TelemetryTextStyle, color = NeonCyan)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = NeonCyan,
                activeTrackColor = NeonCyan
            )
        )
    }
}
