package mx.ulew.drivesync.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import mx.ulew.drivesync.R
import mx.ulew.drivesync.domain.model.FolderPair
import mx.ulew.drivesync.domain.model.GoogleAccountInfo
import mx.ulew.drivesync.domain.model.SyncProgress
import mx.ulew.drivesync.domain.model.SyncStatus
import mx.ulew.drivesync.domain.model.SyncSummary

@Composable
fun PairsScreen(
    pairs: List<FolderPair>,
    accounts: List<GoogleAccountInfo>,
    syncProgress: SyncProgress?,
    lastSummary: SyncSummary?,
    onSyncAll: () -> Unit,
    onSyncPair: (Long) -> Unit,
    onAddPair: () -> Unit,
    onEditPair: (Long) -> Unit,
    onTogglePair: (FolderPair, Boolean) -> Unit,
    onDeletePair: (FolderPair) -> Unit,
    onDismissSummary: () -> Unit,
    onOpenAccounts: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<FolderPair?>(null) }
    val isSyncing = syncProgress?.isRunning == true

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Banner with Global Sync Action
            item(key = "header") {
                PairsHeaderCard(
                    pairCount = pairs.size,
                    activeCount = pairs.count { it.enabled },
                    accountCount = accounts.size,
                    isSyncing = isSyncing,
                    onSyncAll = onSyncAll,
                    onAddPair = onAddPair
                )
            }

            // Live Sync Progress Banner
            item(key = "progress") {
                AnimatedVisibility(
                    visible = syncProgress != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    syncProgress?.let { progress ->
                        SyncProgressCard(progress = progress)
                    }
                }
            }

            // Last Sync Summary Banner
            item(key = "summary") {
                AnimatedVisibility(
                    visible = lastSummary != null && !isSyncing,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    lastSummary?.let { summary ->
                        LastSyncSummaryCard(
                            summary = summary,
                            onDismiss = onDismissSummary
                        )
                    }
                }
            }

            if (pairs.isEmpty()) {
                item(key = "empty") {
                    EmptyPairsCard(
                        hasAccounts = accounts.isNotEmpty(),
                        onAddPair = onAddPair,
                        onOpenAccounts = onOpenAccounts
                    )
                }
            } else {
                items(pairs, key = { it.id }) { pair ->
                    FolderPairCard(
                        pair = pair,
                        isSyncingThisPair = syncProgress?.pairId == pair.id && syncProgress.isRunning,
                        isAnySyncRunning = isSyncing,
                        onSyncNow = { onSyncPair(pair.id) },
                        onEdit = { onEditPair(pair.id) },
                        onToggle = { enabled -> onTogglePair(pair, enabled) },
                        onDelete = { pendingDelete = pair }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Eliminar par de sincronización") },
            text = {
                Text("¿Eliminar '${target.name}'? Tus archivos locales y en Google Drive permanecerán intactos.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePair(target)
                        pendingDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_pair_button")
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.editor_cancel))
                }
            }
        )
    }
}

@Composable
private fun PairsHeaderCard(
    pairCount: Int,
    activeCount: Int,
    accountCount: Int,
    isSyncing: Boolean,
    onSyncAll: () -> Unit,
    onAddPair: () -> Unit
) {
    val gradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
        )
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .background(gradient)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.pairs_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "$activeCount/$pairCount pares activos · $accountCount cuenta(s)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onSyncAll,
                    enabled = !isSyncing && activeCount > 0,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sync_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isSyncing) stringResource(R.string.pairs_syncing_now)
                        else stringResource(R.string.pairs_sync_all)
                    )
                }

                FilledTonalButton(
                    onClick = onAddPair,
                    modifier = Modifier.testTag("add_pair_header_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.pairs_add_new))
                }
            }
        }
    }
}

