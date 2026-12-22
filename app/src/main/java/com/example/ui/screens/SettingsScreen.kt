package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.ai.GgufInspection
import com.example.data.ai.InstalledGgufModel
import com.example.data.ai.ModelInstallProgress
import com.example.data.db.AiProviderEntity
import com.example.data.db.PrivacyAuditEntity
import com.example.data.sync.WebDavConfig
import com.example.ui.components.LocalGgufInstallerCard
import com.example.ui.components.StatusPill
import com.example.ui.components.WebDavSyncCard
import com.example.ui.state.ReaderAppearance
import com.example.ui.state.ReaderAppearanceStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
  isDarkTheme: Boolean,
  appearance: ReaderAppearance = ReaderAppearance(),
  providers: List<AiProviderEntity>,
  auditLogs: List<PrivacyAuditEntity>,
  ggufInspection: Pair<String, GgufInspection>?,
  deviceRamMb: Long = 8_192L,
  installedModels: List<InstalledGgufModel> = emptyList(),
  activeModelId: String? = null,
  modelInstallProgress: ModelInstallProgress = ModelInstallProgress(),
  availableStorageBytes: Long = 0L,
  webDavConfig: WebDavConfig = WebDavConfig(),
  webDavBusy: Boolean = false,
  onToggleDarkTheme: () -> Unit,
  onUpdateAppearance: ((ReaderAppearance) -> ReaderAppearance) -> Unit = {},
  onExportThemeJson: () -> Unit = {},
  onImportThemeClick: () -> Unit = {},
  onSaveProvider: (AiProviderEntity, String?) -> Unit,
  onTestProvider: (AiProviderEntity) -> Unit,
  onExportAnnotations: (String) -> Unit,
  onExportEncryptedBackup: (String) -> Unit,
  onRestoreBackupClick: () -> Unit,
  onSaveWebDavConfig: (serverUrl: String, username: String, password: String?, remoteFileName: String) -> Unit = { _, _, _, _ -> },
  onTestWebDavConnection: () -> Unit = {},
  onUploadBackupToWebDav: (String) -> Unit = {},
  onPullBackupFromWebDav: (String) -> Unit = {},
  onInspectGgufClick: () -> Unit,
  onInstallGgufFileClick: () -> Unit = {},
  onDownloadGgufUrl: (url: String, displayName: String, expectedSha256: String) -> Unit = { _, _, _ -> },
  onCancelModelInstall: () -> Unit = {},
  onSelectActiveModel: (String) -> Unit = {},
  onDeleteInstalledModel: (InstalledGgufModel) -> Unit = {},
  onClearPrivacyLogs: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var editingProvider by remember { mutableStateOf<AiProviderEntity?>(null) }
  var showBackupDialog by remember { mutableStateOf(false) }
  var showThemeEditorDialog by remember { mutableStateOf(false) }

  val totalOutboundBytes = remember(auditLogs) { auditLogs.filter { !it.isLocal }.sumOf { it.bytesSent } }
  val cloudCalls = remember(auditLogs) { auditLogs.count { !it.isLocal } }
  val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

  LazyColumn(
    modifier = modifier.fillMaxSize().widthIn(max = 760.dp),
    contentPadding = PaddingValues(20.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Text("Settings & Privacy", style = MaterialTheme.typography.displayLarge)
      Text("Zero telemetry. API keys stored in hardware-backed Android Keystore.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    // Privacy Dashboard Card
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().testTag("privacy_dashboard_card"),
      ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Text("Privacy Dashboard", style = MaterialTheme.typography.titleLarge)
          }
          Text(
            "External requests logged: $cloudCalls • Outbound payload: $totalOutboundBytes bytes • Ads: None • Accounts: None",
            style = MaterialTheme.typography.bodyMedium,
          )
          if (auditLogs.isNotEmpty()) {
            OutlinedButton(onClick = onClearPrivacyLogs, modifier = Modifier.testTag("clear_privacy_logs_button")) {
              Text("Clear Audit Log")
            }
          }
        }
      }
    }

    // Appearance Toggle
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(16.dp).fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.DarkMode, contentDescription = null)
            Text("Dark App Theme", style = MaterialTheme.typography.titleMedium)
          }
          Switch(checked = isDarkTheme, onCheckedChange = { onToggleDarkTheme() }, modifier = Modifier.testTag("dark_theme_switch"))
        }
      }
    }

    // Reader Theme Editor & JSON Import/Export
    item {
      val bgPreview = remember(appearance.effectiveBgHex) {
        runCatching { Color(android.graphics.Color.parseColor(appearance.effectiveBgHex)) }.getOrDefault(Color(0xFFFBF7EF))
      }
      val fgPreview = remember(appearance.effectiveFgHex) {
        runCatching { Color(android.graphics.Color.parseColor(appearance.effectiveFgHex)) }.getOrDefault(Color(0xFF1E1C18))
      }
      val accentPreview = remember(appearance.effectiveAccentHex) {
        runCatching { Color(android.graphics.Color.parseColor(appearance.effectiveAccentHex)) }.getOrDefault(Color(0xFF1E4D45))
      }
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("reader_theme_editor_card"),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Outlined.Palette, contentDescription = null)
              Text("Reader Theme Editor", style = MaterialTheme.typography.titleMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              listOf(bgPreview, fgPreview, accentPreview).forEach { swatch ->
                Box(
                  modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                )
              }
            }
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Use custom hex colors", style = MaterialTheme.typography.bodyMedium)
              Text(
                "${appearance.effectiveBgHex} • ${appearance.effectiveFgHex} • ${appearance.effectiveAccentHex}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = appearance.useCustomColors,
              onCheckedChange = { enabled -> onUpdateAppearance { it.copy(useCustomColors = enabled) } },
              modifier = Modifier.testTag("custom_theme_switch"),
            )
          }
          Button(
            onClick = { showThemeEditorDialog = true },
            modifier = Modifier.fillMaxWidth().testTag("edit_custom_theme_button"),
          ) {
            Text("Edit Custom Colors")
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = onExportThemeJson,
              modifier = Modifier.weight(1f).testTag("export_theme_json_button"),
            ) { Text("Export .JSON") }
            OutlinedButton(
              onClick = onImportThemeClick,
              modifier = Modifier.weight(1f).testTag("import_theme_json_button"),
            ) { Text("Import .JSON") }
          }
        }
      }
    }

    // Export & Encrypted Backup
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Download, contentDescription = null)
            Text("Export & Encrypted Backup", style = MaterialTheme.typography.titleMedium)
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onExportAnnotations("MD") }, modifier = Modifier.weight(1f)) { Text("Notes .MD") }
            OutlinedButton(onClick = { onExportAnnotations("TXT") }, modifier = Modifier.weight(1f)) { Text("Notes .TXT") }
            OutlinedButton(onClick = { onExportAnnotations("JSON") }, modifier = Modifier.weight(1f)) { Text("JSON") }
          }
          Button(
            onClick = { showBackupDialog = true },
            modifier = Modifier.fillMaxWidth().testTag("encrypted_backup_button"),
          ) {
            Icon(Icons.Outlined.Lock, contentDescription = null)
            Spacer(Modifier.padding(4.dp))
            Text("Create AES-256-GCM Backup")
          }
          OutlinedButton(
            onClick = onRestoreBackupClick,
            modifier = Modifier.fillMaxWidth().testTag("restore_backup_button"),
          ) {
            Text("Restore Encrypted Backup")
          }
        }
      }
    }

    // WebDAV Encrypted Backup Sync
    item {
      WebDavSyncCard(
        config = webDavConfig,
        isBusy = webDavBusy,
        onSaveConfig = onSaveWebDavConfig,
        onTestConnection = onTestWebDavConnection,
        onUploadEncryptedBackup = onUploadBackupToWebDav,
        onDownloadAndPreviewRestore = onPullBackupFromWebDav,
      )
    }

    // Local GGUF Model Installer & Manager
    item {
      LocalGgufInstallerCard(
        installedModels = installedModels,
        activeModelId = activeModelId,
        progress = modelInstallProgress,
        availableStorageBytes = availableStorageBytes,
        onInstallLocalFileClick = onInstallGgufFileClick,
        onDownloadUrl = onDownloadGgufUrl,
        onCancelInstall = onCancelModelInstall,
        onSelectActiveModel = onSelectActiveModel,
        onDeleteModel = onDeleteInstalledModel,
      )
    }

    // Local GGUF Model Compatibility Inspector
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Local GGUF Model Inspector", style = MaterialTheme.typography.titleMedium)
          Text(
            "Verify a local .gguf header and check RAM headroom (for llama.cpp backend scheduled once Rust NDK integration lands).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedButton(
            onClick = onInspectGgufClick,
            modifier = Modifier.fillMaxWidth().testTag("inspect_gguf_button"),
          ) {
            Text("Inspect Local .gguf File")
          }
          ggufInspection?.let { (name, info) ->
            Card(
              colors = CardDefaults.cardColors(
                containerColor = if (info.fitsComfortably) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
              ),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.labelLarge)
                Text("GGUF v${info.version} • ${info.tensorCount} tensors • ${info.metadataKvCount} metadata keys", style = MaterialTheme.typography.labelSmall)
                Text(
                  "File: ${info.fileSizeMb} MB • Est. RAM (4K ctx): ${info.estimatedRamMb} MB / ${info.deviceRamMb} MB device • ${if (info.fitsComfortably) "Comfortable fit" else "Tight RAM"}",
                  style = MaterialTheme.typography.bodyMedium,
                )
              }
            }
          }
        }
      }
    }

    // Recommended Compact GGUF Models & Hyoukan Reference
    item {
      val context = androidx.compose.ui.platform.LocalContext.current
      val openUrl: (String) -> Unit = { url ->
        runCatching {
          val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
          context.startActivity(intent)
        }
      }
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("recommended_gguf_card"),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Recommended GGUF Models", style = MaterialTheme.typography.titleMedium)
          Text(
            "Curated multilingual & translation models sized for your device (~${deviceRamMb} MB RAM). Weights are never bundled — open Hugging Face to inspect licenses & download, or load via Ollama / local llama.cpp.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          com.example.data.ai.RecommendedGgufCatalog.models.forEach { m ->
            val fit = com.example.data.ai.RecommendedGgufCatalog.evaluateRamFit(m.estimatedRamMb, deviceRamMb)
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(m.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                  StatusPill(
                    text = fit.label,
                    isLocal = fit == com.example.data.ai.RamFitStatus.COMFORTABLE,
                  )
                }
                Text(
                  "${m.family} • ${m.quantization} • ~${m.approxFileMb} MB file / ~${m.estimatedRamMb} MB RAM",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(m.bestFor, style = MaterialTheme.typography.bodySmall)
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(m.languagesNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                  TextButton(
                    onClick = { openUrl(m.referenceUrl) },
                    modifier = Modifier.testTag("open_gguf_ref_${m.id}"),
                  ) {
                    Text("Hugging Face")
                  }
                }
              }
            }
          }
          Text("Ecosystem Reference (Local llama.cpp Readers)", style = MaterialTheme.typography.titleSmall)
          com.example.data.ai.RecommendedGgufCatalog.ecosystemReferences.forEach { ref ->
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(ref.name, style = MaterialTheme.typography.labelLarge)
                Text(ref.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(
                  onClick = { openUrl(ref.url) },
                  modifier = Modifier.testTag("open_eco_ref_${ref.id}"),
                ) {
                  Text("View on GitHub")
                }
              }
            }
          }
        }
      }
    }

    // Providers List
    item {
      Text("AI, OpenCode & Translation Providers", style = MaterialTheme.typography.titleMedium)
    }
    items(providers, key = { it.id }) { p ->
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(p.displayName, style = MaterialTheme.typography.titleMedium)
            StatusPill(text = if (p.isLocal) "Local" else "Cloud", isLocal = p.isLocal)
          }
          Text("${p.endpointUrl} • Model: ${p.modelName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Text(
            "Key: ${if (p.hasSecretKey) "Stored in Keystore" else "Not set"} • Status: ${p.lastTestStatus}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { editingProvider = p }, modifier = Modifier.weight(1f).testTag("edit_provider_${p.id}")) {
              Text("Configure")
            }
            Button(onClick = { onTestProvider(p) }, modifier = Modifier.weight(1f).testTag("test_provider_${p.id}")) {
              Text("Test")
            }
          }
        }
      }
    }

    if (auditLogs.isNotEmpty()) {
      item { Text("Recent Network Activity Log", style = MaterialTheme.typography.titleMedium) }
      items(auditLogs.take(20), key = { it.id }) { log ->
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("${log.providerLabel} • ${log.task}", style = MaterialTheme.typography.labelLarge)
              Text("${dateFmt.format(Date(log.timestampMs))} • ${log.bytesSent}B • ${log.status}", style = MaterialTheme.typography.labelSmall)
            }
            StatusPill(text = if (log.isLocal) "Local" else "External", isLocal = log.isLocal)
          }
        }
      }
    }
  }

  editingProvider?.let { p ->
    var endpoint by remember(p.id) { mutableStateOf(p.endpointUrl) }
    var model by remember(p.id) { mutableStateOf(p.modelName) }
    var secret by remember(p.id) { mutableStateOf("") }
    var enabled by remember(p.id) { mutableStateOf(p.isEnabled) }
    AlertDialog(
      onDismissRequest = { editingProvider = null },
      title = { Text("Configure ${p.displayName}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = endpoint, onValueChange = { endpoint = it }, label = { Text("Endpoint URL") }, modifier = Modifier.fillMaxWidth())
          OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Model ID") }, modifier = Modifier.fillMaxWidth())
          OutlinedTextField(
            value = secret,
            onValueChange = { secret = it },
            label = {
              Text(
                if (p.adapterType == "OPENCODE_LOCAL") "Server Password (OPENCODE_SERVER_PASSWORD)"
                else "API Key (leave blank to keep existing)"
              )
            },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().testTag("provider_secret_input"),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Enable provider")
            Switch(checked = enabled, onCheckedChange = { enabled = it })
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onSaveProvider(
              p.copy(endpointUrl = endpoint.trim(), modelName = model.trim(), isEnabled = enabled),
              secret.takeIf { it.isNotBlank() },
            )
            editingProvider = null
          },
          modifier = Modifier.testTag("save_provider_button"),
        ) { Text("Save") }
      },
      dismissButton = { TextButton(onClick = { editingProvider = null }) { Text("Cancel") } },
    )
  }

  if (showBackupDialog) {
    var passphrase by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showBackupDialog = false },
      title = { Text("Encrypted Backup (AES-256-GCM)") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Enter a passphrase (minimum 6 characters). Backups are never uploaded automatically.")
          OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it },
            label = { Text("Backup passphrase") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().testTag("backup_passphrase_input"),
          )
        }
      },
      confirmButton = {
        Button(
          enabled = passphrase.length >= 6,
          onClick = {
            onExportEncryptedBackup(passphrase)
            showBackupDialog = false
          },
          modifier = Modifier.testTag("confirm_backup_button"),
        ) { Text("Save File") }
      },
      dismissButton = { TextButton(onClick = { showBackupDialog = false }) { Text("Cancel") } },
    )
  }

  if (showThemeEditorDialog) {
    var bgHex by remember(appearance.customBgHex) { mutableStateOf(appearance.customBgHex) }
    var fgHex by remember(appearance.customFgHex) { mutableStateOf(appearance.customFgHex) }
    var accentHex by remember(appearance.customAccentHex) { mutableStateOf(appearance.customAccentHex) }

    val bgValid = ReaderAppearanceStore.isValidHexColor(bgHex)
    val fgValid = ReaderAppearanceStore.isValidHexColor(fgHex)
    val accentValid = ReaderAppearanceStore.isValidHexColor(accentHex)
    val allValid = bgValid && fgValid && accentValid

    val previewBg = if (bgValid) runCatching { Color(android.graphics.Color.parseColor(bgHex.trim())) }.getOrDefault(Color(0xFFFBF7EF)) else Color(0xFFFBF7EF)
    val previewFg = if (fgValid) runCatching { Color(android.graphics.Color.parseColor(fgHex.trim())) }.getOrDefault(Color(0xFF1E1C18)) else Color(0xFF1E1C18)
    val previewAccent = if (accentValid) runCatching { Color(android.graphics.Color.parseColor(accentHex.trim())) }.getOrDefault(Color(0xFF1E4D45)) else Color(0xFF1E4D45)

    AlertDialog(
      onDismissRequest = { showThemeEditorDialog = false },
      title = { Text("Custom Reader Colors") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(previewBg)
              .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
              .padding(14.dp),
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text("Chapter I", style = MaterialTheme.typography.titleMedium, color = previewAccent)
              Text("The reader typography preview adjusts immediately.", style = MaterialTheme.typography.bodyMedium, color = previewFg)
            }
          }
          OutlinedTextField(
            value = bgHex,
            onValueChange = { bgHex = it },
            label = { Text("Background (#RRGGBB)") },
            isError = !bgValid,
            supportingText = if (!bgValid) { { Text("Use #RRGGBB hex format") } } else null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("custom_bg_hex_input"),
          )
          OutlinedTextField(
            value = fgHex,
            onValueChange = { fgHex = it },
            label = { Text("Text Color (#RRGGBB)") },
            isError = !fgValid,
            supportingText = if (!fgValid) { { Text("Use #RRGGBB hex format") } } else null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("custom_fg_hex_input"),
          )
          OutlinedTextField(
            value = accentHex,
            onValueChange = { accentHex = it },
            label = { Text("Accent Color (#RRGGBB)") },
            isError = !accentValid,
            supportingText = if (!accentValid) { { Text("Use #RRGGBB hex format") } } else null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("custom_accent_hex_input"),
          )
        }
      },
      confirmButton = {
        Button(
          enabled = allValid,
          onClick = {
            onUpdateAppearance {
              it.copy(
                useCustomColors = true,
                customBgHex = bgHex.trim().uppercase(),
                customFgHex = fgHex.trim().uppercase(),
                customAccentHex = accentHex.trim().uppercase(),
              )
            }
            showThemeEditorDialog = false
          },
          modifier = Modifier.testTag("save_custom_theme_button"),
        ) { Text("Save Theme") }
      },
      dismissButton = {
        TextButton(onClick = { showThemeEditorDialog = false }) { Text("Cancel") }
      },
    )
  }
}
