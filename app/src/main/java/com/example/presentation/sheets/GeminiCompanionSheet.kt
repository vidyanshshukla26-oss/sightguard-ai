package com.example.presentation.sheets

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ai.MapsAttributionSource
import com.example.domain.model.AiResultState
import com.example.domain.model.CompanionMessage
import com.example.domain.model.CompanionMode
import com.example.ui.theme.CyberCardBg
import com.example.ui.theme.CyberCardElevated
import com.example.ui.theme.CyberPanelBg
import com.example.ui.theme.CyberVoidBg
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.HazardCrimson
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.TelemetryTextStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiCompanionSheet(
    isOnline: Boolean,
    mode: CompanionMode,
    messages: List<CompanionMessage>,
    aiState: AiResultState,
    mapsSources: List<MapsAttributionSource>,
    pendingImage: Bitmap?,
    hasLocationPermission: Boolean,
    onSelectMode: (CompanionMode) -> Unit,
    onCaptureLiveFrame: () -> Unit,
    onPickPhoto: (Uri) -> Unit,
    onClearAttachment: () -> Unit,
    onSendMessage: (String) -> Unit,
    onSpeakMessage: (String) -> Unit,
    onResetChat: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var inputText by rememberSaveable { mutableStateOf("") }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickPhoto(uri)
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        onSelectMode(CompanionMode.MAPS_GROUNDING)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CyberPanelBg,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(580.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "HYBRID AI & MAPS COMPANION",
                        style = MaterialTheme.typography.titleLarge,
                        color = NeonCyan
                    )
                    Text(
                        text = if (isOnline) "Online • On-demand user-triggered analysis" else "Offline • Reconnect for Gemini & Maps",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isOnline) SafeEmerald else HazardCrimson
                    )
                }
                IconButton(onClick = onResetChat) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = "Clear conversation",
                        tint = TextSecondary
                    )
                }
            }

            // Mode selector chips
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompanionMode.entries.forEach { m ->
                    FilterChip(
                        selected = mode == m,
                        onClick = {
                            if (m == CompanionMode.MAPS_GROUNDING && !hasLocationPermission) {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        android.Manifest.permission.ACCESS_COARSE_LOCATION,
                                        android.Manifest.permission.ACCESS_FINE_LOCATION
                                    )
                                )
                            } else {
                                onSelectMode(m)
                            }
                        },
                        label = { Text(m.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet.copy(alpha = 0.25f),
                            selectedLabelColor = TextPrimary
                        )
                    )
                }
            }

            // Multimodal & Maps quick actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onCaptureLiveFrame,
                    modifier = Modifier.weight(1f).testTag("capture_scene_button"),
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.7f))
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Live Scene", color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.weight(1f).testTag("upload_photo_button"),
                    border = BorderStroke(1.dp, NeonViolet.copy(alpha = 0.7f))
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = NeonViolet, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Upload Photo", color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                }
            }

            // Pending image preview
            if (pendingImage != null) {
                Surface(
                    color = CyberCardBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, NeonCyan),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Image(
                                bitmap = pendingImage.asImageBitmap(),
                                contentDescription = "Attached scene snapshot",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(48.dp)
                            )
                            Text("Image ready for Gemini vision analysis", style = MaterialTheme.typography.bodyMedium, color = NeonCyan)
                        }
                        IconButton(onClick = onClearAttachment) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove attached image", tint = TextSecondary)
                        }
                    }
                }
            }

            // Error surface (transparent error propagation)
            if (aiState is AiResultState.Error) {
                Surface(
                    color = HazardCrimson.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, HazardCrimson),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = aiState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Scrollable conversation thread
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isEmpty() && aiState !is AiResultState.Streaming && aiState !is AiResultState.Loading) {
                    item {
                        Surface(
                            color = CyberCardBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DividerSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("ASK SIGHTGUARD HYBRID AI", style = TelemetryTextStyle, color = NeonCyan)
                                Text(
                                    text = "• Capture a Live Scene or Upload a Photo to read signs, identify complex layouts, or check intersections.\n" +
                                        "• Switch to Maps mode to ask for nearby transit stops, pharmacies, or crosswalks.\n" +
                                        "• Switch to Deep Think for complex step-by-step spatial reasoning.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }

                items(messages, key = { it.id }) { msg ->
                    Surface(
                        color = if (msg.isUser) CyberCardElevated else CyberCardBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (msg.isUser) NeonViolet.copy(alpha = 0.6f) else NeonCyan.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (msg.isUser) "YOU • ${msg.mode.label.uppercase()}" else "SIGHTGUARD AI • ${msg.mode.label.uppercase()}",
                                    style = TelemetryTextStyle,
                                    color = if (msg.isUser) NeonViolet else NeonCyan
                                )
                                if (!msg.isUser) {
                                    IconButton(
                                        onClick = { onSpeakMessage(msg.text) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = "Read response aloud",
                                            tint = NeonCyan,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Text(text = msg.text, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        }
                    }
                }

                if (aiState is AiResultState.Streaming) {
                    item {
                        Surface(
                            color = CyberCardBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, NeonCyan),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = aiState.partialText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                } else if (aiState is AiResultState.Loading) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = NeonCyan, strokeWidth = 2.dp)
                            Text("Analyzing with Gemini (${mode.label})...", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                }

                if (mapsSources.isNotEmpty()) {
                    item {
                        Surface(
                            color = CyberCardBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, SafeEmerald.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.Map, contentDescription = null, tint = SafeEmerald, modifier = Modifier.size(16.dp))
                                    Text("Google Maps", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                }
                                mapsSources.forEach { src ->
                                    OutlinedButton(
                                        onClick = {
                                            src.uri?.let { link ->
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        border = BorderStroke(1.dp, DividerSubtle)
                                    ) {
                                        Icon(Icons.Filled.LocationOn, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(src.title, color = TextPrimary, modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Input bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            text = if (mode == CompanionMode.MAPS_GROUNDING) {
                                "Ask about nearby places or routes..."
                            } else {
                                "Ask SightGuard AI..."
                            },
                            color = TextSecondary
                        )
                    },
                    modifier = Modifier.weight(1f).testTag("companion_input_field"),
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeonCyan,
                        unfocusedBorderColor = DividerSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
                Button(
                    onClick = {
                        val query = inputText
                        inputText = ""
                        onSendMessage(query)
                    },
                    enabled = aiState !is AiResultState.Loading && aiState !is AiResultState.Streaming,
                    modifier = Modifier.height(56.dp).testTag("companion_send_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = CyberVoidBg)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send prompt")
                }
            }
        }
    }
}
