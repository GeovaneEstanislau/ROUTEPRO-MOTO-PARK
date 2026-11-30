package com.contextual.navigation.data

import com.google.gson.annotations.SerializedName

data class FogoCruzadoLoginRequest(
    val email: String,
    val password: String
)

data class FogoCruzadoAuthResponse(
    val msg: String,
    val msgCode: String,
    val code: Int,
    val data: FogoCruzadoAuthData
)

data class FogoCruzadoAuthData(
    val accessToken: String,
    val expiresIn: Int
)

data class FogoCruzadoOccurrenceResponse(
    val msg: String,
    val msgCode: String,
    val code: Int,
    val data: List<FogoCruzadoOccurrence>
)

data class FogoCruzadoOccurrence(
    val id: String,
    val latitude: String,
    val longitude: String,
    val address: String,
    val date: String,
    val policeAction: Boolean,
    val agentPresence: Boolean,
    val contextInfo: FogoCruzadoContextInfo?,
    val victims: List<FogoCruzadoVictim>?,
    val animalVictims: List<FogoCruzadoAnimalVictim>?,
    val transports: List<FogoCruzadoTransport>?
)

data class FogoCruzadoContextInfo(
    val mainReason: FogoCruzadoReason?,
    val complementaryReasons: List<FogoCruzadoReason>?,
    val clippings: List<FogoCruzadoClipping>?,
    val massacre: Boolean
)

data class FogoCruzadoReason(
    val id: String,
    val name: String
)

data class FogoCruzadoClipping(
    val id: String,
    val name: String
)

data class FogoCruzadoVictim(
    val id: String,
    val type: String, // People
    val situation: String, // Dead, Wounded
    val personType: String, // Civilian, Agent
    val age: Int?,
    val genre: FogoCruzadoGenre?
)

data class FogoCruzadoGenre(
    val name: String
)

data class FogoCruzadoAnimalVictim(
    val id: String,
    val name: String?,
    val type: String, // Animal
    val animalType: String, // Cachorro, Gato...
    val situation: String
)

data class FogoCruzadoTransport(
    val id: String,
    val transport: String,
    val interruptedTransport: Boolean
)
