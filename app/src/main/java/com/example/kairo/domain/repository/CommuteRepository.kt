package com.example.kairo.domain.repository

import com.example.kairo.domain.model.CommuteResult

interface CommuteRepository {
    suspend fun getCommuteDuration(
        originName: String,
        destinationName: String,
        date: String, // yyyymmdd
        time: String,  // hhmm
        depArrMacro: String = "dep",
        transportMode: String = "All Public Transport"
    ): CommuteResult?

    suspend fun validateLocation(locationName: String): Boolean
    
    suspend fun getLocationSuggestions(query: String): List<String>

    /** Look up these places ahead of time so the first trips of a day plan faster. */
    suspend fun prefetchPlaces(names: List<String>) {}
}
