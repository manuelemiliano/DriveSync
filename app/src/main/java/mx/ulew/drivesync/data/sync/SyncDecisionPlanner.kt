package mx.ulew.drivesync.data.sync

import mx.ulew.drivesync.domain.model.ConflictPolicy
import mx.ulew.drivesync.domain.model.SyncMode
import kotlin.math.abs

data class FileSnapshotMeta(
    val relativePath: String,
    val modifiedMillis: Long,
    val sizeBytes: Long,
    val md5Checksum: String?,
    val remoteFileId: String? = null
)

data class BaselineSnapshotMeta(
    val relativePath: String,
    val remoteFileId: String,
    val lastLocalModifiedMillis: Long,
    val lastRemoteModifiedMillis: Long,
    val lastMd5Checksum: String?,
    val lastSizeBytes: Long
)

sealed class SyncOperation(open val relativePath: String, open val isConflict: Boolean = false) {
    data class UploadNew(override val relativePath: String) : SyncOperation(relativePath)
    data class UploadUpdate(
        override val relativePath: String,
        val remoteFileId: String,
        override val isConflict: Boolean = false
    ) : SyncOperation(relativePath, isConflict)

    data class DownloadNew(
        override val relativePath: String,
        val remoteFileId: String
    ) : SyncOperation(relativePath)

    data class DownloadUpdate(
        override val relativePath: String,
        val remoteFileId: String,
        override val isConflict: Boolean = false
    ) : SyncOperation(relativePath, isConflict)

    data class DeleteLocal(override val relativePath: String) : SyncOperation(relativePath)
    data class DeleteRemote(
        override val relativePath: String,
        val remoteFileId: String
    ) : SyncOperation(relativePath)

    data class ResolveConflictRenameAndDownload(
        override val relativePath: String,
        val remoteFileId: String
    ) : SyncOperation(relativePath, isConflict = true)

    data class RecordUnchangedBaseline(
        override val relativePath: String,
        val remoteFileId: String
    ) : SyncOperation(relativePath)
}

/**
 * Pure, deterministic planner that computes exact file operations for all 5 sync modes
 * using MD5 checksums, modification timestamps, and 3-way baseline tracking.
 */
object SyncDecisionPlanner {

    private const val TIMESTAMP_TOLERANCE_MS = 2_000L

    fun plan(
        mode: SyncMode,
        conflictPolicy: ConflictPolicy,
        localFiles: Map<String, FileSnapshotMeta>,
        remoteFiles: Map<String, FileSnapshotMeta>,
        baselines: Map<String, BaselineSnapshotMeta>
    ): List<SyncOperation> {
        val allPaths = (localFiles.keys + remoteFiles.keys).sorted()
        val operations = mutableListOf<SyncOperation>()

        for (path in allPaths) {
            val local = localFiles[path]
            val remote = remoteFiles[path]
            val base = baselines[path]

            val op: SyncOperation? = when (mode) {
                SyncMode.TWO_WAY -> planTwoWay(path, local, remote, base, conflictPolicy)
                SyncMode.MIRROR_LOCAL_TO_DRIVE -> planMirrorLocalToDrive(path, local, remote)
                SyncMode.MIRROR_DRIVE_TO_LOCAL -> planMirrorDriveToLocal(path, local, remote)
                SyncMode.UPLOAD_ONLY -> planUploadOnly(path, local, remote, base)
                SyncMode.DOWNLOAD_ONLY -> planDownloadOnly(path, local, remote, base)
            }

            if (op != null) {
                operations.add(op)
            }
        }
        return operations
    }

    private fun planTwoWay(
        path: String,
        local: FileSnapshotMeta?,
        remote: FileSnapshotMeta?,
        base: BaselineSnapshotMeta?,
        conflictPolicy: ConflictPolicy
    ): SyncOperation? {
        return when {
            local != null && remote == null -> {
                if (base != null) {
                    // Existed previously and disappeared remotely -> propagate remote deletion locally
                    SyncOperation.DeleteLocal(path)
                } else {
                    SyncOperation.UploadNew(path)
                }
            }

            local == null && remote != null -> {
                val remoteId = remote.remoteFileId ?: return null
                if (base != null) {
                    // Existed previously and disappeared locally -> propagate local deletion to Drive
                    SyncOperation.DeleteRemote(path, remoteId)
                } else {
                    SyncOperation.DownloadNew(path, remoteId)
                }
            }

            local != null && remote != null -> {
                val remoteId = remote.remoteFileId ?: return null
                if (hasSameContent(local, remote)) {
                    SyncOperation.RecordUnchangedBaseline(path, remoteId)
                } else {
                    val localChanged = isLocalModifiedSinceBaseline(local, base)
                    val remoteChanged = isRemoteModifiedSinceBaseline(remote, base)
                    when {
                        localChanged && !remoteChanged ->
                            SyncOperation.UploadUpdate(path, remoteId, isConflict = false)
                        !localChanged && remoteChanged ->
                            SyncOperation.DownloadUpdate(path, remoteId, isConflict = false)
                        else -> resolveConflict(path, local, remote, remoteId, conflictPolicy)
                    }
                }
            }

            else -> null
        }
    }

    private fun planMirrorLocalToDrive(
        path: String,
        local: FileSnapshotMeta?,
        remote: FileSnapshotMeta?
    ): SyncOperation? {
        return when {
            local != null && remote == null -> SyncOperation.UploadNew(path)
            local == null && remote != null -> {
                val remoteId = remote.remoteFileId ?: return null
                SyncOperation.DeleteRemote(path, remoteId)
            }
            local != null && remote != null -> {
                val remoteId = remote.remoteFileId ?: return null
                if (hasSameContent(local, remote)) {
                    SyncOperation.RecordUnchangedBaseline(path, remoteId)
                } else {
                    SyncOperation.UploadUpdate(path, remoteId)
                }
            }
            else -> null
        }
    }

