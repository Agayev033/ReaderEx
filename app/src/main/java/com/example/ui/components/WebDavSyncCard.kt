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
import com.example.data.sync.WebDavConfig
import com.example.ui.state.LocalAppStrings

@Composable
fun WebDavSyncCard(
  config: WebDavConfig,
  isBusy: Boolean,
  onSaveConfig: (serverUrl: String, username: String, password: String?, remoteFileName: String) -> Unit,
  onTestConnection: () -> Unit,
  onUploadEncryptedBackup: (passphrase: String) -> Unit,
  onDownloadAndPreviewRestore: (passphrase: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showConfigDialog by remember { mutableStateOf(false) }
  var showUploadDialog by remember { mutableStateOf(false) }
  var showRestoreDialog by remember { mutableStateOf(false) }
  val isConfigured = config.serverUrl.isNotBlank()

  val appStrings = LocalAppStrings.current
  ComfortSectionCard(modifier = modifier.testTag("webdav_sync_card")) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f).padding(end = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Text(appStrings.settingsWebdavTitle, style = MaterialTheme.typography.titleMedium)
        }
        StatusPill(
          text = if (isConfigured) "Configured" else "Optional",
          isLocal = false,
        )
      }
      Text(
        "Sync AES-256-GCM encrypted notes, highlights, and flashcards to your own Nextcloud, ownCloud, or WebDAV server. Raw books are never uploaded; passwords stay in Android Keystore.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (isConfigured) {
        Text(
          "${config.serverUrl.trimEnd('/')}/${config.remoteFileName}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }
      Text(
        "Password: ${if (config.hasPassword) "Stored in Keystore" else "Not set"} • Status: ${config.lastSyncStatus}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = { showConfigDialog = true },
          enabled = !isBusy,
          modifier = Modifier.weight(1f).testTag("webdav_configure_button"),
        ) { Text("Configure") }
        OutlinedButton(
          onClick = onTestConnection,
          enabled = isConfigured && !isBusy,
          modifier = Modifier.weight(1f).testTag("webdav_test_button"),
        ) { Text("Test") }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
          onClick = { showUploadDialog = true },
          enabled = isConfigured && !isBusy,
          modifier = Modifier.weight(1f).testTag("webdav_upload_button"),
        ) { Text("Upload Backup") }
        OutlinedButton(
          onClick = { showRestoreDialog = true },
          enabled = isConfigured && !isBusy,
          modifier = Modifier.weight(1f).testTag("webdav_restore_button"),
        ) { Text("Pull & Restore") }
      }
  }

  if (showConfigDialog) {
    var url by remember(config.serverUrl) { mutableStateOf(config.serverUrl) }
    var user by remember(config.username) { mutableStateOf(config.username) }
    var pass by remember { mutableStateOf("") }
    var fileName by remember(config.remoteFileName) { mutableStateOf(config.remoteFileName) }
    AlertDialog(
      onDismissRequest = { showConfigDialog = false },
      title = { Text("Configure WebDAV Sync") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("HTTPS WebDAV folder URL") },
            placeholder = { Text("https://cloud.example.com/remote.php/dav/files/user/ReaderEX") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("webdav_url_input"),
          )
          OutlinedTextField(
            value = user,
            onValueChange = { user = it },
            label = { Text("Username") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("webdav_user_input"),
          )
          OutlinedTextField(
            value = pass,
            onValueChange = { pass = it },
            label = { Text("App password (blank keeps saved)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("webdav_password_input"),
          )
          OutlinedTextField(
            value = fileName,
            onValueChange = { fileName = it },
            label = { Text("Remote backup filename") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("webdav_filename_input"),
          )
        }
      },
      confirmButton = {
        Button(
          enabled = url.trim().isNotBlank(),
          onClick = {
            onSaveConfig(url.trim(), user.trim(), pass.takeIf { it.isNotBlank() }, fileName.trim())
            showConfigDialog = false
          },
          modifier = Modifier.testTag("webdav_save_config_button"),
        ) { Text(appStrings.vocabSave) }
      },
      dismissButton = {
        TextButton(onClick = { showConfigDialog = false }) { Text(appStrings.libraryCancel) }
      },
    )
  }

  if (showUploadDialog) {
    var passphrase by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showUploadDialog = false },
      title = { Text("Upload Encrypted Backup") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Enter the passphrase used to AES-256-GCM encrypt this backup before leaving your device.")
          OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it },
            label = { Text("Encryption passphrase (min 6 chars)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("webdav_upload_passphrase_input"),
          )
        }
      },
      confirmButton = {
        Button(
          enabled = passphrase.length >= 6,
          onClick = {
            onUploadEncryptedBackup(passphrase)
            showUploadDialog = false
          },
          modifier = Modifier.testTag("webdav_confirm_upload_button"),
        ) { Text("Encrypt & Upload") }
      },
      dismissButton = {
        TextButton(onClick = { showUploadDialog = false }) { Text(appStrings.libraryCancel) }
      },
    )
  }

  if (showRestoreDialog) {
    var passphrase by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showRestoreDialog = false },
      title = { Text("Pull & Preview Backup") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Downloads ${config.remoteFileName} and decrypts it locally to preview counts before merging.")
          OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it },
            label = { Text("Backup passphrase") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("webdav_restore_passphrase_input"),
          )
        }
      },
      confirmButton = {
        Button(
          enabled = passphrase.length >= 6,
          onClick = {
            onDownloadAndPreviewRestore(passphrase)
            showRestoreDialog = false
          },
          modifier = Modifier.testTag("webdav_confirm_restore_button"),
        ) { Text("Pull & Preview") }
      },
      dismissButton = {
        TextButton(onClick = { showRestoreDialog = false }) { Text(appStrings.libraryCancel) }
      },
    )
  }
}
