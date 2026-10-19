package com.example.kairo

import com.example.kairo.data.remote.RetrofitClient
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TfNSWTest {
    @Test
    fun testTripPlan() = runBlocking {
        try {
            val apiService = RetrofitClient.tfNSWApiService
            val response = apiService.getTripPlan(
                authHeader = "apikey REMOVED_TFNSW_KEY",
                date = "20261016",
                time = "1700",
                nameOrigin = "Central Station",
                nameDestination = "Parramatta Station",
                depArrMacro = "dep"
            )
            println("Response: $response")
            
            val firstJourney = response.journeys?.firstOrNull()
            val totalDuration = firstJourney?.legs?.sumOf { it.duration ?: 0 }
            println("Duration: $totalDuration")
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
