package com.example.kairo.data

import android.content.Context
import android.location.Geocoder
import com.example.kairo.domain.model.CAR
import com.example.kairo.domain.model.CommuteResult
import com.example.kairo.domain.model.TransitLeg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Driving. Android's own search finds the places; the free OpenStreetMap (Valhalla) server plans the road.
 * shortcut: no live traffic, only the padding in [CarSettings.traffic]; live traffic needs a paid Google Routes key.
 */
class Road(context: Context) {
    private val app = context.applicationContext

    suspend fun drive(from: String, to: String, time: Long, macro: String, car: CarSettings): CommuteResult? = withContext(Dispatchers.IO) {
        val a = find(from) ?: return@withContext null
        val b = find(to) ?: return@withContext null
        val key = "$a|$b|${car.avoid}"
        val route = routes[key] ?: runCatching { ask(a, b, car.avoid) }.getOrNull()?.also { routes[key] = it } ?: return@withContext null
        // Hours and hours away means the name matched some other place.
        if (route.seconds >= 8 * 3600) return@withContext null
        val drive = maxOf(1, ceil(route.seconds * (1 + car.traffic / 100.0) / 60).toInt()) * 60_000L
        trip(from, to, time, macro, drive, car.parking * 60_000L, route.km, route.extras)
    }

    /** Whether the phone's search knows a place. With no search to ask, the place is let through. */
    suspend fun knows(place: String): Boolean = !Geocoder.isPresent() || withContext(Dispatchers.IO) { find(place) != null }

    @Suppress("DEPRECATION") // The newer call needs Android 13.
    private suspend fun find(name: String): Pair<Double, Double>? = places[name] ?: withTimeoutOrNull(10_000) {
        runCatching {
            // Looks around Sydney first, but finds places elsewhere too.
            val geocoder = Geocoder(app, Locale.getDefault())
            (geocoder.getFromLocationName(name, 1, -34.6, 150.2, -33.0, 151.8)?.firstOrNull() ?: geocoder.getFromLocationName(name, 1)?.firstOrNull())
                ?.let { it.latitude to it.longitude }
        }.getOrNull()
    }?.also { places[name] = it }

    private class Route(val seconds: Double, val km: Double, val extras: List<String>)

    private fun ask(a: Pair<Double, Double>, b: Pair<Double, Double>, avoid: List<String>): Route? {
        val options = JSONObject()
        if ("tolls" in avoid) options.put("use_tolls", 0)
        if ("highways" in avoid) options.put("use_highways", 0)
        if ("ferries" in avoid) options.put("use_ferry", 0)
        fun point(p: Pair<Double, Double>) = JSONObject().put("lat", p.first).put("lon", p.second)
        val body = JSONObject().put("locations", JSONArray().put(point(a)).put(point(b))).put("costing", "auto")
            .put("costing_options", JSONObject().put("auto", options)).put("units", "kilometers").put("directions_type", "none")
        val request = Request.Builder().url(SERVER).header("User-Agent", "kairo-planner")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val s = JSONObject(response.body!!.string()).getJSONObject("trip").getJSONObject("summary")
            val extras = listOfNotNull("tolls".takeIf { s.optBoolean("has_toll") }, "ferry".takeIf { s.optBoolean("has_ferry") })
            return Route(s.getDouble("time"), s.getDouble("length"), extras)
        }
    }

    companion object {
        private const val SERVER = "https://valhalla1.openstreetmap.de/route"
        private val http by lazy { OkHttpClient() }
        private val places = ConcurrentHashMap<String, Pair<Double, Double>>()
        private val routes = ConcurrentHashMap<String, Route>()

        /** The drive, then parking and walking in. Nothing to park for when you're driving home. */
        fun trip(from: String, to: String, time: Long, macro: String, drive: Long, parking: Long, km: Double, extras: List<String> = emptyList()): CommuteResult {
            val leave = if (macro == "arr") time - parking - drive else time
            val there = leave + drive
            fun iso(t: Long) = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(t))
            val far = if (km < 1) "${(km * 10).toInt() * 100} m" else "${km.roundToInt()} km"
            val name = (listOf(far) + extras).joinToString(" · ")
            val legs = mutableListOf(TransitLeg(from, to, iso(leave), iso(there), name, CAR, drive))
            if (parking > 0) legs += TransitLeg("Park near ${to.substringBefore(',')}", to, iso(there), iso(there + parking), "Park and walk in", "Walk", parking)
            return CommuteResult(drive + parking, legs)
        }
    }
}
