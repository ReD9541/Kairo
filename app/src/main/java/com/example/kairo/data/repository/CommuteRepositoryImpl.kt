package com.example.kairo.data.repository

import com.example.kairo.BuildConfig
import com.example.kairo.data.remote.TfNSWApiService
import com.example.kairo.domain.model.CommuteResult
import com.example.kairo.domain.model.TransitLeg
import com.example.kairo.domain.repository.CommuteRepository
import kotlinx.coroutines.launch

class CommuteRepositoryImpl(
    private val apiService: TfNSWApiService
) : CommuteRepository {

    // Concurrent: the dashboard plans a day's trips in parallel.
    private val commuteCache = java.util.concurrent.ConcurrentHashMap<String, CommuteResult>()
    // One lookup per place, shared: parallel trips asking for the same stop wait on the same request.
    private val stopIds = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<String?>>()

    /** Stop-finder id for a place name; prefers TfNSW's isBest match over list order. Null if nothing matches. */
    private suspend fun resolveStopId(name: String): String? {
        val mine = kotlinx.coroutines.CompletableDeferred<String?>()
        stopIds.putIfAbsent(name, mine)?.let { return it.await() }
        return try {
            val locations = apiService.findStop(authHeader = "apikey ${BuildConfig.TFNSW_API_KEY}", nameSf = name).locations
            val id = (locations?.firstOrNull { it.isBest == true } ?: locations?.firstOrNull())?.id
            if (id == null) stopIds.remove(name, mine) // don't remember "not found": a later fix to the place should work
            mine.complete(id)
            id
        } catch (e: Exception) {
            stopIds.remove(name, mine)
            mine.completeExceptionally(e)
            throw e
        }
    }

    override suspend fun prefetchPlaces(names: List<String>) = kotlinx.coroutines.coroutineScope {
        names.distinct().forEach { name -> launch { runCatching { resolveStopId(name) } } }
    }
    override suspend fun getCommuteDuration(
        originName: String,
        destinationName: String,
        date: String,
        time: String,
        depArrMacro: String,
        transportMode: String
    ): CommuteResult? {
        val cacheKey = "$originName|$destinationName|$date|$time|$depArrMacro|$transportMode"
        commuteCache[cacheKey]?.let { return it }

        return try {
            // Don't send unresolvable free text (e.g. a store code) to the trip planner; it guesses badly.
            val originId = resolveStopId(originName)
            val destId = resolveStopId(destinationName)
            if (originId == null || destId == null) {
                android.util.Log.w("CommuteRepo", "TfNSW couldn't find '${if (originId == null) originName else destinationName}'")
                return null
            }

            // TfNSW mode classes: 1 train, 2 metro, 4 light rail, 5 bus, 7 coach, 9 ferry, 11 school bus.
            val excluded = when (transportMode) {
                "Train Only" -> listOf(4, 5, 7, 9, 11)
                "Bus Only" -> listOf(1, 2, 4, 9)
                else -> emptyList()
            }

            val response = apiService.getTripPlan(
                authHeader = "apikey ${BuildConfig.TFNSW_API_KEY}",
                date = date,
                time = time,
                depArrMacro = depArrMacro,
                nameOrigin = originId,
                nameDestination = destId,
                excludedMeans = if (excluded.isEmpty()) null else "checkbox",
                excludedModes = excluded.associate { "exclMOT_$it" to "1" }
            )
            
            val firstJourney = response.journeys?.firstOrNull()
            if (firstJourney == null) {
                android.util.Log.e("CommuteRepo", "No journeys found in response: $response")
            }
            val totalDuration = firstJourney?.legs?.sumOf { it.duration ?: 0 } ?: 0
            
            val transitLegs = firstJourney?.legs?.mapNotNull { leg ->
                val originNameStr = leg.origin?.name ?: "Unknown"
                val destNameStr = leg.destination?.name ?: "Unknown"
                val depTime = leg.origin?.departureTimeEstimated ?: leg.origin?.departureTimePlanned ?: ""
                val arrTime = leg.destination?.arrivalTimeEstimated ?: leg.destination?.arrivalTimePlanned ?: ""
                val transportName = leg.transportation?.name ?: leg.transportation?.disassembledName ?: "Walk"
                val typeClass = leg.transportation?.product?.productClass
                val typeStr = when (typeClass) {
                    1 -> "Train"
                    2 -> "Metro"
                    4 -> "Light Rail"
                    5 -> "Bus"
                    7 -> "Coach"
                    9 -> "Ferry"
                    11 -> "School Bus"
                    99, 100 -> "Walk"
                    else -> "Transit"
                }
                
                val durationMillis = (leg.duration ?: 0) * 1000L
                val originPlatform = leg.origin?.properties?.platformName
                val destPlatform = leg.destination?.properties?.platformName

                TransitLeg(
                    origin = originNameStr,
                    destination = destNameStr,
                    departureTime = depTime,
                    arrivalTime = arrTime,
                    transportationName = transportName,
                    transportationType = typeStr,
                    durationMillis = durationMillis,
                    originPlatform = originPlatform,
                    destinationPlatform = destPlatform,
                    lineCode = leg.transportation?.disassembledName,
                    towards = leg.transportation?.destination?.name
                )
            } ?: emptyList()

            val commuteResult = CommuteResult(
                durationMillis = totalDuration * 1000L,
                legs = transitLegs
            )
            commuteCache[cacheKey] = commuteResult
            commuteResult
        } catch (e: Exception) {
            android.util.Log.e("CommuteRepo", "Error fetching trip", e)
            null
        }
    }

    override suspend fun validateLocation(locationName: String): Boolean {
        if (locationName.isBlank()) return false
        if (BuildConfig.TFNSW_API_KEY.isBlank()) {
            return true
        }
        return try {
            val response = apiService.findStop(
                authHeader = "apikey ${BuildConfig.TFNSW_API_KEY}",
                nameSf = locationName
            )
            val locations = response.locations
            !locations.isNullOrEmpty()
        } catch (e: Exception) {
            android.util.Log.w("CommuteRepo", "TfNSW API error during validation, allowing entry: ${e.message}")
            true
        }
    }

    override suspend fun getLocationSuggestions(query: String): List<String> {
        if (query.isBlank()) return emptyList()
        if (BuildConfig.TFNSW_API_KEY.isBlank()) {
            return emptyList()
        }
        return try {
            val response = apiService.findStop(
                authHeader = "apikey ${BuildConfig.TFNSW_API_KEY}",
                nameSf = query
            )
            response.locations?.mapNotNull { it.name }?.distinct() ?: emptyList()
        } catch (e: Exception) {
            android.util.Log.w("CommuteRepo", "TfNSW API error during suggestion search: ${e.message}")
            emptyList()
        }
    }
}
