package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorCyan
import com.example.ui.theme.NexorCyanGlow
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.theme.NexorObsidian
import com.example.ui.theme.NexorSurfaceCard
import com.example.ui.theme.NexorSurfaceCardBorder
import com.example.ui.theme.NexorTextMuted
import com.example.ui.theme.NexorTextPrimary
import com.example.ui.theme.NexorTextSecondary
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Security,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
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
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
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
                        color = colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.voiceAuthEnabled && isEnrolled,
                    onCheckedChange = { viewModel.updateVoiceAuthEnabled(it) },
                    enabled = isEnrolled,
                    modifier = Modifier.testTag("voice_auth_toggle")
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Enrollment Step Card
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, if (isEnrolled) NexorNeonGreen.copy(alpha = 0.5f) else colorScheme.primary),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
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
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_voice_profile_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Re-Enroll / Reset Voice Profile")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Biometric Profile Telemetry Card
        if (isEnrolled && voiceProfile != null) {
            val profile = voiceProfile!!
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
                border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "STORED ACOUSTIC PROFILE",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    ProfileMetricRow("Registered Owner", profile.ownerName)
                    ProfileMetricRow("Acoustic Samples", "${profile.sampleCount} recorded")
                    ProfileMetricRow("Pitch Baseline (F0)", "${profile.pitchBaselineHz.toInt()} Hz")
                    ProfileMetricRow("Spectral Centroid", "${profile.spectralCentroidBaseline.toInt()} Hz")
                    val dateStr = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(profile.enrolledTimestamp))
                    ProfileMetricRow("Enrolled On", dateStr)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Privacy Guarantee Card
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant.copy(alpha = 0.7f)),
            border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "LOCAL SPEAKER PRIVACY GUARANTEE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = NexorNeonGreen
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
