package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.InstalledGgufModel
import com.example.data.ai.LocalModelManager
import com.example.data.ai.ModelInstallProgress
import com.example.ui.state.LocalAppStrings

/**
 * Local GGUF Model Installer & Manager UI card.
 * Installs and verifies `.gguf` files inside app-private storage (from device picker or direct HTTPS URL).
 */
@Composable
fun LocalGgufInstallerCard(
  installedModels: List<InstalledGgufModel>,
  activeModelId: String?,
  progress: ModelInstallProgress,
  availableStorageBytes: Long,
  nativeRuntimeAvailable: Boolean = com.example.data.ai.NativeLlamaBridge.isAvailable(),
  onInstallLocalFileClick: () -> Unit,
  onDownloadUrl: (url: String, displayName: String, expectedSha256: String) -> Unit,
  onCancelInstall: () -> Unit,
  onSelectActiveModel: (String) -> Unit,
  onActivateForAi: (InstalledGgufModel) -> Unit = { onSelectActiveModel(it.id) },
  onDeleteModel: (InstalledGgufModel) -> Unit,
  modifier: Modifier = Modifier,
) {
  val appStrings = LocalAppStrings.current
  var showUrlDialog by remember { mutableStateOf(false) }
  var pendingDelete by remember { mutableStateOf<InstalledGgufModel?>(null) }
  val totalInstalledBytes = remember(installedModels) { installedModels.sumOf { it.sizeBytes } }

  ComfortSectionCard(modifier = modifier.testTag("local_gguf_installer_card")) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Local GGUF Model Installer", style = MaterialTheme.typography.titleMedium)
        StatusPill(
          text = "${installedModels.size} installed",
          isLocal = true,
        )
      }
      Text(
        if (nativeRuntimeAvailable) {
          "In-app llama.cpp JNI runtime is active! Downloaded .gguf models run directly offline inside AI Studio and Book Translator."
        } else {
          "Download & SHA-256 verify .gguf weights directly inside the app. In-app neural inference auto-activates once the GitHub NDK build's libreaderex_llama.so is bundled, or connect local llama-server (127.0.0.1:8080)."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        "Models stored: ${LocalModelManager.formatBytes(totalInstalledBytes)} • Free storage: ${LocalModelManager.formatBytes(availableStorageBytes)}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
          onClick = onInstallLocalFileClick,
          enabled = !progress.isActive,
          modifier = Modifier.weight(1f).testTag("install_local_gguf_button"),
        ) {
          Icon(Icons.Outlined.FileOpen, contentDescription = null)
          Text(" Install File", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(
          onClick = { showUrlDialog = true },
          enabled = !progress.isActive,
          modifier = Modifier.weight(1f).testTag("download_gguf_url_button"),
        ) {
          Icon(Icons.Outlined.Download, contentDescription = null)
          Text(" From URL", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }

      if (progress.isActive) {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("gguf_install_progress_card"),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                progress.label.ifBlank { if (progress.isNetworkDownload) "Downloading .gguf…" else "Installing .gguf…" },
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              TextButton(onClick = onCancelInstall, modifier = Modifier.testTag("cancel_gguf_install_button")) {
                Text(appStrings.libraryCancel)
              }
            }
            if (progress.totalBytes > 0L) {
              val frac = (progress.bytesProcessed.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
              LinearProgressIndicator(
                progress = { frac },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
              )
              Text(
                "${LocalModelManager.formatBytes(progress.bytesProcessed)} / ${LocalModelManager.formatBytes(progress.totalBytes)} (${(frac * 100).toInt()}%)",
                style = MaterialTheme.typography.labelSmall,
              )
            } else {
              LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
              )
              Text(
                LocalModelManager.formatBytes(progress.bytesProcessed),
                style = MaterialTheme.typography.labelSmall,
              )
            }
          }
        }
      }

      progress.error?.let { err ->
        Text(
          err,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
      }

      if (installedModels.isNotEmpty()) {
        installedModels.forEach { model ->
          val isActive = model.id == activeModelId
          Card(
            colors = CardDefaults.cardColors(
              containerColor = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("installed_gguf_${model.id}"),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  model.displayName,
                  style = MaterialTheme.typography.titleSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                StatusPill(
                  text = if (model.fitsComfortably) "Fits RAM" else "Tight RAM",
                  isLocal = model.fitsComfortably,
                )
              }
              Text(
                "GGUF v${model.ggufVersion} • ${LocalModelManager.formatBytes(model.sizeBytes)} • Est. ${model.estimatedRamMb} MB RAM • ${model.tensorCount} tensors",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                "SHA-256: ${model.sha256.take(16)}… • ${if (model.sourceType == "HTTPS_DOWNLOAD") "Downloaded" else "Local Import"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                  TextButton(
                    onClick = { onActivateForAi(model) },
                    modifier = Modifier.testTag("activate_gguf_${model.id}"),
                  ) {
                    if (isActive) {
                      Icon(Icons.Outlined.CheckCircle, contentDescription = null)
                      Text(" ${appStrings.settingsGgufActiveAi}")
                    } else {
                      Text(appStrings.settingsGgufUseAi)
                    }
                  }
                }
                IconButton(
                  onClick = { pendingDelete = model },
                  modifier = Modifier.testTag("delete_gguf_${model.id}"),
                ) {
                  Icon(Icons.Outlined.Delete, contentDescription = "Delete ${model.displayName}")
                }
              }
            }
          }
        }
      }
  }

  if (showUrlDialog) {
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var sha by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showUrlDialog = false },
      title = { Text("Download .gguf from HTTPS URL") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            "Paste a direct public HTTPS .gguf file URL (e.g. a resolved Hugging Face download link). Supports resume if cancelled. Logged in Privacy Dashboard.",
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Direct HTTPS .gguf URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("gguf_url_input"),
          )
          OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Display name (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("gguf_name_input"),
          )
          OutlinedTextField(
            value = sha,
            onValueChange = { sha = it },
            label = { Text("Expected SHA-256 (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("gguf_sha_input"),
          )
        }
      },
      confirmButton = {
        Button(
          enabled = url.trim().startsWith("https://", ignoreCase = true),
          onClick = {
            onDownloadUrl(url.trim(), name.trim(), sha.trim())
            showUrlDialog = false
          },
          modifier = Modifier.testTag("confirm_gguf_download_button"),
        ) {
          Text(appStrings.settingsGgufDownload)
        }
      },
      dismissButton = {
        TextButton(onClick = { showUrlDialog = false }) { Text(appStrings.libraryCancel) }
      },
    )
  }

  pendingDelete?.let { model ->
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      title = { Text("Delete installed model?") },
      text = {
        Text("Remove \"${model.displayName}\" (${LocalModelManager.formatBytes(model.sizeBytes)}) from ReaderEX storage?")
      },
      confirmButton = {
        Button(
          onClick = {
            onDeleteModel(model)
            pendingDelete = null
          },
          modifier = Modifier.testTag("confirm_delete_gguf_button"),
        ) { Text(appStrings.libraryRemoveBtn) }
      },
      dismissButton = {
        TextButton(onClick = { pendingDelete = null }) { Text(appStrings.libraryCancel) }
      },
    )
  }
}
