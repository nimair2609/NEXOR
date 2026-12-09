package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CyberCommandCard
import com.example.ui.components.CyberSectionHeader
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.viewmodel.NexorViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VoiceAuthScreen(
    viewModel: NexorViewModel,
    modifier: Modifier = Modifier
) {
    val voiceProfile by viewModel.voiceProfile.collectAsState()
    val enrollmentState by viewModel.enrollmentState.collectAsState()
    val settings by viewModel.settings.collectAsState()

    val isEnrolled = voiceProfile?.isEnrolled == true
    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colorScheme.primary.copy(alpha = 0.14f))
                        .border(1.dp, colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "VOICE AUTHENTICATION",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onBackground,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "Speaker Biometric Verification & Protection",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Toggle Switch Card
            CyberCommandCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "Enforce Owner Voice Lock",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Reject voice commands from unauthorized individuals.",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                    Switch(
                        checked = settings.voiceAuthEnabled && isEnrolled,
                        onCheckedChange = { viewModel.updateVoiceAuthEnabled(it) },
                        enabled = isEnrolled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.onPrimary,
                            checkedTrackColor = colorScheme.primary
                        ),
                        modifier = Modifier.testTag("voice_auth_toggle")
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Enrollment Step Card
            CyberCommandCard(isHighlighted = isEnrolled) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isEnrolled) Icons.Default.CheckCircle else Icons.Default.Lock,
                        contentDescription = null,
                        tint = if (isEnrolled) NexorNeonGreen else colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isEnrolled) "Owner Voice Enrolled" else "Owner Voice Setup",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = enrollmentState.statusMessage,
                    fontSize = 13.sp,
                    color = colorScheme.primary
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (enrollmentState.step in 1..3 || enrollmentState.progress > 0f) {
                    LinearProgressIndicator(
                        progress = { enrollmentState.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = colorScheme.primary,
                        trackColor = colorScheme.outline.copy(alpha = 0.4f)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Sample record action button
                if (enrollmentState.step < 3) {
                    Button(
                        onClick = { viewModel.startVoiceEnrollmentSample(enrollmentState.step + 1) },
                        colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("record_voice_sample_button")
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (enrollmentState.step == 0) "Start Voice Enrollment (Sample 1)"
                                   else "Record Sample ${enrollmentState.step + 1} of 3",
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = { viewModel.resetVoiceEnrollment() },
                        border = BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("reset_voice_profile_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Re-Enroll / Reset Voice Profile", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Biometric Profile Telemetry Card
            if (isEnrolled && voiceProfile != null) {
                val profile = voiceProfile!!
                CyberCommandCard {
                    CyberSectionHeader(
                        title = "STORED ACOUSTIC PROFILE",
                        icon = Icons.Default.Mic,
                        badgeText = "ACTIVE"
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    ProfileMetricRow("Registered Owner", profile.ownerName)
                    ProfileMetricRow("Acoustic Samples", "${profile.sampleCount} recorded")
                    ProfileMetricRow("Pitch Baseline (F0)", "${profile.pitchBaselineHz.toInt()} Hz")
                    ProfileMetricRow("Spectral Centroid", "${profile.spectralCentroidBaseline.toInt()} Hz")
                    val dateStr = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(profile.enrolledTimestamp))
                    ProfileMetricRow("Enrolled On", dateStr)
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Privacy Guarantee Card
            CyberCommandCard {
                Text(
                    text = "LOCAL SPEAKER PRIVACY GUARANTEE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = NexorNeonGreen,
                    letterSpacing = 0.8.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Your voice biometric signatures (pitch, spectral frequency, energy template) are extracted locally on this device and stored exclusively in private local storage. No voice recordings or acoustic profiles are uploaded to external cloud servers.",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun ProfileMetricRow(label: String, value: String) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, fontSize = 13.sp, color = colorScheme.onSurfaceVariant)
        Text(text = value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
    }
}
