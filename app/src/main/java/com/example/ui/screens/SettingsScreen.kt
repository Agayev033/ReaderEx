package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.ai.AndroidDeviceTier
import com.example.data.ai.DeviceSpecProfile
import com.example.data.ai.GgufInspection
import com.example.data.ai.InstalledGgufModel
import com.example.data.ai.LocalModelManager
import com.example.data.ai.ModelInstallProgress
import com.example.data.ai.NativeLlamaBridge
import com.example.data.ai.RecommendedGgufCatalog
import com.example.data.audio.CuratedVoiceModel
import com.example.data.audio.InstalledVoicePack
import com.example.data.audio.OfflineVoiceInfo
import com.example.data.audio.SpeechEndpointConfig
import com.example.data.db.AiProviderEntity
import com.example.data.db.PrivacyAuditEntity
import com.example.data.rust.RustCoreBridge
import com.example.data.sync.CloudOAuthConfig
import com.example.data.sync.KoReaderConfig
import com.example.data.sync.OAuthCloudProvider
import com.example.data.sync.S3SyncConfig
import com.example.data.sync.WebDavConfig
import com.example.ui.components.ComfortSectionCard
import com.example.ui.components.LocalGgufInstallerCard
import com.example.ui.components.LocalSpeechAndVoiceCard
import com.example.ui.components.MultiCloudSyncCard
import com.example.ui.components.SanctuaryHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.WebDavSyncCard
import com.example.ui.state.AppLanguageCatalog
import com.example.ui.state.LocalAppStrings
import com.example.ui.state.ReaderAppearance
import com.example.ui.state.ReaderAppearanceStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SettingsCategory {
  ALL,
  GENERAL,
  AI,
  SPEECH,
  SYNC,
  PRIVACY,
}

