package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * First-launch onboarding & quick voice guide asking whether the user wants Hands-Free Mode,
 * enabling the microphone ("Mike" / Mic) wake listener, and explaining exactly how to call
 * him ("Hey Mike" or "Hey Juno") to open or control Hands-Free Mode.
 */
@Composable
fun HandsFreeOnboardingDialog(
  onEnableHandsFreeAndMic: () -> Unit,
  onSkip: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onSkip,
    containerColor = Color(0xFF0B1122),
    titleContentColor = Color.White,
    textContentColor = Color(0xFFE2E8F0),
    title = {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
          modifier =
            Modifier.size(46.dp)
              .clip(CircleShape)
              .background(
                Brush.radialGradient(listOf(Color(0xFF06B6D4), Color(0xFF6366F1)))
              ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.White)
        }
        Column {
          Text(
            text = "Want Hands-Free Mode?",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
          )
          Text(
            text = "Enable Mic & Voice Assistant",
            style = MaterialTheme.typography.labelMedium,
            color = Color(0xFF38BDF8),
          )
        }
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "Listen hands-free while driving, walking, or with your screen locked. Turn on the Microphone so he hears your voice anytime.",
          style = MaterialTheme.typography.bodyMedium,
          color = Color(0xFFCBD5E1),
        )

        Surface(
          shape = RoundedCornerShape(16.dp),
          color = Color(0xFF131D38),
          modifier =
            Modifier.fillMaxWidth()
              .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text(
                text = "How to Call Him for Hands-Free Mode:",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
              )
            }
            VoiceCallTipRow("Wake him up:", "\"Hey Mike\" or \"Hey Juno\"")
            VoiceCallTipRow("Open Hands-Free:", "\"Hey Mike, hands-free mode\"")
            VoiceCallTipRow("Play & Control:", "\"Hey Mike, play music\", \"Next song\", \"Pause\", \"Volume up\"")
            VoiceCallTipRow("Languages:", "English, বাংলা (\"গান চালাও\") & हिन्दी (\"गाना चलाओ\")")
          }
        }

        Surface(
          shape = RoundedCornerShape(12.dp),
          color = Color(0xFF10B981).copy(alpha = 0.14f),
          modifier =
            Modifier.fillMaxWidth()
              .border(1.dp, Color(0xFF10B981).copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
        ) {
          Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.PrivacyTip, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
              text = "Privacy-first: microphone only listens for voice commands and never saves audio.",
              style = MaterialTheme.typography.labelSmall,
              color = Color(0xFFA7F3D0),
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onEnableHandsFreeAndMic,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF06B6D4), contentColor = Color(0xFF04101B)),
        modifier = Modifier.fillMaxWidth().testTag("onboarding_enable_handsfree_btn"),
      ) {
        Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Yes, Enable Mic & Hands-Free", fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      OutlinedButton(
        onClick = onSkip,
        modifier = Modifier.fillMaxWidth().testTag("onboarding_skip_handsfree_btn"),
      ) {
        Text("Not Now", color = Color(0xFFCBD5E1))
      }
    },
  )
}

@Composable
private fun VoiceCallTipRow(label: String, phrase: String) {
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
    Text(
      text = "• $label ",
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = Color(0xFF93C5FD),
    )
    Text(
      text = phrase,
      style = MaterialTheme.typography.labelSmall,
      color = Color.White,
      modifier = Modifier.weight(1f),
    )
  }
}
