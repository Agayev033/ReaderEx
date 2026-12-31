package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.sync.CloudOAuthConfig
import com.example.data.sync.KoReaderConfig
import com.example.data.sync.OAuthCloudProvider
import com.example.data.sync.S3SyncConfig
import com.example.ui.state.LocalAppStrings

private enum class SyncTab(val label: String) {
  KOREADER("KOReader"),
  S3("S3 / R2"),
  CLOUD_OAUTH("Drive / OneDrive"),
}

@Composable
fun MultiCloudSyncCard(
  koReaderConfig: KoReaderConfig,
  s3Config: S3SyncConfig,
  oAuthConfig: CloudOAuthConfig,
  syncBusy: Boolean,
  onSaveKoReader: (url: String, user: String, pass: String?) -> Unit,
  onTestKoReader: (registerIfMissing: Boolean) -> Unit,
  onSaveS3: (endpoint: String, bucket: String, region: String, key: String, accessKey: String, secretKey: String?) -> Unit,
  onUploadS3: (passphrase: String) -> Unit,
  onPullS3: (passphrase: String) -> Unit,
  onSaveOAuthClientIds: (driveId: String, oneDriveId: String) -> Unit,
  onConnectOAuth: (OAuthCloudProvider) -> Unit,
  onUploadOAuth: (OAuthCloudProvider, passphrase: String) -> Unit,
  onPullOAuth: (OAuthCloudProvider, passphrase: String) -> Unit,
) {
  val appStrings = LocalAppStrings.current
  var activeTab by remember { mutableStateOf(SyncTab.KOREADER) }
  var pendingPassAction by remember { mutableStateOf<Pair<String, (String) -> Unit>?>(null) }

  pendingPassAction?.let { (title, action) ->
    var pass by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { pendingPassAction = null },
      title = { Text(title) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Backups are encrypted with AES-256-GCM before leaving your device.", style = MaterialTheme.typography.bodyMedium)
          OutlinedTextField(
            value = pass,
            onValueChange = { pass = it },
            label = { Text("Backup Passphrase") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("multicloud_passphrase_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = { action(pass); pendingPassAction = null },
          enabled = pass.length >= 6,
          modifier = Modifier.testTag("multicloud_passphrase_confirm"),
        ) { Text("Proceed") }
      },
      dismissButton = { TextButton(onClick = { pendingPassAction = null }) { Text(appStrings.libraryCancel) } },
    )
  }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth().testTag("multicloud_sync_card"),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Text(appStrings.settingsCloudSyncTitle, style = MaterialTheme.typography.titleMedium)
        }
        StatusPill(text = "Opt-In", isLocal = false)
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SyncTab.entries.forEach { tab ->
          FilterChip(
            selected = activeTab == tab,
            onClick = { activeTab = tab },
            label = { Text(tab.label) },
            modifier = Modifier.testTag("sync_tab_${tab.name.lowercase()}"),
          )
        }
      }

      when (activeTab) {
        SyncTab.KOREADER -> {
          var url by remember(koReaderConfig.serverUrl) { mutableStateOf(koReaderConfig.serverUrl) }
          var user by remember(koReaderConfig.username) { mutableStateOf(koReaderConfig.username) }
          var pass by remember { mutableStateOf("") }
          OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Server URL (sync.koreader.rocks or self-hosted)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("koreader_url_input"),
          )
          OutlinedTextField(
            value = user,
            onValueChange = { user = it },
            label = { Text("Username") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("koreader_user_input"),
          )
          OutlinedTextField(
            value = pass,
            onValueChange = { pass = it },
            label = { Text(if (koReaderConfig.hasPassword) "Password (saved in Keystore)" else "Password") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("koreader_pass_input"),
          )
          Text("Status: ${koReaderConfig.lastStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { onSaveKoReader(url, user, pass.takeIf { it.isNotEmpty() }); pass = "" },
              modifier = Modifier.weight(1f).testTag("koreader_save_button"),
            ) { Text(appStrings.vocabSave) }
            Button(
              onClick = { onTestKoReader(true) },
              enabled = !syncBusy && user.isNotBlank(),
              modifier = Modifier.weight(1f).testTag("koreader_auth_button"),
            ) { Text("Auth / Register") }
          }
        }

        SyncTab.S3 -> {
          var endpoint by remember(s3Config.endpointUrl) { mutableStateOf(s3Config.endpointUrl) }
          var bucket by remember(s3Config.bucket) { mutableStateOf(s3Config.bucket) }
          var region by remember(s3Config.region) { mutableStateOf(s3Config.region) }
          var objKey by remember(s3Config.objectKey) { mutableStateOf(s3Config.objectKey) }
          var accessKey by remember(s3Config.accessKeyId) { mutableStateOf(s3Config.accessKeyId) }
          var secretKey by remember { mutableStateOf("") }

          OutlinedTextField(
            value = endpoint,
            onValueChange = { endpoint = it },
            label = { Text("S3 Endpoint (HTTPS / R2 / MinIO)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("s3_endpoint_input"),
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = bucket,
              onValueChange = { bucket = it },
              label = { Text("Bucket") },
              singleLine = true,
              modifier = Modifier.weight(1f).testTag("s3_bucket_input"),
            )
            OutlinedTextField(
              value = region,
              onValueChange = { region = it },
              label = { Text("Region") },
              singleLine = true,
              modifier = Modifier.weight(1f).testTag("s3_region_input"),
            )
          }
          OutlinedTextField(
            value = objKey,
            onValueChange = { objKey = it },
            label = { Text("Object Key") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = accessKey,
            onValueChange = { accessKey = it },
            label = { Text("Access Key ID") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("s3_access_input"),
          )
          OutlinedTextField(
            value = secretKey,
            onValueChange = { secretKey = it },
            label = { Text(if (s3Config.hasSecretKey) "Secret Access Key (saved in Keystore)" else "Secret Access Key") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("s3_secret_input"),
          )
          Text("Status: ${s3Config.lastStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { onSaveS3(endpoint, bucket, region, objKey, accessKey, secretKey.takeIf { it.isNotEmpty() }); secretKey = "" },
              modifier = Modifier.weight(1f).testTag("s3_save_button"),
            ) { Text(appStrings.vocabSave) }
            Button(
              onClick = { pendingPassAction = "Encrypt & Upload to S3" to onUploadS3 },
              enabled = !syncBusy && endpoint.isNotBlank() && bucket.isNotBlank(),
              modifier = Modifier.weight(1f).testTag("s3_upload_button"),
            ) { Text("Upload") }
            OutlinedButton(
              onClick = { pendingPassAction = "Pull & Decrypt from S3" to onPullS3 },
              enabled = !syncBusy && endpoint.isNotBlank() && bucket.isNotBlank(),
              modifier = Modifier.weight(1f).testTag("s3_pull_button"),
            ) { Text("Pull") }
          }
        }

        SyncTab.CLOUD_OAUTH -> {
          var driveId by remember(oAuthConfig.driveClientId) { mutableStateOf(oAuthConfig.driveClientId) }
          var oneDriveId by remember(oAuthConfig.oneDriveClientId) { mutableStateOf(oAuthConfig.oneDriveClientId) }
          Text(
            "Uses OAuth2 PKCE to AppData folders only. Redirect URI: com.aistudio.openreader.vqmkzr:/oauth2redirect",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = driveId,
            onValueChange = { driveId = it },
            label = { Text("Google Drive OAuth Client ID") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("oauth_drive_id_input"),
          )
          OutlinedTextField(
            value = oneDriveId,
            onValueChange = { oneDriveId = it },
            label = { Text("Microsoft OneDrive App Client ID") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("oauth_onedrive_id_input"),
          )
          OutlinedButton(
            onClick = { onSaveOAuthClientIds(driveId, oneDriveId) },
            modifier = Modifier.fillMaxWidth().testTag("oauth_save_ids_button"),
          ) { Text(appStrings.vocabSave) }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = { onConnectOAuth(OAuthCloudProvider.GOOGLE_DRIVE) },
              enabled = driveId.isNotBlank(),
              modifier = Modifier.weight(1f).testTag("oauth_connect_drive"),
            ) { Text(if (oAuthConfig.driveConnected) "Re-Auth Drive" else "Connect Drive") }
            Button(
              onClick = { onConnectOAuth(OAuthCloudProvider.ONEDRIVE) },
              enabled = oneDriveId.isNotBlank(),
              modifier = Modifier.weight(1f).testTag("oauth_connect_onedrive"),
            ) { Text(if (oAuthConfig.oneDriveConnected) "Re-Auth OneDrive" else "Connect OneDrive") }
          }
          if (oAuthConfig.driveConnected) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { pendingPassAction = "Upload Backup to Google Drive" to { pass -> onUploadOAuth(OAuthCloudProvider.GOOGLE_DRIVE, pass) } },
                enabled = !syncBusy,
                modifier = Modifier.weight(1f),
              ) { Text("Upload Drive") }
              OutlinedButton(
                onClick = { pendingPassAction = "Pull Backup from Google Drive" to { pass -> onPullOAuth(OAuthCloudProvider.GOOGLE_DRIVE, pass) } },
                enabled = !syncBusy,
                modifier = Modifier.weight(1f),
              ) { Text("Pull Drive") }
            }
          }
          if (oAuthConfig.oneDriveConnected) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { pendingPassAction = "Upload Backup to OneDrive" to { pass -> onUploadOAuth(OAuthCloudProvider.ONEDRIVE, pass) } },
                enabled = !syncBusy,
                modifier = Modifier.weight(1f),
              ) { Text("Upload OneDrive") }
              OutlinedButton(
                onClick = { pendingPassAction = "Pull Backup from OneDrive" to { pass -> onPullOAuth(OAuthCloudProvider.ONEDRIVE, pass) } },
                enabled = !syncBusy,
                modifier = Modifier.weight(1f),
              ) { Text("Pull OneDrive") }
            }
          }
          Text("Status: ${oAuthConfig.lastStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
      }
    }
  }
}
