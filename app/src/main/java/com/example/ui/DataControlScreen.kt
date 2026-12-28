package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BackupRecord
import com.example.data.ImageModelOption
import com.example.data.SkyroLanguage
import com.example.data.TextModelOption
import com.example.data.UserProfile
import com.example.media.MediaUtils
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun DataControlScreen(
    viewModel: MainViewModel,
    onOpenDrawer: () -> Unit,
    onNavigateBack: () -> Unit,
    onDataDeletedSignOut: () -> Unit
) {
    BackHandler(onBack = onNavigateBack)

    val context = LocalContext.current
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val backupsState by viewModel.backupsState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusyBackup.collectAsStateWithLifecycle()
    val profile = (profileState as? StreamState.Success)?.data ?: UserProfile(userId = viewModel.currentUserId)

    var showDeleteConfirm by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.writeExportToUri(uri)
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.restoreBackupFromUri(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Filled.Menu, contentDescription = "Open menu")
            }
            Text(
                text = "Data & Control",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(start = 6.dp)
            )
            Spacer(modifier = Modifier.weight(1f))
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(end = 16.dp)
                        .size(20.dp),
                    strokeWidth = 2.dp
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 760.dp)
                .align(Alignment.CenterHorizontally)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Storage Transparency
            ControlSectionCard(title = "Where your data is stored") {
                KeyValueLine("Firebase Project", "gen-lang-client-0042309361")
                KeyValueLine("Firestore Database", viewModel.databaseId)
                KeyValueLine("Your Account Path", "users/${viewModel.currentUserId}")
                KeyValueLine("Local Media & Auto-Backup", "App-private files/ (media/, backups/)")
                Text(
                    text = "Only your authenticated Google account can read or write your collections under Firestore Security Rules. No API keys are embedded in the APK.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            // 2. Backup, Export & Restore
            ControlSectionCard(title = "Backup, Export & Restore") {
                ToggleRow(
                    title = "Automatic local backups",
                    subtitle = "Periodically updates skyro_auto_backup.json in background",
                    checked = profile.autoBackup,
                    onCheckedChange = { viewModel.updatePreferences(autoBackup = it) }
                )

                Spacer(Modifier.height(8.dp))

                Button(
                    onClick = { viewModel.createManualBackup() },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_backup_button")
                ) {
                    Icon(Icons.Filled.Backup, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Create Manual Backup Snapshot")
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            viewModel.prepareJsonExport {
                                exportLauncher.launch("skyro_backup_${System.currentTimeMillis()}.json")
                            }
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_json_button")
                    ) {
                        Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Export JSON")
                    }
                    OutlinedButton(
                        onClick = { restoreLauncher.launch(arrayOf("application/json")) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("restore_json_button")
                    ) {
                        Icon(Icons.Filled.Restore, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Restore")
                    }
                }

                val autoFile = remember(backupsState) { viewModel.getLocalAutoBackupFile() }
                if (autoFile != null) {
                    OutlinedButton(
                        onClick = {
                            if (!MediaUtils.shareFile(context, autoFile, "application/json", "Share SKYRO auto-backup")) {
                                viewModel.showMessage("Unable to share backup file on this device.")
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Share latest auto-backup (${MediaUtils.formatBytes(autoFile.length())})")
                    }
                }
            }

            // 3. AI Agent, Voice & Model Controls
            ControlSectionCard(title = "AI Services & Models") {
                ToggleRow(
                    title = "Smart AI Agent routing",
                    subtitle = "Automatically selects chat, image, video, or PDF tools",
                    checked = profile.agentMode,
                    onCheckedChange = { viewModel.updatePreferences(agentMode = it) }
                )
                ToggleRow(
                    title = "Auto-speak AI replies",
                    subtitle = "Uses Android TextToSpeech in your selected language",
                    checked = profile.autoSpeak,
                    onCheckedChange = { viewModel.updatePreferences(autoSpeak = it) }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 6.dp))

                Text("Voice & Chat Language", style = MaterialTheme.typography.labelLarge)
                SkyroLanguage.entries.forEach { lang ->
                    RadioSelectRow(
                        label = lang.label,
                        selected = profile.preferredLanguage == lang.code,
                        onSelect = { viewModel.updatePreferences(preferredLanguage = lang.code) }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 6.dp))

                Text("Text & Multimodal Model", style = MaterialTheme.typography.labelLarge)
                TextModelOption.entries.forEach { opt ->
                    RadioSelectRow(
                        label = opt.label,
                        subtitle = opt.tier,
                        selected = profile.textModel == opt.modelId,
                        onSelect = { viewModel.updatePreferences(textModel = opt.modelId) }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 6.dp))

                Text("Image Generation / Edit Model", style = MaterialTheme.typography.labelLarge)
                ImageModelOption.entries.forEach { opt ->
                    RadioSelectRow(
                        label = opt.label,
                        subtitle = opt.tier,
                        selected = profile.imageModel == opt.modelId,
                        onSelect = { viewModel.updatePreferences(imageModel = opt.modelId) }
                    )
                }
            }

            // 4. Service Billing & Credentials Transparency
            ControlSectionCard(title = "Service Billing Status") {
                BillingRow("Gemini Chat, Vision, PDF & Agent", "Free tier (Firebase AI Logic)", StatusSuccess)
                BillingRow("Firestore Sync & Google Sign-In", "Spark free tier / Blaze", StatusSuccess)
                BillingRow("Image Gen & Edit (Nano Banana)", "Blaze pay-as-you-go required", StatusWarning)
                BillingRow("Mobile Number OTP (SMS)", "Not enabled — configure in Console", StatusWarning)
                BillingRow("Cloud Video Gen & FFmpeg Edits", "External paid backend required", StatusWarning)
            }

            // 5. Privacy & Consent
            ControlSectionCard(title = "Privacy & Ownership") {
                ToggleRow(
                    title = "Allow future AI training consent",
                    subtitle = "Off by default. SKYRO never sells your data or trains on private chats without consent.",
                    checked = profile.trainingConsent,
                    onCheckedChange = { viewModel.updatePreferences(trainingConsent = it) }
                )

                Spacer(Modifier.height(6.dp))

                Button(
                    onClick = { showDeleteConfirm = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("delete_all_data_button")
                ) {
                    Icon(Icons.Filled.DeleteForever, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Delete All My Data")
                }
            }

            // 6. Backup History Log
            ControlSectionCard(title = "Backup & Export History") {
                when (val bState = backupsState) {
                    is StreamState.Loading -> Text("Loading history…", style = MaterialTheme.typography.bodySmall)
                    is StreamState.Error -> Text(bState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    is StreamState.Success -> {
                        if (bState.data.isEmpty()) {
                            Text(
                                text = "No backups recorded yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            bState.data.take(15).forEach { rec ->
                                BackupHistoryRow(rec)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Delete all SKYRO data?") },
            text = {
                Text("This permanently deletes all your chats, messages, saved projects, backup logs, profile settings, and local cached media/backups. Export a JSON backup first if you want a copy.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteAllUserData(onComplete = onDataDeletedSignOut)
                    }
                ) {
                    Text("Delete permanently", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ControlSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun KeyValueLine(key: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = key, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun RadioSelectRow(
    label: String,
    subtitle: String? = null,
    selected: Boolean,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect() }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun BillingRow(service: String, status: String, statusColor: androidx.compose.ui.graphics.Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = service,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = status,
            style = MaterialTheme.typography.labelSmall,
            color = statusColor
        )
    }
}

@Composable
private fun BackupHistoryRow(record: BackupRecord) {
    val formatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val timeLabel = record.createdAt?.toDate()?.let { formatter.format(it) } ?: "Pending…"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = record.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground)
            Text(text = timeLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = "${record.type.label} · ${record.chatCount} chats, ${record.messageCount} msgs, ${record.projectCount} projects · ${MediaUtils.formatBytes(record.sizeBytes)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (record.checksum.isNotBlank()) {
            Text(
                text = "SHA-256: ${record.checksum.take(16)}…",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), modifier = Modifier.padding(top = 6.dp))
    }
}
