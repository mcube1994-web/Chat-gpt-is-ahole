package com.example.juno

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

private val SAMPLE_COMMANDS = listOf(
  "Hey Mike, hands-free mode",
  "Hey Mike, play music",
  "Hey Juno, play music",
  "Play Enrique Iglesias",
  "Play my offline songs",
  "Pause",
  "Next song",
  "Open my videos",
  "Open equalizer",
  "Go home",
  "Hey Juno, sleep",
  "Stop listening",
  "গান চালাও",
  "इक्वलाइज़र खोलो",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun JunoAssistantSheet(
  junoState: JunoUiState,
  onDismiss: () -> Unit,
  onStartListen: () -> Unit,
  onStopListen: () -> Unit,
  onToggleBackgroundWake: (Boolean) -> Unit,
  onSelectLanguage: (JunoLanguageOption) -> Unit,
  onToggleVoiceReply: (Boolean) -> Unit,
  onSubmitCommand: (String) -> Unit,
  onPermissionRefreshed: () -> Unit,
) {
  var typedCommand by remember { mutableStateOf("") }
  var pendingActionAfterPerm by remember { mutableStateOf<String?>(null) }

  val micPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      onPermissionRefreshed()
      if (granted) {
        when (pendingActionAfterPerm) {
          "listen" -> onStartListen()
          "wake" -> onToggleBackgroundWake(true)
        }
      }
      pendingActionAfterPerm = null
    }

  LaunchedEffect(Unit) {
    onPermissionRefreshed()
  }

  val isListening = junoState.micMode == JunoMicMode.LISTENING_COMMAND
  val orbColor by animateColorAsState(
    targetValue =
      when (junoState.micMode) {
        JunoMicMode.LISTENING_COMMAND -> Color(0xFFF43F5E)
        JunoMicMode.WAKE_STANDBY -> Color(0xFF10B981)
        JunoMicMode.EXECUTING -> Color(0xFF38BDF8)
        JunoMicMode.ERROR -> Color(0xFFF59E0B)
        JunoMicMode.IDLE -> Color(0xFF6366F1)
      },
    label = "junoOrbColor",
  )

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = Color(0xFF0B1020),
    contentColor = Color.White,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .navigationBarsPadding()
          .padding(horizontal = 18.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header + Privacy Guarantee Badge
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier =
              Modifier.size(44.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(orbColor, orbColor.copy(alpha = 0.25f)))),
            contentAlignment = Alignment.Center,
          ) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = "Hey Juno", tint = Color.White)
          }
          Spacer(Modifier.width(12.dp))
          Column {
            Text("Voice Assistant (Mike / Juno)", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = Color.White)
            Text(
              text =
                when (junoState.micMode) {
                  JunoMicMode.LISTENING_COMMAND -> "Listening for command..."
                  JunoMicMode.WAKE_STANDBY -> "Sleeping (OK Google mode) • Say \"Hey Mike\" or \"Hey Juno\""
                  JunoMicMode.EXECUTING -> "Executing in MMS..."
                  JunoMicMode.ERROR -> "Attention Needed"
                  JunoMicMode.IDLE -> "Ready • Say \"Hey Mike\" or \"Hey Juno\""
                },
              style = MaterialTheme.typography.labelSmall,
              color = orbColor,
            )
          }
        }

        Surface(
          shape = RoundedCornerShape(12.dp),
          color = Color(0xFF10B981).copy(alpha = 0.16f),
          modifier = Modifier.border(1.dp, Color(0xFF10B981).copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
        ) {
          Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.PrivacyTip, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text("No Audio Saved", style = MaterialTheme.typography.labelSmall, color = Color(0xFF34D399))
          }
        }
      }

      // Permission Card if RECORD_AUDIO not yet granted
      if (!junoState.hasMicPermission) {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = Color(0xFFF59E0B).copy(alpha = 0.15f),
          modifier = Modifier.fillMaxWidth().border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Microphone Permission Required", style = MaterialTheme.typography.titleSmall, color = Color.White)
              Text(
                "Grant mic access only for voice commands & wake word. Audio is never recorded to disk.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f),
              )
            }
            Spacer(Modifier.width(8.dp))
            Button(
              onClick = {
                pendingActionAfterPerm = "listen"
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
              },
              modifier = Modifier.testTag("juno_grant_mic_btn"),
            ) {
              Text("Allow")
            }
          }
        }
      }

      // Tap-to-Speak & Stop Listening Controls
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
          onClick = {
            if (!junoState.hasMicPermission) {
              pendingActionAfterPerm = "listen"
              micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            } else if (isListening) {
              onStopListen()
            } else {
              onStartListen()
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = orbColor),
          modifier = Modifier.weight(1f).height(50.dp).testTag("juno_listen_btn"),
        ) {
          Icon(
            imageVector = if (isListening) Icons.Rounded.MicOff else Icons.Rounded.Mic,
            contentDescription = null,
          )
          Spacer(Modifier.width(8.dp))
          Text(if (isListening) "Listening..." else "Tap & Speak")
        }

        OutlinedButton(
          onClick = onStopListen,
          modifier = Modifier.height(50.dp).testTag("juno_stop_btn"),
        ) {
          Icon(Icons.Rounded.Stop, contentDescription = "Stop listening", tint = Color(0xFFF43F5E))
          Spacer(Modifier.width(4.dp))
          Text("Stop", color = Color.White)
        }
      }

      // Honest Transcript + Execution Outcome Card
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF121A2F),
        modifier = Modifier.fillMaxWidth().border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp)),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          if (junoState.lastTranscript.isNotBlank()) {
            Text(
              text = "Heard: \"${junoState.lastTranscript}\"",
              style = MaterialTheme.typography.labelMedium,
              color = Color(0xFF93C5FD),
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            if (junoState.lastActionSucceeded == true) {
              Icon(Icons.Rounded.CheckCircle, contentDescription = "Succeeded", tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
            } else if (junoState.lastActionSucceeded == false) {
              Icon(Icons.Rounded.ErrorOutline, contentDescription = "Failed", tint = Color(0xFFF43F5E), modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
            }
            Text(
              text = junoState.lastStatusMessage,
              style = MaterialTheme.typography.bodyMedium,
              color = Color.White,
              modifier = Modifier.testTag("juno_status_text"),
            )
          }
        }
      }

      // Background "Hey Juno" Wake Standby Toggle & Spoken Reply Toggle
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF121A2F),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Hands-Free Wake Mic (\"Hey Mike\" / \"Hey Juno\")", style = MaterialTheme.typography.titleSmall, color = Color.White)
              Text(
                "Say \"Hey Mike, hands-free mode\" or \"Hey Juno, play music\" anytime",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.68f),
              )
            }
            Switch(
              checked = junoState.backgroundWakeEnabled,
              onCheckedChange = { wantEnable ->
                if (wantEnable && !junoState.hasMicPermission) {
                  pendingActionAfterPerm = "wake"
                  micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                  onToggleBackgroundWake(wantEnable)
                }
              },
              modifier = Modifier.testTag("juno_wake_switch"),
            )
          }
          Spacer(Modifier.height(4.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Voice Confirmation Replies", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
            Switch(checked = junoState.isVoiceReplyEnabled, onCheckedChange = onToggleVoiceReply)
          }
        }
      }

      // Language Selector (English / Bengali / Hindi)
      Text("Recognition Language", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        JunoLanguageOption.entries.forEach { opt ->
          FilterChip(
            selected = junoState.languageOption == opt,
            onClick = { onSelectLanguage(opt) },
            label = { Text(opt.label) },
          )
        }
      }

      // Direct Command Input + Quick Multilingual Test/Shortcut Chips
      OutlinedTextField(
        value = typedCommand,
        onValueChange = { typedCommand = it },
        label = { Text("Type or test command (En / বাংলা / हिन्दी)") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(
          onSend = {
            if (typedCommand.isNotBlank()) {
              onSubmitCommand(typedCommand)
              typedCommand = ""
            }
          }
        ),
        trailingIcon = {
          IconButton(
            onClick = {
              if (typedCommand.isNotBlank()) {
                onSubmitCommand(typedCommand)
                typedCommand = ""
              }
            },
            modifier = Modifier.testTag("juno_send_cmd_btn"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Run command", tint = Color(0xFF38BDF8))
          }
        },
        modifier = Modifier.fillMaxWidth().testTag("juno_cmd_input"),
      )

      Text("Try Real Commands", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
      LazyRow(
        contentPadding = PaddingValues(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(SAMPLE_COMMANDS) { sample ->
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFF1E293B),
            modifier = Modifier.clickable { onSubmitCommand(sample) },
          ) {
            Text(
              text = sample,
              style = MaterialTheme.typography.labelSmall,
              color = Color.White,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
          }
        }
      }

      Spacer(Modifier.height(10.dp))
    }
  }
}
