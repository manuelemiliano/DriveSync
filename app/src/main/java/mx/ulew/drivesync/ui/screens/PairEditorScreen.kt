package mx.ulew.drivesync.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import mx.ulew.drivesync.R
import mx.ulew.drivesync.domain.model.ConflictPolicy
import mx.ulew.drivesync.domain.model.DriveFolderNode
import mx.ulew.drivesync.domain.model.FolderPair
import mx.ulew.drivesync.domain.model.GoogleAccountInfo
import mx.ulew.drivesync.domain.model.SyncInterval
import mx.ulew.drivesync.domain.model.SyncMode
import mx.ulew.drivesync.ui.viewmodel.DriveBrowserUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PairEditorScreen(
    existingPair: FolderPair?,
    accounts: List<GoogleAccountInfo>,
    browserState: DriveBrowserUiState,
    onResolveLocalDisplayPath: (android.net.Uri) -> String,
    onOpenDriveBrowser: (accountEmail: String) -> Unit,
    onCloseDriveBrowser: () -> Unit,
    onNavigateIntoDriveFolder: (DriveFolderNode) -> Unit,
    onNavigateUpDriveFolder: () -> Unit,
    onRefreshDriveBrowser: () -> Unit,
    onCreateDriveFolder: (String) -> Unit,
    onSave: (FolderPair) -> Unit,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val defaultAccountEmail = existingPair?.accountEmail
        ?: accounts.firstOrNull { it.isActive }?.email
        ?: accounts.firstOrNull()?.email
        ?: ""

    var name by rememberSaveable(existingPair?.id) { mutableStateOf(existingPair?.name ?: "") }
    var selectedAccount by rememberSaveable(existingPair?.id, defaultAccountEmail) {
        mutableStateOf(defaultAccountEmail)
    }
    var localTreeUri by rememberSaveable(existingPair?.id) {
        mutableStateOf(existingPair?.localTreeUri ?: "")
    }
    var localDisplayPath by rememberSaveable(existingPair?.id) {
        mutableStateOf(existingPair?.localDisplayPath ?: "")
    }
    var remoteFolderId by rememberSaveable(existingPair?.id) {
        mutableStateOf(existingPair?.remoteFolderId ?: "")
    }
    var remoteFolderName by rememberSaveable(existingPair?.id) {
        mutableStateOf(existingPair?.remoteFolderName ?: "")
    }
    var syncMode by rememberSaveable(existingPair?.id) {
        mutableStateOf(existingPair?.syncMode ?: SyncMode.TWO_WAY)
    }
    var conflictPolicy by rememberSaveable(existingPair?.id) {
        mutableStateOf(existingPair?.conflictPolicy ?: ConflictPolicy.NEWEST_WINS)
    }
    var interval by rememberSaveable(existingPair?.id) {
        mutableStateOf(existingPair?.interval ?: SyncInterval.HOURS_1)
    }
    var wifiOnly by rememberSaveable(existingPair?.id) {
        mutableStateOf(existingPair?.wifiOnly ?: true)
    }
    var chargingOnly by rememberSaveable(existingPair?.id) {
        mutableStateOf(existingPair?.chargingOnly ?: false)
    }
    var includeSubfolders by rememberSaveable(existingPair?.id) {
        mutableStateOf(existingPair?.includeSubfolders ?: true)
    }

    // Native SAF Directory Picker with persistent URI permission
    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, takeFlags)
            }
            localTreeUri = treeUri.toString()
            val resolved = onResolveLocalDisplayPath(treeUri)
            localDisplayPath = resolved
            if (name.isBlank()) {
                name = resolved.substringAfterLast("/")
            }
        }
    }

    val canSave = name.isNotBlank() &&
        selectedAccount.isNotBlank() &&
        localTreeUri.isNotBlank() &&
        remoteFolderId.isNotBlank()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            if (existingPair == null) R.string.editor_title_new
                            else R.string.editor_title_edit
                        )
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 700.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Pair Name
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.editor_pair_name_label)) },
                    placeholder = { Text(stringResource(R.string.editor_pair_name_placeholder)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_pair_name_input")
                )

                // Account Selection
                SectionLabel(text = stringResource(R.string.editor_account_section))
                if (accounts.isEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.editor_no_account_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        accounts.forEach { acc ->
                            FilterChip(
                                selected = selectedAccount == acc.email,
                                onClick = { selectedAccount = acc.email },
                                label = { Text(acc.email) },
                                modifier = Modifier.testTag("editor_account_chip_${acc.email}")
                            )
                        }
                    }
                }

                // Local Folder (SAF)
                SectionLabel(text = stringResource(R.string.editor_local_folder_section))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = localDisplayPath.ifBlank {
                                    stringResource(R.string.editor_local_not_selected)
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        OutlinedButton(
                            onClick = { safTreeLauncher.launch(null) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("editor_pick_local_folder_button")
                        ) {
                            Text(stringResource(R.string.editor_pick_local_folder))
                        }
                    }
                }

                // Remote Folder (Google Drive)
                SectionLabel(text = stringResource(R.string.editor_remote_folder_section))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Cloud,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = remoteFolderName.ifBlank {
                                    stringResource(R.string.editor_remote_not_selected)
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        OutlinedButton(
                            onClick = { onOpenDriveBrowser(selectedAccount) },
                            enabled = selectedAccount.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("editor_browse_drive_button")
                        ) {
                            Text(stringResource(R.string.editor_browse_drive))
                        }
                    }
                }

                // 5 Sync Modes
                SectionLabel(text = stringResource(R.string.editor_mode_section))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SyncMode.entries.forEach { mode ->
                        val selected = syncMode == mode
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { syncMode = mode }
                                .testTag("editor_mode_${mode.name.lowercase()}"),
                            shape = MaterialTheme.shapes.medium,
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = mode.icon(),
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.displayTitle(),
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = mode.displayDescription(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = if (selected) Icons.Default.RadioButtonChecked
                                    else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Conflict Policy (especially important for TWO_WAY)
                if (syncMode == SyncMode.TWO_WAY) {
                    SectionLabel(text = stringResource(R.string.editor_conflict_section))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ConflictPolicy.entries.forEach { policy ->
                            FilterChip(
                                selected = conflictPolicy == policy,
                                onClick = { conflictPolicy = policy },
                                label = { Text(policy.displayLabel()) },
                                modifier = Modifier.testTag("editor_conflict_${policy.name.lowercase()}")
                            )
                        }
                    }
                }

                // Schedule & WorkManager Constraints
                SectionLabel(text = stringResource(R.string.editor_schedule_section))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SyncInterval.entries.forEach { option ->
                        FilterChip(
                            selected = interval == option,
                            onClick = { interval = option },
                            label = { Text(option.displayLabel()) },
                            modifier = Modifier.testTag("editor_interval_${option.name.lowercase()}")
                        )
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                        ToggleRow(
                            title = stringResource(R.string.editor_wifi_only),
                            checked = wifiOnly,
                            onCheckedChange = { wifiOnly = it },
                            tag = "editor_wifi_only_switch"
                        )
                        ToggleRow(
                            title = stringResource(R.string.editor_charging_only),
                            checked = chargingOnly,
                            onCheckedChange = { chargingOnly = it },
                            tag = "editor_charging_only_switch"
                        )
                        ToggleRow(
                            title = stringResource(R.string.editor_subfolders),
                            checked = includeSubfolders,
                            onCheckedChange = { includeSubfolders = it },
                            tag = "editor_subfolders_switch"
                        )
                    }
                }

                // Save Button
                Button(
                    onClick = {
                        onSave(
                            FolderPair(
                                id = existingPair?.id ?: 0L,
                                name = name.trim(),
                                accountEmail = selectedAccount,
                                localTreeUri = localTreeUri,
                                localDisplayPath = localDisplayPath,
                                remoteFolderId = remoteFolderId,
                                remoteFolderName = remoteFolderName,
                                syncMode = syncMode,
                                conflictPolicy = conflictPolicy,
                                interval = interval,
                                wifiOnly = wifiOnly,
                                chargingOnly = chargingOnly,
                                includeSubfolders = includeSubfolders,
                                enabled = existingPair?.enabled ?: true,
                                lastSyncAtMillis = existingPair?.lastSyncAtMillis,
                                lastSyncStatus = existingPair?.lastSyncStatus,
                                lastSyncSummary = existingPair?.lastSyncSummary
                            )
                        )
                    },
                    enabled = canSave,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("editor_save_button")
                ) {
                    Text(stringResource(R.string.editor_save))
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    DriveFolderPickerDialog(
        state = browserState,
        onDismiss = onCloseDriveBrowser,
        onNavigateInto = onNavigateIntoDriveFolder,
        onNavigateUp = onNavigateUpDriveFolder,
        onRefresh = onRefreshDriveBrowser,
        onCreateFolder = onCreateDriveFolder,
        onSelectCurrent = { folderId, folderPath ->
            remoteFolderId = folderId
            remoteFolderName = folderPath
            onCloseDriveBrowser()
        }
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}
