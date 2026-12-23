package mx.ulew.drivesync.data.auth

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Header

@JsonClass(generateAdapter = true)
data class GoogleUserInfoDto(
    @param:Json(name = "sub") val sub: String? = null,
    @param:Json(name = "email") val email: String? = null,
    @param:Json(name = "name") val name: String? = null,
    @param:Json(name = "picture") val picture: String? = null
)

interface GoogleUserInfoApi {
    @GET("oauth2/v3/userinfo")
    suspend fun getUserInfo(
        @Header("Authorization") bearerToken: String
    ): GoogleUserInfoDto
}
