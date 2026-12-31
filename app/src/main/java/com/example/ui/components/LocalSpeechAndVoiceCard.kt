package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.ai.LocalModelManager
import com.example.data.audio.CuratedVoiceModel
import com.example.data.audio.InstalledVoicePack
import com.example.data.audio.LocalVoiceCatalog
import com.example.data.audio.NativeSherpaBridge
import com.example.data.audio.OfflineVoiceInfo
import com.example.data.audio.SpeechEndpointConfig
import com.example.data.audio.TtsEngineMode
import com.example.ui.state.LocalAppStrings

@Composable
fun LocalSpeechAndVoiceCard(
  speechConfig: SpeechEndpointConfig,
  hasAzureKey: Boolean,
  offlineVoices: List<OfflineVoiceInfo>,
  selectedOfflineVoice: String,
  installedVoicePacks: List<InstalledVoicePack>,
  voiceDownloadProgress: Pair<String, Float>?, // label to 0..1
  isRecordingAsr: Boolean,
  lastTranscript: String,
  onSaveSpeechConfig: (SpeechEndpointConfig, azureKey: String?) -> Unit,
  onSelectOfflineVoice: (String) -> Unit,
  onDownloadVoicePack: (CuratedVoiceModel) -> Unit,
  onDeleteVoicePack: (InstalledVoicePack) -> Unit,
  onToggleAsrRecording: () -> Unit,
) {
  val context = LocalContext.current
  var localTtsUrl by remember(speechConfig.localTtsUrl) { mutableStateOf(speechConfig.localTtsUrl) }
  var localTtsVoice by remember(speechConfig.localTtsVoice) { mutableStateOf(speechConfig.localTtsVoice) }
  var openaiVoice by remember(speechConfig.openaiTtsVoice) { mutableStateOf(speechConfig.openaiTtsVoice) }
  var azureRegion by remember(speechConfig.azureRegion) { mutableStateOf(speechConfig.azureRegion) }
  var azureVoice by remember(speechConfig.azureVoice) { mutableStateOf(speechConfig.azureVoice) }
  var azureKey by remember { mutableStateOf("") }
  var localAsrUrl by remember(speechConfig.localAsrUrl) { mutableStateOf(speechConfig.localAsrUrl) }
  var localAsrModel by remember(speechConfig.localAsrModel) { mutableStateOf(speechConfig.localAsrModel) }
  var permissionError by remember { mutableStateOf<String?>(null) }

  val micPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      permissionError = null
      onToggleAsrRecording()
    } else {
      permissionError = "Microphone permission is needed to test Parakeet / Whisper dictation."
    }
  }

  val appStrings = LocalAppStrings.current
  ComfortSectionCard(modifier = Modifier.testTag("speech_voice_studio_card")) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.weight(1f).padding(end = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(Icons.Outlined.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Text(appStrings.settingsSpeechTitle, style = MaterialTheme.typography.titleMedium)
        }
        StatusPill(
          text = if (speechConfig.ttsEngine == TtsEngineMode.DEVICE_OFFLINE || speechConfig.ttsEngine == TtsEngineMode.LOCAL_NEURAL_HTTP) "Local Ready" else "Cloud TTS",
          isLocal = speechConfig.ttsEngine == TtsEngineMode.DEVICE_OFFLINE || speechConfig.ttsEngine == TtsEngineMode.LOCAL_NEURAL_HTTP,
        )
      }

      Text(
        NativeSherpaBridge.runtimeStatusLabel(),
        style = MaterialTheme.typography.labelSmall,
        color = if (NativeSherpaBridge.isAvailable()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text("Active Narration Engine", style = MaterialTheme.typography.labelLarge)
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TtsEngineMode.entries.chunked(2).forEach { pair ->
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { mode ->
              FilterChip(
                selected = speechConfig.ttsEngine == mode,
                onClick = { onSaveSpeechConfig(speechConfig.copy(ttsEngine = mode), null) },
                label = { Text(mode.label, maxLines = 1) },
                modifier = Modifier.weight(1f).testTag("tts_engine_${mode.name.lowercase()}"),
              )
            }
          }
        }
      }

      when (speechConfig.ttsEngine) {
        TtsEngineMode.DEVICE_OFFLINE -> {
          Text(
            "${offlineVoices.size} offline Android voices detected (Google Offline / Sherpa-ONNX TTS / RHVoice / eSpeak-NG).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (offlineVoices.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              offlineVoices.take(4).forEach { v ->
                FilterChip(
                  selected = v.name == selectedOfflineVoice,
                  onClick = { onSelectOfflineVoice(v.name) },
                  label = { Text("${v.languageTag} • ${v.qualityLabel} (${v.name.take(22)})", maxLines = 1) },
                )
              }
            }
          }
        }
        TtsEngineMode.LOCAL_NEURAL_HTTP -> {
          OutlinedTextField(
            value = localTtsUrl,
            onValueChange = { localTtsUrl = it },
            label = { Text("Local Neural TTS URL (Kokoro-FastAPI / Piper HTTP)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("local_tts_url_input"),
          )
          OutlinedTextField(
            value = localTtsVoice,
            onValueChange = { localTtsVoice = it },
            label = { Text("Voice ID (e.g., af_heart, bf_emma, lessac)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        TtsEngineMode.OPENAI_CLOUD -> {
          OutlinedTextField(
            value = openaiVoice,
            onValueChange = { openaiVoice = it },
            label = { Text("OpenAI Voice (alloy, nova, onyx, shimmer, ash)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        TtsEngineMode.AZURE_NEURAL -> {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = azureRegion,
              onValueChange = { azureRegion = it },
              label = { Text("Azure Region") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = azureVoice,
              onValueChange = { azureVoice = it },
              label = { Text("Neural Voice") },
              singleLine = true,
              modifier = Modifier.weight(1.4f),
            )
          }
          OutlinedTextField(
            value = azureKey,
            onValueChange = { azureKey = it },
            label = { Text(if (hasAzureKey) "Azure Speech Key (in Keystore)" else "Azure Speech Key") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }

      Spacer(Modifier.height(4.dp))
      Text("Parakeet / Whisper Local Speech-to-Text (ASR)", style = MaterialTheme.typography.labelLarge)
      OutlinedTextField(
        value = localAsrUrl,
        onValueChange = { localAsrUrl = it },
        label = { Text("Local ASR URL (Parakeet / Whisper HTTP)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("local_asr_url_input"),
      )
      OutlinedTextField(
        value = localAsrModel,
        onValueChange = { localAsrModel = it },
        label = { Text("ASR Model ID (e.g., nvidia/parakeet-tdt-0.6b-v2)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = {
            onSaveSpeechConfig(
              speechConfig.copy(
                localTtsUrl = localTtsUrl,
                localTtsVoice = localTtsVoice,
                openaiTtsVoice = openaiVoice,
                azureRegion = azureRegion,
                azureVoice = azureVoice,
                localAsrUrl = localAsrUrl,
                localAsrModel = localAsrModel,
              ),
              azureKey.takeIf { it.isNotEmpty() },
            )
            azureKey = ""
          },
          modifier = Modifier.weight(1f).testTag("speech_save_config_button"),
        ) { Text(appStrings.vocabSave) }

        Button(
          onClick = {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
              PackageManager.PERMISSION_GRANTED
            if (granted) {
              permissionError = null
              onToggleAsrRecording()
            } else {
              micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
          },
          modifier = Modifier.weight(1f).testTag("parakeet_mic_test_button"),
        ) {
          Icon(
            if (isRecordingAsr) Icons.Outlined.Stop else Icons.Outlined.Mic,
            contentDescription = null,
          )
          Text(if (isRecordingAsr) " Stop & Transcribe" else " Mic Dictation")
        }
      }

      permissionError?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
      }
      if (lastTranscript.isNotBlank()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
          Text("Transcript: $lastTranscript", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(10.dp))
        }
      }

      voiceDownloadProgress?.let { (label, frac) ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Downloading $label…", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
          if (frac in 0f..1f) LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
          else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
      }

      if (installedVoicePacks.isNotEmpty()) {
        Text("Installed Local Voice & Parakeet Packs", style = MaterialTheme.typography.labelLarge)
        installedVoicePacks.forEach { pack ->
          Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Column(modifier = Modifier.weight(1f)) {
                Text(pack.name, style = MaterialTheme.typography.titleSmall)
                Text("${pack.kind.label} • ${LocalModelManager.formatBytes(pack.sizeBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              IconButton(onClick = { onDeleteVoicePack(pack) }) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = appStrings.libraryRemoveBtn)
              }
            }
          }
        }
      }

      Text("Recommended Offline Voice & Parakeet Packs", style = MaterialTheme.typography.labelLarge)
      LocalVoiceCatalog.CURATED_VOICE_MODELS.forEach { item ->
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
          Row(modifier = Modifier.padding(10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1f)) {
              Text(item.name, style = MaterialTheme.typography.titleSmall)
              Text("${item.sizeLabel} • ${item.languages}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
              Text(item.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(
              onClick = { onDownloadVoicePack(item) },
              enabled = voiceDownloadProgress == null,
              modifier = Modifier.testTag("download_voice_${item.id}"),
            ) {
              Icon(Icons.Outlined.Download, contentDescription = null)
              Text(" ${appStrings.ankiGet}")
            }
          }
        }
      }
  }
}
