package com.example.kairo.data.repository

import com.example.kairo.data.model.StopFinderResponse
import com.example.kairo.data.model.TfNSWLocation
import com.example.kairo.data.model.TripResponse
import com.example.kairo.data.remote.TfNSWApiService
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class CommuteRepositoryImplTest {

    /** Counts stop lookups; slow enough that parallel callers overlap. */
    private class FakeApi : TfNSWApiService {
        val stopLookups = AtomicInteger()
        override suspend fun findStop(authHeader: String, outputFormat: String, typeSf: String, nameSf: String): StopFinderResponse {
            stopLookups.incrementAndGet()
            delay(100)
            return StopFinderResponse(listOf(TfNSWLocation(id = "id-$nameSf", name = nameSf, isBest = true)))
        }
        override suspend fun getTripPlan(
            authHeader: String, outputFormat: String, coordOutputFormat: String, depArrMacro: String, date: String, time: String,
            typeOrigin: String, nameOrigin: String, typeDestination: String, nameDestination: String, calcNumberOfTrips: Int,
            realtime: String, excludedMeans: String?, excludedModes: Map<String, String>
        ) = TripResponse(journeys = emptyList())
    }

    @Test
    fun `parallel requests for the same place share one TfNSW lookup`() = runBlocking {
        val api = FakeApi()
        val repo = CommuteRepositoryImpl(api)
        (1..5).map { async { repo.prefetchPlaces(listOf("Parramatta Station", "Wentworthville Station")) } }.awaitAll()
        assertEquals(2, api.stopLookups.get())
    }
}
