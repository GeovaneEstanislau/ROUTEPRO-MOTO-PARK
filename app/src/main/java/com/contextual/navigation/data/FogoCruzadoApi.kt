package com.contextual.navigation.data

import retrofit2.Response
import retrofit2.http.*

interface FogoCruzadoApi {
    @POST("api/v2/auth/login")
    suspend fun login(@Body request: FogoCruzadoLoginRequest): Response<FogoCruzadoAuthResponse>

    @POST("api/v2/auth/refresh")
    suspend fun refreshToken(@Header("Authorization") token: String): Response<FogoCruzadoAuthResponse>

    @GET("api/v2/occurrences")
    suspend fun getOccurrences(
        @Header("Authorization") token: String,
        @Query("idState") stateId: String? = null,
        @Query("idCities") cityIds: List<String>? = null,
        @Query("initialdate") initialDate: String? = null,
        @Query("finaldate") finalDate: String? = null,
        @Query("page") page: Int = 1,
        @Query("take") take: Int = 100
    ): Response<FogoCruzadoOccurrenceResponse>

    @GET("api/v2/states")
    suspend fun getStates(@Header("Authorization") token: String): Response<Map<String, Any>>

    @GET("api/v2/cities")
    suspend fun getCities(
        @Header("Authorization") token: String,
        @Query("stateId") stateId: String? = null
    ): Response<Map<String, Any>>
}
