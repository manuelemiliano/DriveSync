package mx.ulew.drivesync.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import mx.ulew.drivesync.domain.model.ConflictPolicy
import mx.ulew.drivesync.domain.model.DriveScopeOption
import mx.ulew.drivesync.domain.model.FolderPair
import mx.ulew.drivesync.domain.model.GoogleAccountInfo
import mx.ulew.drivesync.domain.model.SyncInterval
import mx.ulew.drivesync.domain.model.SyncLog
import mx.ulew.drivesync.domain.model.SyncMode
import mx.ulew.drivesync.domain.model.SyncStatus

@Entity(tableName = "google_accounts")
data class GoogleAccountEntity(
    @PrimaryKey val email: String,
    val displayName: String,
    val photoUrl: String?,
    val driveAuthorized: Boolean,
    val grantedScope: String,
    val isActive: Boolean,
    val addedAtMillis: Long
) {
    fun toDomain(): GoogleAccountInfo = GoogleAccountInfo(
        email = email,
        displayName = displayName,
        photoUrl = photoUrl,
        driveAuthorized = driveAuthorized,
        grantedScope = DriveScopeOption.fromScopeUri(grantedScope),
        isActive = isActive,
        addedAtMillis = addedAtMillis
    )
}

@Entity(
    tableName = "folder_pairs",
    indices = [Index(value = ["accountEmail"])]
)
data class FolderPairEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val accountEmail: String,
    val localTreeUri: String,
    val localDisplayPath: String,
    val remoteFolderId: String,
    val remoteFolderName: String,
    val syncMode: SyncMode,
    val conflictPolicy: ConflictPolicy,
    val interval: SyncInterval,
    val wifiOnly: Boolean,
    val chargingOnly: Boolean,
    val includeSubfolders: Boolean,
    val enabled: Boolean,
    val lastSyncAtMillis: Long? = null,
    val lastSyncStatus: SyncStatus? = null,
    val lastSyncSummary: String? = null
) {
    fun toDomain(): FolderPair = FolderPair(
        id = id,
        name = name,
        accountEmail = accountEmail,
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
        enabled = enabled,
        lastSyncAtMillis = lastSyncAtMillis,
        lastSyncStatus = lastSyncStatus,
        lastSyncSummary = lastSyncSummary
    )

    companion object {
        fun fromDomain(pair: FolderPair): FolderPairEntity = FolderPairEntity(
            id = pair.id,
            name = pair.name,
            accountEmail = pair.accountEmail,
            localTreeUri = pair.localTreeUri,
            localDisplayPath = pair.localDisplayPath,
            remoteFolderId = pair.remoteFolderId,
            remoteFolderName = pair.remoteFolderName,
            syncMode = pair.syncMode,
            conflictPolicy = pair.conflictPolicy,
            interval = pair.interval,
            wifiOnly = pair.wifiOnly,
            chargingOnly = pair.chargingOnly,
            includeSubfolders = pair.includeSubfolders,
            enabled = pair.enabled,
            lastSyncAtMillis = pair.lastSyncAtMillis,
            lastSyncStatus = pair.lastSyncStatus,
            lastSyncSummary = pair.lastSyncSummary
        )
    }
}

@Entity(
    tableName = "sync_state",
    foreignKeys = [
        ForeignKey(
            entity = FolderPairEntity::class,
            parentColumns = ["id"],
            childColumns = ["pairId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["pairId", "relativePath"], unique = true)]
)
data class SyncStateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val pairId: Long,
    val relativePath: String,
    val remoteFileId: String,
    val lastLocalModifiedMillis: Long,
    val lastRemoteModifiedMillis: Long,
    val lastMd5Checksum: String?,
    val lastSizeBytes: Long,
    val lastSyncedAtMillis: Long
)

@Entity(
    tableName = "sync_logs",
    indices = [Index(value = ["pairId"]), Index(value = ["startedAtMillis"])]
)
data class SyncLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val pairId: Long,
    val pairName: String,
    val accountEmail: String,
    val syncMode: SyncMode,
    val startedAtMillis: Long,
    val finishedAtMillis: Long,
    val status: SyncStatus,
    val uploadedCount: Int,
    val downloadedCount: Int,
    val deletedLocalCount: Int,
    val deletedRemoteCount: Int,
    val conflictsResolvedCount: Int,
    val skippedCount: Int,
    val errorMessage: String?,
    val details: String
) {
    fun toDomain(): SyncLog = SyncLog(
        id = id,
        pairId = pairId,
        pairName = pairName,
        accountEmail = accountEmail,
        syncMode = syncMode,
        startedAtMillis = startedAtMillis,
        finishedAtMillis = finishedAtMillis,
        status = status,
        uploadedCount = uploadedCount,
        downloadedCount = downloadedCount,
        deletedLocalCount = deletedLocalCount,
        deletedRemoteCount = deletedRemoteCount,
        conflictsResolvedCount = conflictsResolvedCount,
        skippedCount = skippedCount,
        errorMessage = errorMessage,
        details = details
    )
}
