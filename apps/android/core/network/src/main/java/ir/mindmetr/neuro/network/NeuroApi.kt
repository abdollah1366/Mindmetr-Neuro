package ir.mindmetr.neuro.network

import ir.mindmetr.neuro.model.*
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Call
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.*

interface NeuroApi {
    @GET("content")
    suspend fun content(@Query("offset") offset: Int): ContentPage

    @POST("auth/login")
    suspend fun login(@Body credentials: Credentials): Tokens

    @POST("auth/register")
    suspend fun register(@Body registration: Registration): Tokens

    @POST("auth/refresh")
    fun refresh(@Body refresh: Refresh): Call<Tokens>

    @POST("auth/logout")
    suspend fun logout()

    @GET("account")
    suspend fun profile(): Profile

    @PATCH("account")
    suspend fun preferences(@Body preferences: Preferences): Profile

    @DELETE("account")
    suspend fun deleteAccount()

    @POST("learning/sync")
    suspend fun sync(@Body request: SyncRequest): SyncResult

    @POST("telegram/link-token")
    suspend fun linkToken(): LinkCode

    @DELETE("telegram/link")
    suspend fun unlinkTelegram()
}

fun neuroApi(base: String, client: OkHttpClient, permitDevelopmentHttp: Boolean): NeuroApi {
    val url = base.toHttpUrl()
    require(url.isHttps || (permitDevelopmentHttp && url.host == "10.0.2.2"))
    return Retrofit.Builder()
        .baseUrl(url)
        .client(client)
        .addConverterFactory(Json { ignoreUnknownKeys = true }.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(NeuroApi::class.java)
}
