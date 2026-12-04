package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.data.local.TrackEntity
import com.example.media.JsonSongParser

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JsonPlayDialog(
  currentQueue: List<TrackEntity>,
  onDismiss: () -> Unit,
  onPlayJson: (String, Boolean) -> String?, // rawJson, forceHandsFree -> error or null
) {
  val context = LocalContext.current
  val clipboard = LocalClipboardManager.current
  var jsonText by remember { mutableStateOf(JsonSongParser.samplePlayableJson(currentQueue)) }
  var openInHandsFree by remember { mutableStateOf(true) }
  var errorText by remember { mutableStateOf<String?>(null) }

  val filePicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) {
        val loaded =
          runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
          }.getOrNull()
        if (!loaded.isNullOrBlank()) {
          jsonText = loaded
          errorText = null
        } else {
          errorText = "Unable to read selected JSON file"
        }
      }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("JSON Play Song & Lock-Screen Mode") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          "Paste a song/playlist JSON or load a .json file. Supports \"title\", \"artist\", \"url\", \"visualizer\", \"weather\", \"handsFree\", and \"touchLock\".",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilterChip(
            selected = false,
            onClick = {
              jsonText = JsonSongParser.lockScreenHandsFreePresetJson()
              errorText = null
            },
            label = { Text("Demo Lock JSON") },
          )
          if (currentQueue.isNotEmpty()) {
            FilterChip(
              selected = false,
              onClick = {
                jsonText = JsonSongParser.exportQueueToJson(currentQueue.take(10), visualizerSceneIndex = 1, handsFreeMode = true)
                errorText = null
              },
              label = { Text("Current Queue") },
            )
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          OutlinedButton(
            onClick = { filePicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Pick .json")
          }
          OutlinedButton(
            onClick = {
              clipboard.setText(AnnotatedString(jsonText))
            },
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Copy JSON")
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Open in Lock-Screen Hands-Free", style = MaterialTheme.typography.labelMedium)
          Switch(checked = openInHandsFree, onCheckedChange = { openInHandsFree = it })
        }
        OutlinedTextField(
          value = jsonText,
          onValueChange = {
            jsonText = it
            errorText = null
          },
          label = { Text("Song / Hands-Free JSON") },
          textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
          minLines = 7,
          maxLines = 12,
          modifier = Modifier.fillMaxWidth().testTag("json_song_input"),
        )
        if (!errorText.isNullOrBlank()) {
          Text(
            text = errorText.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
        Spacer(Modifier.height(2.dp))
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val err = onPlayJson(jsonText, openInHandsFree)
          if (err == null) {
            onDismiss()
          } else {
            errorText = err
          }
        },
        modifier = Modifier.testTag("json_play_confirm_btn"),
      ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("Play JSON")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}
