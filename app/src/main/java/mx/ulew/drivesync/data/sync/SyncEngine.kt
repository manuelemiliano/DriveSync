package mx.ulew.drivesync.data.sync

import mx.ulew.drivesync.data.local.FolderPairDao
import mx.ulew.drivesync.data.local.SyncLogDao
import mx.ulew.drivesync.data.local.SyncLogEntity
import mx.ulew.drivesync.data.local.SyncStateDao
import mx.ulew.drivesync.data.local.SyncStateEntity
import mx.ulew.drivesync.data.remote.DriveRepository
import mx.ulew.drivesync.data.saf.SafFileSystem
import mx.ulew.drivesync.domain.model.FolderPair
import mx.ulew.drivesync.domain.model.SyncProgress
import mx.ulew.drivesync.domain.model.SyncStatus
import mx.ulew.drivesync.domain.model.SyncSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Executes folder pair synchronization between SAF local directories and Google Drive v3
 * folders, emitting live progress, updating 3-way Room sync baselines, and logging full audits.
 */
class SyncEngine(
    private val folderPairDao: FolderPairDao,
    private val syncStateDao: SyncStateDao,
    private val syncLogDao: SyncLogDao,
    private val safFileSystem: SafFileSystem,
    private val driveRepository: DriveRepository
) {
    private val syncMutex = Mutex()
    private val _progress = MutableStateFlow<SyncProgress?>(null)
    val progress: StateFlow<SyncProgress?> = _progress.asStateFlow()

    suspend fun syncPair(
        pairId: Long,
        onStepProgress: ((SyncProgress) -> Unit)? = null
    ): SyncSummary = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val pairEntity = folderPairDao.getPairById(pairId)
                ?: return@withLock SyncSummary(
                    pairId = pairId,
                    pairName = "Par #$pairId",
                    status = SyncStatus.ERROR,
                    uploaded = 0,
                    downloaded = 0,
                    deletedLocal = 0,
                    deletedRemote = 0,
                    conflictsResolved = 0,
                    skipped = 0,
                    errors = listOf("No se encontró el par de carpetas solicitado.")
                )
            executePairSync(pairEntity.toDomain(), onStepProgress)
        }
    }

    suspend fun syncAllEnabledPairs(
        onStepProgress: ((SyncProgress) -> Unit)? = null
    ): List<SyncSummary> = withContext(Dispatchers.IO) {
        val enabledPairs = folderPairDao.getEnabledPairs().map { it.toDomain() }
        val summaries = mutableListOf<SyncSummary>()
        for (pair in enabledPairs) {
            summaries.add(
                syncMutex.withLock {
                    executePairSync(pair, onStepProgress)
                }
            )
        }
        summaries
    }

    private suspend fun executePairSync(
        pair: FolderPair,
        onStepProgress: ((SyncProgress) -> Unit)?
    ): SyncSummary {
        val startedAt = System.currentTimeMillis()
        var uploaded = 0
        var downloaded = 0
        var deletedLocal = 0
        var deletedRemote = 0
        var conflictsResolved = 0
        var skipped = 0
        val errors = mutableListOf<String>()
        val auditLines = mutableListOf<String>()

        fun emitProgress(currentFile: String, completed: Int, total: Int, running: Boolean = true) {
            val p = SyncProgress(
                pairId = pair.id,
                pairName = pair.name,
                currentFile = currentFile,
                completedSteps = completed,
                totalSteps = total,
                isRunning = running
            )
            _progress.value = if (running) p else null
            onStepProgress?.invoke(p)
        }

        try {
            emitProgress("Escaneando carpeta local…", 0, 1)
            val localEntries = safFileSystem.scanTree(
                treeUriString = pair.localTreeUri,
                includeSubfolders = pair.includeSubfolders,
                computeMd5 = true
            )

            emitProgress("Escaneando carpeta en Google Drive…", 0, 1)
            val remoteSnapshot = driveRepository.scanFolderTree(
                accountEmail = pair.accountEmail,
                rootFolderId = pair.remoteFolderId,
                includeSubfolders = pair.includeSubfolders
            )
            val remoteEntries = remoteSnapshot.files
            val remoteFolderCache = remoteSnapshot.folderIdsByPath.toMutableMap()

            val baselines = syncStateDao.getStatesForPair(pair.id).associate { state ->
                state.relativePath to BaselineSnapshotMeta(
                    relativePath = state.relativePath,
                    remoteFileId = state.remoteFileId,
                    lastLocalModifiedMillis = state.lastLocalModifiedMillis,
                    lastRemoteModifiedMillis = state.lastRemoteModifiedMillis,
                    lastMd5Checksum = state.lastMd5Checksum,
                    lastSizeBytes = state.lastSizeBytes
                )
            }

            val localMeta = localEntries.mapValues { (_, entry) ->
                FileSnapshotMeta(
                    relativePath = entry.relativePath,
                    modifiedMillis = entry.lastModifiedMillis,
                    sizeBytes = entry.sizeBytes,
                    md5Checksum = entry.md5Checksum
                )
            }
            val remoteMeta = remoteEntries.mapValues { (_, entry) ->
                FileSnapshotMeta(
                    relativePath = entry.relativePath,
                    modifiedMillis = entry.modifiedTimeMillis,
                    sizeBytes = entry.sizeBytes,
                    md5Checksum = entry.md5Checksum,
                    remoteFileId = entry.id
                )
            }

            val operations = SyncDecisionPlanner.plan(
                mode = pair.syncMode,
                conflictPolicy = pair.conflictPolicy,
                localFiles = localMeta,
                remoteFiles = remoteMeta,
                baselines = baselines
            )

            val actionableCount = operations.count { it !is SyncOperation.RecordUnchangedBaseline }
            val totalSteps = actionableCount.coerceAtLeast(1)
            var completedSteps = 0

            for (operation in operations) {
                try {
                    when (operation) {
                        is SyncOperation.RecordUnchangedBaseline -> {
                            skipped++
                            val local = localEntries[operation.relativePath]
                            val remote = remoteEntries[operation.relativePath]
                            if (local != null && remote != null) {
                                syncStateDao.upsertState(
                                    SyncStateEntity(
                                        pairId = pair.id,
                                        relativePath = operation.relativePath,
                                        remoteFileId = remote.id,
                                        lastLocalModifiedMillis = local.lastModifiedMillis,
                                        lastRemoteModifiedMillis = remote.modifiedTimeMillis,
                                        lastMd5Checksum = remote.md5Checksum ?: local.md5Checksum,
                                        lastSizeBytes = local.sizeBytes,
                                        lastSyncedAtMillis = System.currentTimeMillis()
                                    )
                                )
                            }
                        }

                        is SyncOperation.UploadNew -> {
                            val local = localEntries[operation.relativePath] ?: continue
                            emitProgress("Subiendo ${local.relativePath}", completedSteps, totalSteps)
                            val parentRelDir = local.relativePath.substringBeforeLast("/", "")
                            val parentDriveId = driveRepository.ensureRemoteFolderPath(
                                accountEmail = pair.accountEmail,
                                rootFolderId = pair.remoteFolderId,
                                relativeDirPath = parentRelDir,
                                folderCache = remoteFolderCache
                            )
                            val created = driveRepository.uploadNewFile(
                                accountEmail = pair.accountEmail,
                                parentFolderId = parentDriveId,
                                fileName = local.name,
                                mimeType = local.mimeType,
                                modifiedTimeMillis = local.lastModifiedMillis,
                                openStream = { safFileSystem.openInputStream(local.uri) }
                            )
                            syncStateDao.upsertState(
                                SyncStateEntity(
                                    pairId = pair.id,
                                    relativePath = local.relativePath,
                                    remoteFileId = created.id,
                                    lastLocalModifiedMillis = local.lastModifiedMillis,
                                    lastRemoteModifiedMillis = DriveRepository.parseIso8601Millis(created.modifiedTime),
                                    lastMd5Checksum = created.md5Checksum ?: local.md5Checksum,
                                    lastSizeBytes = local.sizeBytes,
                                    lastSyncedAtMillis = System.currentTimeMillis()
                                )
                            )
                            uploaded++
                            completedSteps++
                            auditLines.add("↑ Subido: ${local.relativePath}")
                        }

                        is SyncOperation.UploadUpdate -> {
                            val local = localEntries[operation.relativePath] ?: continue
                            emitProgress("Actualizando en Drive: ${local.relativePath}", completedSteps, totalSteps)
                            val updated = driveRepository.updateExistingFile(
                                accountEmail = pair.accountEmail,
                                fileId = operation.remoteFileId,
                                mimeType = local.mimeType,
                                modifiedTimeMillis = local.lastModifiedMillis,
                                openStream = { safFileSystem.openInputStream(local.uri) }
                            )
                            syncStateDao.upsertState(
                                SyncStateEntity(
                                    pairId = pair.id,
                                    relativePath = local.relativePath,
                                    remoteFileId = updated.id,
                                    lastLocalModifiedMillis = local.lastModifiedMillis,
                                    lastRemoteModifiedMillis = DriveRepository.parseIso8601Millis(updated.modifiedTime),
                                    lastMd5Checksum = updated.md5Checksum ?: local.md5Checksum,
                                    lastSizeBytes = local.sizeBytes,
                                    lastSyncedAtMillis = System.currentTimeMillis()
                                )
                            )
                            uploaded++
                            if (operation.isConflict) conflictsResolved++
                            completedSteps++
                            auditLines.add(
                                if (operation.isConflict) "⚡ Conflicto (local gana): ${local.relativePath}"
                                else "↑ Actualizado: ${local.relativePath}"
                            )
                        }

                        is SyncOperation.DownloadNew, is SyncOperation.DownloadUpdate -> {
                            val remote = remoteEntries[operation.relativePath] ?: continue
                            emitProgress("Descargando ${remote.relativePath}", completedSteps, totalSteps)
                            var writtenLocal: mx.ulew.drivesync.data.saf.LocalFileEntry? = null
                            driveRepository.downloadFileToStream(
                                accountEmail = pair.accountEmail,
                                fileId = remote.id
                            ) { input ->
                                writtenLocal = safFileSystem.writeFile(
                                    treeUriString = pair.localTreeUri,
                                    relativePath = remote.relativePath,
                                    mimeType = remote.mimeType,
                                    inputStream = input
                                )
                            }
                            val savedLocal = writtenLocal
                            if (savedLocal != null) {
                                syncStateDao.upsertState(
                                    SyncStateEntity(
                                        pairId = pair.id,
                                        relativePath = remote.relativePath,
                                        remoteFileId = remote.id,
                                        lastLocalModifiedMillis = savedLocal.lastModifiedMillis,
                                        lastRemoteModifiedMillis = remote.modifiedTimeMillis,
                                        lastMd5Checksum = remote.md5Checksum ?: savedLocal.md5Checksum,
                                        lastSizeBytes = savedLocal.sizeBytes,
                                        lastSyncedAtMillis = System.currentTimeMillis()
                                    )
                                )
                            }
                            downloaded++
                            if (operation.isConflict) conflictsResolved++
                            completedSteps++
                            auditLines.add(
                                if (operation.isConflict) "⚡ Conflicto (Drive gana): ${remote.relativePath}"
                                else "↓ Descargado: ${remote.relativePath}"
                            )
                        }

                        is SyncOperation.ResolveConflictRenameAndDownload -> {
                            val remote = remoteEntries[operation.relativePath] ?: continue
                            emitProgress("Resolviendo conflicto: ${remote.relativePath}", completedSteps, totalSteps)

                            val conflictCopy = safFileSystem.renameConflictCopy(
                                pair.localTreeUri,
                                operation.relativePath
                            )
                            if (conflictCopy != null) {
                                val parentRelDir = conflictCopy.relativePath.substringBeforeLast("/", "")
                                val parentDriveId = driveRepository.ensureRemoteFolderPath(
                                    accountEmail = pair.accountEmail,
                                    rootFolderId = pair.remoteFolderId,
                                    relativeDirPath = parentRelDir,
                                    folderCache = remoteFolderCache
                                )
                                val uploadedConflict = driveRepository.uploadNewFile(
                                    accountEmail = pair.accountEmail,
                                    parentFolderId = parentDriveId,
                                    fileName = conflictCopy.name,
                                    mimeType = conflictCopy.mimeType,
                                    modifiedTimeMillis = conflictCopy.lastModifiedMillis,
                                    openStream = { safFileSystem.openInputStream(conflictCopy.uri) }
                                )
                                syncStateDao.upsertState(
                                    SyncStateEntity(
                                        pairId = pair.id,
                                        relativePath = conflictCopy.relativePath,
                                        remoteFileId = uploadedConflict.id,
                                        lastLocalModifiedMillis = conflictCopy.lastModifiedMillis,
                                        lastRemoteModifiedMillis = DriveRepository.parseIso8601Millis(uploadedConflict.modifiedTime),
                                        lastMd5Checksum = uploadedConflict.md5Checksum ?: conflictCopy.md5Checksum,
                                        lastSizeBytes = conflictCopy.sizeBytes,
                                        lastSyncedAtMillis = System.currentTimeMillis()
                                    )
                                )
                                uploaded++
                            }

                            var downloadedLocal: mx.ulew.drivesync.data.saf.LocalFileEntry? = null
                            driveRepository.downloadFileToStream(
                                accountEmail = pair.accountEmail,
                                fileId = remote.id
                            ) { input ->
                                downloadedLocal = safFileSystem.writeFile(
                                    treeUriString = pair.localTreeUri,
                                    relativePath = remote.relativePath,
                                    mimeType = remote.mimeType,
                                    inputStream = input
                                )
                            }
                            downloadedLocal?.let { saved ->
                                syncStateDao.upsertState(
                                    SyncStateEntity(
                                        pairId = pair.id,
                                        relativePath = remote.relativePath,
                                        remoteFileId = remote.id,
                                        lastLocalModifiedMillis = saved.lastModifiedMillis,
                                        lastRemoteModifiedMillis = remote.modifiedTimeMillis,
                                        lastMd5Checksum = remote.md5Checksum ?: saved.md5Checksum,
                                        lastSizeBytes = saved.sizeBytes,
                                        lastSyncedAtMillis = System.currentTimeMillis()
                                    )
                                )
                            }
                            downloaded++
                            conflictsResolved++
                            completedSteps++
                            auditLines.add("⚡ Conflicto (ambas copias guardadas): ${remote.relativePath}")
                        }

                        is SyncOperation.DeleteLocal -> {
                            emitProgress("Eliminando local: ${operation.relativePath}", completedSteps, totalSteps)
                            safFileSystem.deleteFile(pair.localTreeUri, operation.relativePath)
                            syncStateDao.deleteState(pair.id, operation.relativePath)
                            deletedLocal++
                            completedSteps++
                            auditLines.add("✕ Eliminado local: ${operation.relativePath}")
                        }

                        is SyncOperation.DeleteRemote -> {
                            emitProgress("Enviando a papelera en Drive: ${operation.relativePath}", completedSteps, totalSteps)
                            driveRepository.trashFile(pair.accountEmail, operation.remoteFileId)
                            syncStateDao.deleteState(pair.id, operation.relativePath)
                            deletedRemote++
                            completedSteps++
                            auditLines.add("✕ Eliminado en Drive: ${operation.relativePath}")
                        }
                    }
                } catch (fileError: Exception) {
                    val msg = "${operation.relativePath}: ${fileError.localizedMessage ?: fileError.javaClass.simpleName}"
                    errors.add(msg)
                    auditLines.add("⚠ Error en $msg")
                    completedSteps++
                }
            }
        } catch (fatal: Exception) {
            val msg = fatal.localizedMessage ?: fatal.javaClass.simpleName
            errors.add(msg)
            auditLines.add("⚠ Error general: $msg")
        } finally {
            emitProgress("Finalizado", 1, 1, running = false)
        }

        val finishedAt = System.currentTimeMillis()
        val status = when {
            errors.isEmpty() -> SyncStatus.SUCCESS
            uploaded + downloaded + deletedLocal + deletedRemote > 0 -> SyncStatus.PARTIAL
            else -> SyncStatus.ERROR
        }

        val summary = SyncSummary(
            pairId = pair.id,
            pairName = pair.name,
            status = status,
            uploaded = uploaded,
            downloaded = downloaded,
            deletedLocal = deletedLocal,
            deletedRemote = deletedRemote,
            conflictsResolved = conflictsResolved,
            skipped = skipped,
            errors = errors
        )

        folderPairDao.updateSyncResult(
            pairId = pair.id,
            timestamp = finishedAt,
            status = status,
            summary = summary.toShortText()
        )

        syncLogDao.insertLog(
            SyncLogEntity(
                pairId = pair.id,
                pairName = pair.name,
                accountEmail = pair.accountEmail,
                syncMode = pair.syncMode,
                startedAtMillis = startedAt,
                finishedAtMillis = finishedAt,
                status = status,
                uploadedCount = uploaded,
                downloadedCount = downloaded,
                deletedLocalCount = deletedLocal,
                deletedRemoteCount = deletedRemote,
                conflictsResolvedCount = conflictsResolved,
                skippedCount = skipped,
                errorMessage = errors.firstOrNull(),
                details = auditLines.take(60).joinToString("\n")
            )
        )

        return summary
    }
}
