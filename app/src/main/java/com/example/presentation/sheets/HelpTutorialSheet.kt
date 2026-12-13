package com.example.presentation.sheets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CyberCardBg
import com.example.ui.theme.CyberPanelBg
import com.example.ui.theme.CyberVoidBg
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.HazardAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.TelemetryTextStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpTutorialSheet(
    onSpeakTutorial: (String) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val tutorialSteps = listOf(
        "Step 1: Hold your phone chest-high with the rear camera facing forward. SightGuard AI opens directly into live vision and scans continuously offline." to
            "Camera Posture & Offline Detection",
        "Step 2: Listen for directional alerts such as Chair, 1.5 meters, slightly left. Critical hazards within 0.8 meters immediately interrupt lower-priority messages and pulse your phone." to
            "Priority Voice & Haptic Alerts",
        "Step 3: Use the large bottom dock anytime. Left pauses or resumes assistance. Center repeats the last obstacle alert. Right opens settings." to
            "Large Accessible Bottom Controls",
        "Step 4: Tap the top-right AI Companion icon when online to ask questions about a live snapshot, upload a photo, or search nearby places grounded with Google Maps." to
            "Hybrid Gemini & Maps Companion",
        "Step 5: Grant microphone permission and tap the microphone button to enable on-device voice commands. Say pause, resume, repeat, or summarize scene. Scene summaries describe up to three prioritized detections and report distance only when reliable. Tap again to stop; listening also stops when SightGuard leaves the foreground. This requires Android 12 or later and an available on-device speech recognizer." to
            "Private Voice Commands & Scene Summary"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CyberPanelBg,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(500.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "HELP & VOICE TUTORIAL",
                style = MaterialTheme.typography.headlineMedium,
                color = NeonCyan
            )

            Button(
                onClick = {
                    onSpeakTutorial(tutorialSteps.joinToString(" ") { it.first })
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = NeonCyan,
                    contentColor = CyberVoidBg
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                Spacer(modifier = Modifier.padding(4.dp))
                Text("PLAY FULL VOICE WALKTHROUGH", style = MaterialTheme.typography.labelLarge)
            }

            tutorialSteps.forEach { (spokenText, heading) ->
                Surface(
                    color = CyberCardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, DividerSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(heading, style = MaterialTheme.typography.titleMedium, color = NeonViolet)
                            Button(
                                onClick = { onSpeakTutorial(spokenText) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NeonCyan.copy(alpha = 0.18f),
                                    contentColor = NeonCyan
                                )
                            ) {
                                Text("LISTEN", style = TelemetryTextStyle)
                            }
                        }
                        Text(spokenText, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                }
            }

            Surface(
                color = HazardAmber.copy(alpha = 0.12f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, HazardAmber.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = HazardAmber)
                        Text("IMPORTANT SAFETY LIMITATIONS", style = MaterialTheme.typography.titleMedium, color = HazardAmber)
                    }
                    Text(
                        text = "• SightGuard AI is a supplemental situational awareness tool—never a replacement for a white cane, guide dog, or orientation & mobility training.\n" +
                            "• On devices without ARCore Depth support, exact metric distance is marked unavailable rather than estimated.\n" +
                        "• Drop-offs, glass doors, low curbs, and fast-moving traffic may not always be detected in poor lighting or narrow camera angles.\n" +
                        "• Voice commands are opt-in, use the device's on-device recognizer, and are limited to English pause, resume, repeat, and scene summary commands.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }
            }
        }
    }
}
