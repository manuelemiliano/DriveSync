package mx.ulew.drivesync.domain.model

enum class SyncMode {
    TWO_WAY,
    MIRROR_LOCAL_TO_DRIVE,
    MIRROR_DRIVE_TO_LOCAL,
    UPLOAD_ONLY,
    DOWNLOAD_ONLY
}

enum class ConflictPolicy {
    NEWEST_WINS,
    RENAME_CONFLICT_COPY,
    LOCAL_WINS,
    REMOTE_WINS
}

enum class SyncInterval(val minutes: Long) {
    MANUAL(0L),
    MINUTES_15(15L),
    HOURS_1(60L),
    HOURS_6(360L),
    HOURS_12(720L),
    HOURS_24(1440L)
}

enum class SyncStatus {
    RUNNING,
    SUCCESS,
    PARTIAL,
    ERROR
}

enum class DriveScopeOption(val scopeUri: String) {
    DRIVE("https://www.googleapis.com/auth/drive"),
    DRIVE_FILE("https://www.googleapis.com/auth/drive.file");

    companion object {
        fun fromScopeUri(uri: String?): DriveScopeOption =
            entries.firstOrNull { it.scopeUri == uri } ?: DRIVE
    }
}

data class GoogleAccountInfo(
    val email: String,
    val displayName: String,
    val photoUrl: String?,
    val driveAuthorized: Boolean,
    val grantedScope: DriveScopeOption,
    val isActive: Boolean,
    val addedAtMillis: Long
)

data class FolderPair(
    val id: Long = 0L,
    val name: String,
    val accountEmail: String,
    val localTreeUri: String,
    val localDisplayPath: String,
    val remoteFolderId: String,
    val remoteFolderName: String,
    val syncMode: SyncMode = SyncMode.TWO_WAY,
    val conflictPolicy: ConflictPolicy = ConflictPolicy.NEWEST_WINS,
    val interval: SyncInterval = SyncInterval.HOURS_1,
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val includeSubfolders: Boolean = true,
    val enabled: Boolean = true,
    val lastSyncAtMillis: Long? = null,
    val lastSyncStatus: SyncStatus? = null,
    val lastSyncSummary: String? = null
)

data class SyncLog(
    val id: Long = 0L,
    val pairId: Long,
    val pairName: String,
    val accountEmail: String,
    val syncMode: SyncMode,
    val startedAtMillis: Long,
    val finishedAtMillis: Long,
    val status: SyncStatus,
    val uploadedCount: Int = 0,
    val downloadedCount: Int = 0,
    val deletedLocalCount: Int = 0,
    val deletedRemoteCount: Int = 0,
    val conflictsResolvedCount: Int = 0,
    val skippedCount: Int = 0,
    val errorMessage: String? = null,
    val details: String = ""
)

data class SyncProgress(
    val pairId: Long,
    val pairName: String,
    val currentFile: String,
    val completedSteps: Int,
    val totalSteps: Int,
    val isRunning: Boolean
) {
    val fraction: Float
        get() = if (totalSteps <= 0) 0f else (completedSteps.toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f)
}

data class SyncSummary(
    val pairId: Long,
    val pairName: String,
    val status: SyncStatus,
    val uploaded: Int,
    val downloaded: Int,
    val deletedLocal: Int,
    val deletedRemote: Int,
    val conflictsResolved: Int,
    val skipped: Int,
    val errors: List<String>
) {
    fun toShortText(): String {
        val parts = buildList {
            if (uploaded > 0) add("↑$uploaded")
            if (downloaded > 0) add("↓$downloaded")
            val deleted = deletedLocal + deletedRemote
            if (deleted > 0) add("✕$deleted")
            if (conflictsResolved > 0) add("⚡$conflictsResolved")
            if (errors.isNotEmpty()) add("⚠${errors.size}")
        }
        return if (parts.isEmpty()) "Sin cambios" else parts.joinToString(" · ")
    }
}

data class DriveFolderNode(
    val id: String,
    val name: String,
    val parentId: String? = null
)

data class StoredOAuthTokens(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtMillis: Long,
    val grantedScope: String
) {
    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        nowMillis >= (expiresAtMillis - 60_000L)
}
