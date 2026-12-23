package mx.ulew.drivesync.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class DriveFileListResponse(
    @param:Json(name = "nextPageToken") val nextPageToken: String? = null,
    @param:Json(name = "files") val files: List<DriveFileDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class DriveFileDto(
    @param:Json(name = "id") val id: String,
    @param:Json(name = "name") val name: String,
    @param:Json(name = "mimeType") val mimeType: String = "application/octet-stream",
    @param:Json(name = "modifiedTime") val modifiedTime: String? = null,
    @param:Json(name = "md5Checksum") val md5Checksum: String? = null,
    @param:Json(name = "size") val size: String? = null,
    @param:Json(name = "parents") val parents: List<String>? = null,
    @param:Json(name = "trashed") val trashed: Boolean? = null
) {
    val isFolder: Boolean
        get() = mimeType == DRIVE_FOLDER_MIME

    val isGoogleWorkspaceDoc: Boolean
        get() = mimeType.startsWith("application/vnd.google-apps.") && !isFolder

    val sizeBytes: Long
        get() = size?.toLongOrNull() ?: 0L

    companion object {
        const val DRIVE_FOLDER_MIME = "application/vnd.google-apps.folder"
    }
}

@JsonClass(generateAdapter = true)
data class DriveCreateFolderRequest(
    @param:Json(name = "name") val name: String,
    @param:Json(name = "mimeType") val mimeType: String = DriveFileDto.DRIVE_FOLDER_MIME,
    @param:Json(name = "parents") val parents: List<String>
)

@JsonClass(generateAdapter = true)
data class DriveTrashRequest(
    @param:Json(name = "trashed") val trashed: Boolean = true
)

@JsonClass(generateAdapter = true)
data class DriveFileMetadataPayload(
    @param:Json(name = "name") val name: String? = null,
    @param:Json(name = "parents") val parents: List<String>? = null,
    @param:Json(name = "modifiedTime") val modifiedTime: String? = null
)
