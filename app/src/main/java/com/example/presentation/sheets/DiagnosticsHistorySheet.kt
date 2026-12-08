package com.example.presentation.sheets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.core.audio.TtsStatus
import com.example.data.local.DetectionEventEntity
import com.example.data.local.DetectionHistoryFilter
import com.example.data.local.summarizeDetectionHistory
import com.example.domain.model.DiagnosticsSnapshot
import com.example.domain.model.SafetySettings
import com.example.ui.theme.CyberCardBg
import com.example.ui.theme.CyberPanelBg
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.HazardAmber
import com.example.ui.theme.HazardCrimson
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.TelemetryTextStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsHistorySheet(
    diagnostics: DiagnosticsSnapshot,
    ttsStatus: TtsStatus,
    safety: SafetySettings,
    history: List<DetectionEventEntity>,
    onToggleSaveHistory: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onExportHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedFilter by remember { mutableStateOf(DetectionHistoryFilter.ALL) }
    val filteredHistory = selectedFilter.apply(history)
    val historySummary = summarizeDetectionHistory(history)
    var showClearConfirmation by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CyberPanelBg,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "SYSTEM DIAGNOSTICS & LOGS",
                style = MaterialTheme.typography.headlineMedium,
                color = NeonCyan
            )

            Surface(
                color = CyberCardBg,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DividerSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("PERCEPTION TELEMETRY", style = TelemetryTextStyle, color = NeonViolet)
                    HorizontalDivider(color = DividerSubtle)
                    DiagnosticRow("Camera Capture FPS", String.format(Locale.US, "%.1f FPS", diagnostics.cameraFps), NeonCyan)
                    DiagnosticRow("AI Inference FPS", String.format(Locale.US, "%.1f FPS", diagnostics.inferenceFps), NeonCyan)
                    DiagnosticRow("Avg Inference Latency", "${diagnostics.averageLatencyMs} ms", SafeEmerald)
                    DiagnosticRow("Active Detector", diagnostics.detectionBackend, TextPrimary)
                    DiagnosticRow("Custom YOLO Slot", diagnostics.customYoloModelStatus, TextSecondary)
                    DiagnosticRow(
                        "Depth API Status",
                        diagnostics.depthBackendStatus,
                        if (diagnostics.arCoreSupported) SafeEmerald else HazardAmber
                    )
                    DiagnosticRow("Voice Engine", ttsStatus.statusDetail, if (ttsStatus.isAvailable) SafeEmerald else HazardCrimson)
                    DiagnosticRow(
                        "Thermal Status",
                        diagnostics.thermalStatusLabel,
                        if (diagnostics.isThermalThrottled) HazardCrimson else SafeEmerald
                    )
                    DiagnosticRow("Heap Memory", "${diagnostics.memoryUsedMb} / ${diagnostics.memoryMaxMb} MB", TextPrimary)
                    DiagnosticRow(
                        "Power / Network",
                        "Battery ${diagnostics.batteryPercent}%${if (diagnostics.isCharging) " (Charging)" else ""} • ${if (diagnostics.isOnline) "Online" else "Offline"}",
                        TextPrimary
                    )
                }
            }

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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("OPT-IN DETECTION HISTORY", style = TelemetryTextStyle, color = NeonViolet)
                            Text(
                                text = "Stores detection metadata locally. CSV export includes no camera images.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                        Switch(
                            checked = safety.saveDetectionHistory,
                            onCheckedChange = onToggleSaveHistory,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = CyberPanelBg,
                                checkedTrackColor = NeonCyan
                            )
                        )
                    }

                    if (history.isNotEmpty()) {
                        Text("SAVED EVENT BREAKDOWN", style = TelemetryTextStyle, color = NeonViolet)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HistorySeverityCount("CRITICAL", historySummary.critical, HazardCrimson, Modifier.weight(1f))
                            HistorySeverityCount("HIGH RISK", historySummary.highRisk, HazardAmber, Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HistorySeverityCount("MODERATE", historySummary.moderate, NeonViolet, Modifier.weight(1f))
                            HistorySeverityCount("LOW", historySummary.low, SafeEmerald, Modifier.weight(1f))
                        }
                        if (historySummary.other > 0) {
                            Text("OTHER: ${historySummary.other}", style = TelemetryTextStyle, color = TextSecondary)
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DetectionHistoryFilter.values().forEach { filter ->
                                FilterChip(
                                    selected = selectedFilter == filter,
                                    onClick = { selectedFilter = filter },
                                    label = { Text(filter.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = NeonCyan.copy(alpha = 0.18f),
                                        selectedLabelColor = NeonCyan
                                    )
                                )
                            }
                        }

                        Text(
                            text = "SHOWING ${filteredHistory.size} OF ${history.size} EVENTS",
                            style = TelemetryTextStyle,
                            color = TextSecondary
                        )

                        OutlinedButton(
                            onClick = onExportHistory,
                            border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.FileDownload, contentDescription = null, tint = NeonCyan)
                            Spacer(modifier = Modifier.padding(4.dp))
                            Text("EXPORT HISTORY AS CSV (${history.size})", color = NeonCyan)
                        }

                        OutlinedButton(
                            onClick = { showClearConfirmation = true },
                            border = BorderStroke(1.dp, HazardCrimson.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = HazardCrimson)
                            Spacer(modifier = Modifier.padding(4.dp))
                            Text("CLEAR SAVED HISTORY (${history.size})", color = HazardCrimson)
                        }

                        val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                        if (filteredHistory.isEmpty()) {
                            Text(
                                text = "No events match this danger level.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        } else {
                            filteredHistory.take(20).forEach { event ->
                                val dist = event.distanceMeters?.let { "${(it * 10f).roundToInt() / 10f}m" } ?: "N/A"
                                DiagnosticRow(
                                    label = "${event.category} (${event.direction})",
                                    value = "${event.dangerLevel} • $dist • ${formatter.format(Date(event.timestampMs))}",
                                    valueColor = TextSecondary
                                )
                            }
                        }
                    } else {
                        Text(
                            text = if (safety.saveDetectionHistory) "No hazards logged yet." else "History logging is disabled (privacy default).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            }

            if (showClearConfirmation) {
                AlertDialog(
                    onDismissRequest = { showClearConfirmation = false },
                    title = { Text("Clear saved detection history?") },
                    text = { Text("This permanently deletes all saved events and cannot be undone.") },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showClearConfirmation = false
                                onClearHistory()
                            }
                        ) {
                            Text("CLEAR HISTORY", color = HazardCrimson)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showClearConfirmation = false }) {
                            Text("CANCEL")
                        }
                    },
                    containerColor = CyberPanelBg,
                    titleContentColor = TextPrimary,
                    textContentColor = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun HistorySeverityCount(
    label: String,
    count: Int,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CyberCardBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, DividerSubtle),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = TelemetryTextStyle, color = color)
            Text(count.toString(), style = TelemetryTextStyle, color = TextPrimary)
        }
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier.weight(0.45f)
        )
        Text(
            text = value,
            style = TelemetryTextStyle,
            color = valueColor,
            modifier = Modifier.weight(0.55f)
        )
    }
}