    private fun planMirrorDriveToLocal(
        path: String,
        local: FileSnapshotMeta?,
        remote: FileSnapshotMeta?
    ): SyncOperation? {
        return when {
            local == null && remote != null -> {
                val remoteId = remote.remoteFileId ?: return null
                SyncOperation.DownloadNew(path, remoteId)
            }
            local != null && remote == null -> SyncOperation.DeleteLocal(path)
            local != null && remote != null -> {
                val remoteId = remote.remoteFileId ?: return null
                if (hasSameContent(local, remote)) {
                    SyncOperation.RecordUnchangedBaseline(path, remoteId)
                } else {
                    SyncOperation.DownloadUpdate(path, remoteId)
                }
            }
            else -> null
        }
    }

    private fun planUploadOnly(
        path: String,
        local: FileSnapshotMeta?,
        remote: FileSnapshotMeta?,
        base: BaselineSnapshotMeta?
    ): SyncOperation? {
        return when {
            local != null && remote == null -> SyncOperation.UploadNew(path)
            local == null && remote != null -> null // Never delete remote files in Upload Only mode
            local != null && remote != null -> {
                val remoteId = remote.remoteFileId ?: return null
                if (hasSameContent(local, remote)) {
                    SyncOperation.RecordUnchangedBaseline(path, remoteId)
                } else if (isLocalModifiedSinceBaseline(local, base) ||
                    local.modifiedMillis > remote.modifiedMillis + TIMESTAMP_TOLERANCE_MS
                ) {
                    SyncOperation.UploadUpdate(path, remoteId)
                } else {
                    null
                }
            }
            else -> null
        }
    }

    private fun planDownloadOnly(
        path: String,
        local: FileSnapshotMeta?,
        remote: FileSnapshotMeta?,
        base: BaselineSnapshotMeta?
    ): SyncOperation? {
        return when {
            local == null && remote != null -> {
                val remoteId = remote.remoteFileId ?: return null
                SyncOperation.DownloadNew(path, remoteId)
            }
            local != null && remote == null -> null // Never delete local files in Download Only mode
            local != null && remote != null -> {
                val remoteId = remote.remoteFileId ?: return null
                if (hasSameContent(local, remote)) {
                    SyncOperation.RecordUnchangedBaseline(path, remoteId)
                } else if (isRemoteModifiedSinceBaseline(remote, base) ||
                    remote.modifiedMillis > local.modifiedMillis + TIMESTAMP_TOLERANCE_MS
                ) {
                    SyncOperation.DownloadUpdate(path, remoteId)
                } else {
                    null
                }
            }
            else -> null
        }
    }

    private fun resolveConflict(
        path: String,
        local: FileSnapshotMeta,
        remote: FileSnapshotMeta,
        remoteId: String,
        policy: ConflictPolicy
    ): SyncOperation {
        return when (policy) {
            ConflictPolicy.NEWEST_WINS -> {
                if (local.modifiedMillis >= remote.modifiedMillis) {
                    SyncOperation.UploadUpdate(path, remoteId, isConflict = true)
                } else {
                    SyncOperation.DownloadUpdate(path, remoteId, isConflict = true)
                }
            }
            ConflictPolicy.RENAME_CONFLICT_COPY ->
                SyncOperation.ResolveConflictRenameAndDownload(path, remoteId)
            ConflictPolicy.LOCAL_WINS ->
                SyncOperation.UploadUpdate(path, remoteId, isConflict = true)
            ConflictPolicy.REMOTE_WINS ->
                SyncOperation.DownloadUpdate(path, remoteId, isConflict = true)
        }
    }

    private fun hasSameContent(local: FileSnapshotMeta, remote: FileSnapshotMeta): Boolean {
        if (!local.md5Checksum.isNullOrBlank() && !remote.md5Checksum.isNullOrBlank()) {
            return local.md5Checksum.equals(remote.md5Checksum, ignoreCase = true)
        }
        return local.sizeBytes == remote.sizeBytes &&
            abs(local.modifiedMillis - remote.modifiedMillis) <= TIMESTAMP_TOLERANCE_MS
    }

    private fun isLocalModifiedSinceBaseline(
        local: FileSnapshotMeta,
        base: BaselineSnapshotMeta?
    ): Boolean {
        if (base == null) return true
        if (!local.md5Checksum.isNullOrBlank() && !base.lastMd5Checksum.isNullOrBlank()) {
            return !local.md5Checksum.equals(base.lastMd5Checksum, ignoreCase = true)
        }
        return local.sizeBytes != base.lastSizeBytes ||
            abs(local.modifiedMillis - base.lastLocalModifiedMillis) > TIMESTAMP_TOLERANCE_MS
    }

    private fun isRemoteModifiedSinceBaseline(
        remote: FileSnapshotMeta,
        base: BaselineSnapshotMeta?
    ): Boolean {
        if (base == null) return true
        if (!remote.md5Checksum.isNullOrBlank() && !base.lastMd5Checksum.isNullOrBlank()) {
            return !remote.md5Checksum.equals(base.lastMd5Checksum, ignoreCase = true)
        }
        return remote.sizeBytes != base.lastSizeBytes ||
            abs(remote.modifiedMillis - base.lastRemoteModifiedMillis) > TIMESTAMP_TOLERANCE_MS
    }
}