@Composable
fun SettingsScreen(
  isDarkTheme: Boolean,
  appLanguageCode: String = AppLanguageCatalog.SYSTEM_CODE,
  appearance: ReaderAppearance = ReaderAppearance(),
  providers: List<AiProviderEntity>,
  auditLogs: List<PrivacyAuditEntity>,
  ggufInspection: Pair<String, GgufInspection>?,
  deviceRamMb: Long = 8_192L,
  deviceSpecProfile: DeviceSpecProfile? = null,
  installedModels: List<InstalledGgufModel> = emptyList(),
  activeModelId: String? = null,
  modelInstallProgress: ModelInstallProgress = ModelInstallProgress(),
  availableStorageBytes: Long = 0L,
  webDavConfig: WebDavConfig = WebDavConfig(),
  webDavBusy: Boolean = false,
  koReaderConfig: KoReaderConfig = KoReaderConfig(),
  s3Config: S3SyncConfig = S3SyncConfig(),
  oAuthConfig: CloudOAuthConfig = CloudOAuthConfig(),
  cloudSyncBusy: Boolean = false,
  speechConfig: SpeechEndpointConfig = SpeechEndpointConfig(),
  hasAzureTtsKey: Boolean = false,
  offlineVoices: List<OfflineVoiceInfo> = emptyList(),
  selectedOfflineVoice: String = "",
  installedVoicePacks: List<InstalledVoicePack> = emptyList(),
  voiceDownloadProgress: Pair<String, Float>? = null,
  isRecordingAsr: Boolean = false,
  lastTranscript: String = "",
  onToggleDarkTheme: () -> Unit,
  onSelectAppLanguage: (String) -> Unit = {},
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
  onSaveKoReader: (url: String, user: String, pass: String?) -> Unit = { _, _, _ -> },
  onTestKoReader: (registerIfMissing: Boolean) -> Unit = {},
  onSaveS3: (endpoint: String, bucket: String, region: String, key: String, accessKey: String, secretKey: String?) -> Unit = { _, _, _, _, _, _ -> },
  onUploadS3: (String) -> Unit = {},
  onPullS3: (String) -> Unit = {},
  onSaveOAuthClientIds: (String, String) -> Unit = { _, _ -> },
  onConnectOAuth: (OAuthCloudProvider) -> Unit = {},
  onUploadOAuth: (OAuthCloudProvider, String) -> Unit = { _, _ -> },
  onPullOAuth: (OAuthCloudProvider, String) -> Unit = { _, _ -> },
  onSaveSpeechConfig: (SpeechEndpointConfig, String?) -> Unit = { _, _ -> },
  onSelectOfflineVoice: (String) -> Unit = {},
  onDownloadVoicePack: (CuratedVoiceModel) -> Unit = {},
  onDeleteVoicePack: (InstalledVoicePack) -> Unit = {},
  onToggleAsrRecording: () -> Unit = {},
  onInspectGgufClick: () -> Unit,
  onInstallGgufFileClick: () -> Unit = {},
  onDownloadGgufUrl: (url: String, displayName: String, expectedSha256: String) -> Unit = { _, _, _ -> },
  onCancelModelInstall: () -> Unit = {},
  onSelectActiveModel: (String) -> Unit = {},
  onActivateGgufForAi: (InstalledGgufModel) -> Unit = { onSelectActiveModel(it.id) },
  onDeleteInstalledModel: (InstalledGgufModel) -> Unit = {},
  onClearPrivacyLogs: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val appStrings = LocalAppStrings.current
  var selectedCategory by remember { mutableStateOf(SettingsCategory.ALL) }
  var editingProvider by remember { mutableStateOf<AiProviderEntity?>(null) }
  var showBackupDialog by remember { mutableStateOf(false) }
  var showThemeEditorDialog by remember { mutableStateOf(false) }

  val totalOutboundBytes = remember(auditLogs) { auditLogs.filter { !it.isLocal }.sumOf { it.bytesSent } }
  val cloudCalls = remember(auditLogs) { auditLogs.count { !it.isLocal } }
  val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

  fun categoryLabel(cat: SettingsCategory): String = when (cat) {
    SettingsCategory.ALL -> appStrings.settingsCatAll
    SettingsCategory.GENERAL -> appStrings.settingsCatGeneral
    SettingsCategory.AI -> appStrings.settingsCatAi
    SettingsCategory.SPEECH -> appStrings.settingsCatSpeech
    SettingsCategory.SYNC -> appStrings.settingsCatSync
    SettingsCategory.PRIVACY -> appStrings.settingsCatPrivacy
  }
  val showGeneral = selectedCategory == SettingsCategory.ALL || selectedCategory == SettingsCategory.GENERAL
  val showAi = selectedCategory == SettingsCategory.ALL || selectedCategory == SettingsCategory.AI
  val showSpeech = selectedCategory == SettingsCategory.ALL || selectedCategory == SettingsCategory.SPEECH
  val showSync = selectedCategory == SettingsCategory.ALL || selectedCategory == SettingsCategory.SYNC
  val showPrivacy = selectedCategory == SettingsCategory.ALL || selectedCategory == SettingsCategory.PRIVACY

  Box(modifier = modifier.fillMaxSize()) {
  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .widthIn(max = 820.dp)
      .align(Alignment.TopCenter),
    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      SanctuaryHeader(
        title = appStrings.settingsTitle,
        subtitle = appStrings.settingsSubtitle,
      )
      Spacer(Modifier.height(10.dp))
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(SettingsCategory.entries) { cat ->
          FilterChip(
            selected = selectedCategory == cat,
            onClick = { selectedCategory = cat },
            label = { Text(categoryLabel(cat)) },
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.testTag("settings_cat_${cat.name.lowercase()}"),
          )
        }
      }
    }

    // Privacy Dashboard Card
    if (showPrivacy) {
      item {
        ComfortSectionCard(
          containerColor = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.testTag("privacy_dashboard_card"),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(appStrings.privacyDashboard, style = MaterialTheme.typography.titleLarge)
          }
          Text(
            "External: $cloudCalls • Payload: $totalOutboundBytes B • ${appStrings.privacyLocalOnly}",
            style = MaterialTheme.typography.bodyMedium,
          )
          if (auditLogs.isNotEmpty()) {
            OutlinedButton(
              onClick = onClearPrivacyLogs,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.testTag("clear_privacy_logs_button"),
            ) {
              Text(appStrings.settingsClearLogs)
            }
          }
        }
      }
    }

    // App Language Selector (24 Default Languages with TR, AZ, RU Essential First)
    if (showGeneral) {
      item {
        ComfortSectionCard(modifier = Modifier.testTag("app_language_card")) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(appStrings.appLanguageTitle, style = MaterialTheme.typography.titleMedium)
          }
          Text(
            appStrings.appLanguageSubtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
              FilterChip(
                selected = appLanguageCode == AppLanguageCatalog.SYSTEM_CODE,
                onClick = { onSelectAppLanguage(AppLanguageCatalog.SYSTEM_CODE) },
                label = { Text(appStrings.followSystemLanguage) },
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("app_lang_system"),
              )
            }
            items(AppLanguageCatalog.languages, key = { it.code }) { lang ->
              FilterChip(
                selected = appLanguageCode == lang.code,
                onClick = { onSelectAppLanguage(lang.code) },
                label = { Text("${lang.nativeName} (${lang.englishName})") },
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("app_lang_${lang.code}"),
              )
            }
          }
        }
      }

      // Appearance Toggle
      item {
        ComfortSectionCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              modifier = Modifier.weight(1f).padding(end = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(Icons.Outlined.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Column {
                Text(appStrings.darkAppTheme, style = MaterialTheme.typography.titleMedium)
                Text(
                  appStrings.darkAppThemeDesc,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Switch(checked = isDarkTheme, onCheckedChange = { onToggleDarkTheme() }, modifier = Modifier.testTag("dark_theme_switch"))
          }
        }
      }
    }

    // Reader Theme Editor & JSON Import/Export
    if (showGeneral) {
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
        ComfortSectionCard(modifier = Modifier.testTag("reader_theme_editor_card")) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Outlined.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Text(appStrings.settingsReaderTheme, style = MaterialTheme.typography.titleMedium)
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
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.weight(1f).testTag("export_theme_json_button"),
            ) { Text("Export .JSON") }
            OutlinedButton(
              onClick = onImportThemeClick,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.weight(1f).testTag("import_theme_json_button"),
            ) { Text("Import .JSON") }
          }
        }
      }
    }

    // Export & Encrypted Backup
    if (showSync) {
      item {
        ComfortSectionCard {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(appStrings.settingsBackupTitle, style = MaterialTheme.typography.titleMedium)
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onExportAnnotations("MD") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) { Text("Notes .MD") }
            OutlinedButton(onClick = { onExportAnnotations("TXT") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) { Text("Notes .TXT") }
            OutlinedButton(onClick = { onExportAnnotations("JSON") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) { Text("JSON") }
          }
          Button(
            onClick = { showBackupDialog = true },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("encrypted_backup_button"),
          ) {
            Icon(Icons.Outlined.Lock, contentDescription = null)
            Spacer(Modifier.padding(4.dp))
            Text("AES-256-GCM")
          }
          OutlinedButton(
            onClick = onRestoreBackupClick,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("restore_backup_button"),
          ) {
            Text(appStrings.vocabImport)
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

      // Multi-Cloud & KOReader Progress Sync
      item {
        MultiCloudSyncCard(
          koReaderConfig = koReaderConfig,
          s3Config = s3Config,
          oAuthConfig = oAuthConfig,
          syncBusy = cloudSyncBusy,
          onSaveKoReader = onSaveKoReader,
          onTestKoReader = onTestKoReader,
          onSaveS3 = onSaveS3,
          onUploadS3 = onUploadS3,
          onPullS3 = onPullS3,
          onSaveOAuthClientIds = onSaveOAuthClientIds,
          onConnectOAuth = onConnectOAuth,
          onUploadOAuth = onUploadOAuth,
          onPullOAuth = onPullOAuth,
        )
      }
    }

    // Local Neural TTS, Voice Packs & Parakeet / Whisper ASR
    if (showSpeech) {
      item {
        LocalSpeechAndVoiceCard(
          speechConfig = speechConfig,
          hasAzureKey = hasAzureTtsKey,
          offlineVoices = offlineVoices,
          selectedOfflineVoice = selectedOfflineVoice,
          installedVoicePacks = installedVoicePacks,
          voiceDownloadProgress = voiceDownloadProgress,
          isRecordingAsr = isRecordingAsr,
          lastTranscript = lastTranscript,
          onSaveSpeechConfig = onSaveSpeechConfig,
          onSelectOfflineVoice = onSelectOfflineVoice,
          onDownloadVoicePack = onDownloadVoicePack,
          onDeleteVoicePack = onDeleteVoicePack,
          onToggleAsrRecording = onToggleAsrRecording,
        )
      }
    }

    // Native Rust & llama.cpp Bridge Status
    if (showAi) {
      item {
        ComfortSectionCard(modifier = Modifier.testTag("native_runtime_card")) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("On-Device Native Engine Status", style = MaterialTheme.typography.titleMedium)
          }
          Text(NativeLlamaBridge.runtimeStatusLabel(), style = MaterialTheme.typography.bodySmall)
          Text(RustCoreBridge.statusSummary(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }

    // Local GGUF Model Installer & Manager
    if (showAi) {
      item {
      LocalGgufInstallerCard(
        installedModels = installedModels,
        activeModelId = activeModelId,
        progress = modelInstallProgress,
        availableStorageBytes = availableStorageBytes,
        nativeRuntimeAvailable = NativeLlamaBridge.isAvailable(),
        onInstallLocalFileClick = onInstallGgufFileClick,
        onDownloadUrl = onDownloadGgufUrl,
        onCancelInstall = onCancelModelInstall,
        onSelectActiveModel = onSelectActiveModel,
        onActivateForAi = onActivateGgufForAi,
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
            "Verify any local .gguf file header and measure 4K-context RAM usage against your device.",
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

    // Device Specs Profile + Direct-Downloadable GGUF Catalog
    item {
      val context = androidx.compose.ui.platform.LocalContext.current
      val spec = remember(deviceSpecProfile, deviceRamMb, availableStorageBytes) {
        deviceSpecProfile ?: RecommendedGgufCatalog.inspectDeviceSpecs(context, deviceRamMb, availableStorageBytes)
      }
      val primaryPick = remember(spec) { RecommendedGgufCatalog.primaryRecommendation(spec) }
      var selectedTierFilter by remember { mutableStateOf<String>("FOR_ME") }
      val openUrl: (String) -> Unit = { url ->
        runCatching {
          val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
          context.startActivity(intent)
        }
      }
      val displayedModels = remember(selectedTierFilter, spec) {
        when (selectedTierFilter) {
          "FOR_ME" -> RecommendedGgufCatalog.recommendModelsForDevice(spec)
          "ENTRY" -> RecommendedGgufCatalog.models.filter { it.deviceTier == AndroidDeviceTier.ENTRY_4GB }
          "MID" -> RecommendedGgufCatalog.models.filter { it.deviceTier == AndroidDeviceTier.MID_6_8GB }
          "FLAGSHIP" -> RecommendedGgufCatalog.models.filter { it.deviceTier == AndroidDeviceTier.FLAGSHIP_12GB }
          else -> RecommendedGgufCatalog.models
        }
      }
        ComfortSectionCard(modifier = Modifier.testTag("recommended_gguf_card")) {
          Text(appStrings.settingsGgufTitle, style = MaterialTheme.typography.titleMedium)
          Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("device_spec_recommendation_card"),
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text("${appStrings.settingsGgufRecommended}: ${spec.deviceTier.label}", style = MaterialTheme.typography.titleSmall)
              Text(
                "RAM: ${spec.ramMb} MB • CPU: ${spec.cpuCores} cores (${spec.primaryAbi}) • Vulkan GPU: ${if (spec.hasVulkanGpu) "Yes" else "No"} • Free: ${LocalModelManager.formatBytes(spec.freeStorageBytes)}",
                style = MaterialTheme.typography.labelSmall,
              )
              Text("Recommended Backend: ${spec.recommendedBackend}", style = MaterialTheme.typography.bodySmall)
              Text(spec.deviceTier.hardwareSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
              Text(
                "Top Pick for This Device: ${primaryPick.name} (${primaryPick.quantization}, ~${primaryPick.approxFileMb} MB)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
              )
              Button(
                onClick = { onDownloadGgufUrl(primaryPick.directDownloadUrl, primaryPick.name, "") },
                enabled = !modelInstallProgress.isActive,
                modifier = Modifier.fillMaxWidth().testTag("download_top_pick_gguf"),
              ) {
                Icon(Icons.Outlined.Download, contentDescription = null)
                Text(" Download & Prepare ${primaryPick.name}")
              }
            }
          }

          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val filters = listOf(
              "FOR_ME" to "Best for This Phone",
              "ALL" to "All (${RecommendedGgufCatalog.models.size})",
              "ENTRY" to "3–4 GB RAM",
              "MID" to "6–8 GB RAM",
              "FLAGSHIP" to "12+ GB RAM",
            )
            items(filters) { (key, label) ->
              FilterChip(
                selected = selectedTierFilter == key,
                onClick = { selectedTierFilter = key },
                label = { Text(label) },
                modifier = Modifier.testTag("gguf_tier_${key.lowercase()}"),
              )
            }
          }

          displayedModels.forEach { m ->
            val fit = RecommendedGgufCatalog.evaluateRamFit(m.estimatedRamMb, spec.ramMb)
            val installedCopy = installedModels.firstOrNull {
              it.sourceUrl == m.directDownloadUrl || it.displayName.equals(m.name, ignoreCase = true)
            }
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth().testTag("recommended_gguf_item_${m.id}"),
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(m.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                  StatusPill(
                    text = if (installedCopy != null) "Downloaded" else fit.label,
                    isLocal = installedCopy != null || fit == com.example.data.ai.RamFitStatus.COMFORTABLE,
                  )
                }
                Text(
                  "${m.deviceTier.label} • ${m.quantization} • ~${m.approxFileMb} MB file / ~${m.estimatedRamMb} MB RAM (min ${m.minRamMb / 1024} GB)",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Backend: ${m.recommendedBackend}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(m.bestFor, style = MaterialTheme.typography.bodySmall)
                Text(m.languagesNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  if (installedCopy != null) {
                    Button(
                      onClick = { onActivateGgufForAi(installedCopy) },
                      shape = RoundedCornerShape(14.dp),
                      modifier = Modifier.weight(1f).testTag("use_gguf_${m.id}"),
                    ) {
                      Text(if (installedCopy.id == activeModelId) appStrings.settingsGgufActiveAi else appStrings.settingsGgufUseAi)
                    }
                  } else {
                    Button(
                      onClick = { onDownloadGgufUrl(m.directDownloadUrl, m.name, "") },
                      enabled = !modelInstallProgress.isActive,
                      shape = RoundedCornerShape(14.dp),
                      modifier = Modifier.weight(1f).testTag("download_gguf_${m.id}"),
                    ) {
                      Icon(Icons.Outlined.Download, contentDescription = null)
                      Text(" ${appStrings.settingsGgufDownload} (${m.approxFileMb} MB)")
                    }
                  }
                  TextButton(
                    onClick = { openUrl(m.referenceUrl) },
                    modifier = Modifier.testTag("open_gguf_ref_${m.id}"),
                  ) {
                    Text("Repo")
                  }
                }
              }
            }
          }
          Text("Ecosystem Reference (Local llama.cpp Readers)", style = MaterialTheme.typography.titleSmall)
          RecommendedGgufCatalog.ecosystemReferences.forEach { ref ->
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

    // Providers List
    item {
      Text(appStrings.settingsAiProviders, style = MaterialTheme.typography.titleMedium)
    }
    items(providers, key = { it.id }) { p ->
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
            OutlinedButton(onClick = { editingProvider = p }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).testTag("edit_provider_${p.id}")) {
              Text("Configure")
            }
            Button(onClick = { onTestProvider(p) }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).testTag("test_provider_${p.id}")) {
              Text("Test")
            }
          }
        }
      }
    }
    }

    if (showPrivacy && auditLogs.isNotEmpty()) {
      item { Text(appStrings.privacyDashboard, style = MaterialTheme.typography.titleMedium) }
      items(auditLogs.take(20), key = { it.id }) { log ->
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(14.dp).fillMaxWidth(),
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
      dismissButton = { TextButton(onClick = { showBackupDialog = false }) { Text(appStrings.libraryCancel) } },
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