@Composable
private fun SyncProgressCard(progress: SyncProgress) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sync_progress_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Sincronizando: ${progress.pairName}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${progress.completedSteps}/${progress.totalSteps}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            LinearProgressIndicator(
                progress = { progress.fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
            Text(
                text = progress.currentFile,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LastSyncSummaryCard(
    summary: SyncSummary,
    onDismiss: () -> Unit
) {
    val containerColor = when (summary.status) {
        SyncStatus.SUCCESS -> MaterialTheme.colorScheme.primaryContainer
        SyncStatus.PARTIAL -> MaterialTheme.colorScheme.tertiaryContainer
        SyncStatus.ERROR -> MaterialTheme.colorScheme.errorContainer
        SyncStatus.RUNNING -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = when (summary.status) {
        SyncStatus.SUCCESS -> MaterialTheme.colorScheme.onPrimaryContainer
        SyncStatus.PARTIAL -> MaterialTheme.colorScheme.onTertiaryContainer
        SyncStatus.ERROR -> MaterialTheme.colorScheme.onErrorContainer
        SyncStatus.RUNNING -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Resumen · ${summary.pairName}",
                    style = MaterialTheme.typography.titleSmall,
                    color = contentColor
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Subidos: ${summary.uploaded} · Descargados: ${summary.downloaded} · Eliminados: ${summary.deletedLocal + summary.deletedRemote} · Conflictos: ${summary.conflictsResolved}",
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.9f)
                )
                if (summary.errors.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = summary.errors.first(),
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dismiss_summary_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Cerrar resumen",
                    tint = contentColor
                )
            }
        }
    }
}

@Composable
private fun EmptyPairsCard(
    hasAccounts: Boolean,
    onAddPair: () -> Unit,
    onOpenAccounts: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_sync_hero_1797925670822),
                contentDescription = stringResource(R.string.cd_sync_hero),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(MaterialTheme.shapes.medium)
            )
            Text(
                text = stringResource(R.string.pairs_empty_title),
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = stringResource(R.string.pairs_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!hasAccounts) {
                    Button(
                        onClick = onOpenAccounts,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("empty_connect_account_button")
                    ) {
                        Text("Conectar Google")
                    }
                }
                OutlinedButton(
                    onClick = onAddPair,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("empty_add_pair_button")
                ) {
                    Text(stringResource(R.string.pairs_add_new))
                }
            }
        }
    }
}

@Composable
private fun FolderPairCard(
    pair: FolderPair,
    isSyncingThisPair: Boolean,
    isAnySyncRunning: Boolean,
    onSyncNow: () -> Unit,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pair_card_${pair.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top row: Name + Account + Enable switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        imageVector = pair.syncMode.icon(),
                        contentDescription = pair.syncMode.displayTitle(),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(10.dp).size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pair.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = pair.accountEmail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = pair.enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("pair_toggle_${pair.id}")
                )
            }

            // Folder route box
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = pair.localDisplayPath,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = pair.syncMode.directionArrow(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Icon(
                        imageVector = Icons.Default.Cloud,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = pair.remoteFolderName,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Metadata pills row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                InfoPill(text = pair.syncMode.displayTitle())
                InfoPill(
                    text = pair.interval.displayLabel(),
                    icon = Icons.Default.Schedule
                )
                if (pair.wifiOnly) {
                    InfoPill(text = "Wi-Fi", icon = Icons.Default.Wifi)
                }
                if (pair.chargingOnly) {
                    InfoPill(text = "Carga", icon = Icons.Default.BatteryChargingFull)
                }
            }

            // Last sync status + actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val statusIcon = when (pair.lastSyncStatus) {
                    SyncStatus.SUCCESS -> Icons.Default.CheckCircle
                    SyncStatus.PARTIAL -> Icons.Default.WarningAmber
                    SyncStatus.ERROR -> Icons.Default.ErrorOutline
                    else -> Icons.Default.Schedule
                }
                val statusTint = when (pair.lastSyncStatus) {
                    SyncStatus.SUCCESS -> MaterialTheme.colorScheme.secondary
                    SyncStatus.PARTIAL -> MaterialTheme.colorScheme.tertiary
                    SyncStatus.ERROR -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Icon(
                    imageVector = statusIcon,
                    contentDescription = pair.lastSyncStatus?.displayLabel() ?: "Pendiente",
                    tint = statusTint,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = formatTimestamp(pair.lastSyncAtMillis),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    pair.lastSyncSummary?.let { summary ->
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusTint
                        )
                    }
                }

                FilledTonalButton(
                    onClick = onSyncNow,
                    enabled = !isAnySyncRunning,
                    modifier = Modifier.testTag("pair_sync_now_${pair.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isSyncingThisPair) "…" else "Sincronizar")
                }

                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("pair_edit_${pair.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(R.string.pairs_edit)
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("pair_delete_${pair.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = stringResource(R.string.pairs_delete),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoPill(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
