package com.example.kairo.domain.model

data class CommuteResult(
    val durationMillis: Long,
    val legs: List<TransitLeg>
)

data class TransitLeg(
    val origin: String,
    val destination: String,
    val departureTime: String,
    val arrivalTime: String,
    val transportationName: String,
    val transportationType: String, // "Train", "Bus", "Walk", etc.
    val durationMillis: Long,
    val originPlatform: String? = null,
    val destinationPlatform: String? = null,
    val lineCode: String? = null,   // "T1", "M1", "610X": what the badge shows
    val towards: String? = null     // the service's final stop, e.g. "Hornsby"
)

/** TfNSW leg times are UTC ISO strings like "2026-12-14T23:12:00Z". */
fun parseTfnswTime(iso: String?): Long? {
    if (iso.isNullOrBlank()) return null
    return try {
        java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            .parse(iso)?.time
    } catch (e: Exception) {
        null
    }
}
