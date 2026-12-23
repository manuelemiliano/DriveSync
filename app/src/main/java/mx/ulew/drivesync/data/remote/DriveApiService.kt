package mx.ulew.drivesync.data.remote

import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

interface DriveApiService {

    @GET("drive/v3/files")
    suspend fun listFiles(
        @Header("Authorization") bearerToken: String,
        @Query("q") query: String,
        @Query("fields") fields: String = DEFAULT_LIST_FIELDS,
        @Query("orderBy") orderBy: String = "folder,name",
        @Query("pageSize") pageSize: Int = 1000,
        @Query("pageToken") pageToken: String? = null,
        @Query("spaces") spaces: String = "drive"
    ): Response<DriveFileListResponse>

    @POST("drive/v3/files")
    suspend fun createFolder(
        @Header("Authorization") bearerToken: String,
        @Body request: DriveCreateFolderRequest,
        @Query("fields") fields: String = DEFAULT_FILE_FIELDS
    ): Response<DriveFileDto>

    @POST("upload/drive/v3/files")
    suspend fun uploadFileMultipart(
        @Header("Authorization") bearerToken: String,
        @Query("uploadType") uploadType: String = "multipart",
        @Query("fields") fields: String = DEFAULT_FILE_FIELDS,
        @Body multipartBody: RequestBody
    ): Response<DriveFileDto>

    @PATCH("upload/drive/v3/files/{fileId}")
    suspend fun updateFileMultipart(
        @Header("Authorization") bearerToken: String,
        @Path("fileId") fileId: String,
        @Query("uploadType") uploadType: String = "multipart",
        @Query("fields") fields: String = DEFAULT_FILE_FIELDS,
        @Body multipartBody: RequestBody
    ): Response<DriveFileDto>

    @Streaming
    @GET("drive/v3/files/{fileId}")
    suspend fun downloadFile(
        @Header("Authorization") bearerToken: String,
        @Path("fileId") fileId: String,
        @Query("alt") alt: String = "media"
    ): Response<ResponseBody>

    @PATCH("drive/v3/files/{fileId}")
    suspend fun trashFile(
        @Header("Authorization") bearerToken: String,
        @Path("fileId") fileId: String,
        @Body body: DriveTrashRequest = DriveTrashRequest(true),
        @Query("fields") fields: String = "id,trashed"
    ): Response<DriveFileDto>

    companion object {
        const val DEFAULT_FILE_FIELDS =
            "id,name,mimeType,modifiedTime,md5Checksum,size,parents,trashed"
        const val DEFAULT_LIST_FIELDS =
            "nextPageToken,files($DEFAULT_FILE_FIELDS)"
    }
}
