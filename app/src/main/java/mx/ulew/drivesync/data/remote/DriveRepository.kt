package mx.ulew.drivesync.data.remote

import mx.ulew.drivesync.data.auth.GoogleAuthManager
import mx.ulew.drivesync.domain.model.DriveFolderNode
import com.squareup.moshi.Moshi
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody
import okio.BufferedSink
import retrofit2.Response
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class RemoteFileEntry(
    val id: String,
    val relativePath: String,
    val name: String,
    val parentFolderId: String,
    val mimeType: String,
    val modifiedTimeMillis: Long,
    val md5Checksum: String?,
    val sizeBytes: Long
)

data class RemoteTreeSnapshot(
    val files: Map<String, RemoteFileEntry>,
    val folderIdsByPath: Map<String, String>
)

/**
 * High-level Google Drive REST API v3 client with per-account Bearer token management,
 * automatic 401 token refresh retry, recursive folder scanning, multipart upload/update,
 * streaming download, and safe trash deletion.
 */
class DriveRepository(
    private val api: DriveApiService,
    private val authManager: GoogleAuthManager,
    private val moshi: Moshi
) {
    private val metadataAdapter = moshi.adapter(DriveFileMetadataPayload::class.java)

    suspend fun listFolders(accountEmail: String, parentId: String): List<DriveFolderNode> {
        val escapedParent = escapeDriveQueryValue(parentId)
        val query = "'$escapedParent' in parents and mimeType = '${DriveFileDto.DRIVE_FOLDER_MIME}' and trashed = false"
        val folders = mutableListOf<DriveFolderNode>()
        var pageToken: String? = null
        do {
            val page = executeWithAuth(accountEmail) { token ->
                api.listFiles(bearerToken = token, query = query, pageToken = pageToken)
            }
            page.files.forEach { dto ->
                folders.add(DriveFolderNode(id = dto.id, name = dto.name, parentId = parentId))
            }
            pageToken = page.nextPageToken
        } while (!pageToken.isNullOrBlank())
        return folders
    }

    suspend fun createFolder(
        accountEmail: String,
        parentId: String,
        folderName: String
    ): DriveFolderNode {
        val sanitized = folderName.trim()
        require(sanitized.isNotEmpty()) { "El nombre de la carpeta no puede estar vacío." }
        val dto = executeWithAuth(accountEmail) { token ->
            api.createFolder(
                bearerToken = token,
                request = DriveCreateFolderRequest(
                    name = sanitized,
                    parents = listOf(parentId)
                )
            )
        }
        return DriveFolderNode(id = dto.id, name = dto.name, parentId = parentId)
    }

    suspend fun scanFolderTree(
        accountEmail: String,
        rootFolderId: String,
        includeSubfolders: Boolean
    ): RemoteTreeSnapshot {
        val filesMap = mutableMapOf<String, RemoteFileEntry>()
        val folderMap = mutableMapOf<String, String>()
        folderMap[""] = rootFolderId

        suspend fun walk(folderId: String, currentPrefix: String) {
            val escaped = escapeDriveQueryValue(folderId)
            val query = "'$escaped' in parents and trashed = false"
            var pageToken: String? = null
            do {
                val page = executeWithAuth(accountEmail) { token ->
                    api.listFiles(bearerToken = token, query = query, pageToken = pageToken)
                }
                for (item in page.files) {
                    val safeName = item.name.replace("/", "_")
                    val relPath = if (currentPrefix.isEmpty()) safeName else "$currentPrefix/$safeName"
                    if (item.isFolder) {
                        if (includeSubfolders) {
                            folderMap[relPath] = item.id
                            walk(item.id, relPath)
                        }
                    } else if (!item.isGoogleWorkspaceDoc) {
                        filesMap[relPath] = RemoteFileEntry(
                            id = item.id,
                            relativePath = relPath,
                            name = item.name,
                            parentFolderId = folderId,
                            mimeType = item.mimeType,
                            modifiedTimeMillis = parseIso8601Millis(item.modifiedTime),
                            md5Checksum = item.md5Checksum?.lowercase(Locale.US),
                            sizeBytes = item.sizeBytes
                        )
                    }
                }
                pageToken = page.nextPageToken
            } while (!pageToken.isNullOrBlank())
        }

        walk(rootFolderId, "")
        return RemoteTreeSnapshot(files = filesMap, folderIdsByPath = folderMap)
    }

    suspend fun ensureRemoteFolderPath(
        accountEmail: String,
        rootFolderId: String,
        relativeDirPath: String,
        folderCache: MutableMap<String, String>
    ): String {
        if (relativeDirPath.isBlank()) return rootFolderId
        folderCache[relativeDirPath]?.let { return it }

        val segments = relativeDirPath.split("/").filter { it.isNotBlank() }
        var currentParent = rootFolderId
        var runningPath = ""
        for (segment in segments) {
            runningPath = if (runningPath.isEmpty()) segment else "$runningPath/$segment"
            val cached = folderCache[runningPath]
            if (cached != null) {
                currentParent = cached
                continue
            }
            val escapedParent = escapeDriveQueryValue(currentParent)
            val escapedName = escapeDriveQueryValue(segment)
            val existing = executeWithAuth(accountEmail) { token ->
                api.listFiles(
                    bearerToken = token,
                    query = "'$escapedParent' in parents and name = '$escapedName' and mimeType = '${DriveFileDto.DRIVE_FOLDER_MIME}' and trashed = false",
                    pageSize = 1
                )
            }.files.firstOrNull()

            val nextId = existing?.id ?: createFolder(accountEmail, currentParent, segment).id
            folderCache[runningPath] = nextId
            currentParent = nextId
        }
        return currentParent
    }

    suspend fun uploadNewFile(
        accountEmail: String,
        parentFolderId: String,
        fileName: String,
        mimeType: String,
        modifiedTimeMillis: Long,
        openStream: () -> InputStream
    ): DriveFileDto {
        val metadataJson = metadataAdapter.toJson(
            DriveFileMetadataPayload(
                name = fileName,
                parents = listOf(parentFolderId),
                modifiedTime = formatIso8601Millis(modifiedTimeMillis)
            )
        )
        val body = createMultipartRelatedBody(metadataJson, mimeType, openStream)
        return executeWithAuth(accountEmail) { token ->
            api.uploadFileMultipart(bearerToken = token, multipartBody = body)
        }
    }

    suspend fun updateExistingFile(
        accountEmail: String,
        fileId: String,
        mimeType: String,
        modifiedTimeMillis: Long,
        openStream: () -> InputStream
    ): DriveFileDto {
        val metadataJson = metadataAdapter.toJson(
            DriveFileMetadataPayload(
                modifiedTime = formatIso8601Millis(modifiedTimeMillis)
            )
        )
        val body = createMultipartRelatedBody(metadataJson, mimeType, openStream)
        return executeWithAuth(accountEmail) { token ->
            api.updateFileMultipart(bearerToken = token, fileId = fileId, multipartBody = body)
        }
    }

    suspend fun downloadFileToStream(
        accountEmail: String,
        fileId: String,
        writeTo: (InputStream) -> Unit
    ) {
        val responseBody = executeWithAuth(accountEmail) { token ->
            api.downloadFile(bearerToken = token, fileId = fileId)
        }
        responseBody.use { body ->
            body.byteStream().use { input ->
                writeTo(input)
            }
        }
    }

    suspend fun trashFile(accountEmail: String, fileId: String) {
        executeWithAuth(accountEmail) { token ->
            api.trashFile(bearerToken = token, fileId = fileId)
        }
    }

    private suspend fun <T> executeWithAuth(
        accountEmail: String,
        block: suspend (String) -> Response<T>
    ): T {
        val firstToken = authManager.getValidAccessToken(accountEmail, forceRefresh = false)
        val firstResponse = block("Bearer $firstToken")
        if (firstResponse.code() == 401) {
            val refreshedToken = authManager.getValidAccessToken(accountEmail, forceRefresh = true)
            val retryResponse = block("Bearer $refreshedToken")
            return unwrapResponse(retryResponse)
        }
        return unwrapResponse(firstResponse)
    }

    private fun <T> unwrapResponse(response: Response<T>): T {
        if (response.isSuccessful) {
            return response.body()
                ?: throw IOException("Respuesta vacía desde Google Drive API (${response.code()}).")
        }
        val errText = runCatching { response.errorBody()?.string()?.take(240) }.getOrNull()
        throw IOException("Google Drive API error ${response.code()}: ${errText ?: response.message()}")
    }

    private fun createMultipartRelatedBody(
        metadataJson: String,
        contentMimeType: String,
        openStream: () -> InputStream
    ): RequestBody {
        val boundary = "drivesync_${UUID.randomUUID().toString().replace("-", "")}"
        val safeMime = contentMimeType.ifBlank { "application/octet-stream" }
        val mediaType = "multipart/related; boundary=$boundary".toMediaTypeOrNull()
            ?: "multipart/related".toMediaType()

        return object : RequestBody() {
            override fun contentType() = mediaType

            override fun writeTo(sink: BufferedSink) {
                sink.writeUtf8("--$boundary\r\n")
                sink.writeUtf8("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                sink.writeUtf8(metadataJson)
                sink.writeUtf8("\r\n--$boundary\r\n")
                sink.writeUtf8("Content-Type: $safeMime\r\n\r\n")
                openStream().use { input ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        sink.write(buffer, 0, read)
                    }
                }
                sink.writeUtf8("\r\n--$boundary--\r\n")
            }
        }
    }

    private fun escapeDriveQueryValue(value: String): String =
        value.replace("\\", "\\\\").replace("'", "\\'")

    companion object {
        fun parseIso8601Millis(iso: String?): Long {
            if (iso.isNullOrBlank()) return 0L
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'"
            )
            for (pattern in patterns) {
                try {
                    val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    val parsed = sdf.parse(iso)
                    if (parsed != null) return parsed.time
                } catch (_: Exception) {
                    // Try next pattern
                }
            }
            return 0L
        }

        fun formatIso8601Millis(millis: Long): String {
            val safeMillis = if (millis > 0L) millis else System.currentTimeMillis()
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return sdf.format(Date(safeMillis))
        }
    }
}
