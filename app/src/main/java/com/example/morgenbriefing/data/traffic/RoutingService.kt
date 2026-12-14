package com.example.morgenbriefing.data.traffic

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

data class RoutingLookupResult(
    val start: GeoPoint,
    val destination: GeoPoint,
    val candidates: List<RouteCandidate>
)

/**
 * Keyless geocoding + multi-alternative driving route lookup using OpenStreetMap Nominatim and OSRM.
 */
class RoutingService(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val httpGet: (String) -> String = ::defaultHttpGet
) {
    private val geocodeCache = ConcurrentHashMap<String, GeoPoint>()

    suspend fun fetchRoutes(fromQuery: String, toQuery: String): Result<RoutingLookupResult> =
        withContext(ioDispatcher) {
            runCatching {
                val start = resolveLocation(fromQuery)
                val end = resolveLocation(toQuery)
                val osrmUrl = String.format(
                    Locale.US,
                    "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?alternatives=3&overview=false&steps=true",
                    start.lon,
                    start.lat,
                    end.lon,
                    end.lat
                )
                val json = httpGet(osrmUrl)
                val candidates = parseOsrmRoutesJson(json)
                if (candidates.isEmpty()) {
                    throw IOException("Keine befahrbare Route zwischen „$fromQuery“ und „$toQuery“ gefunden.")
                }
                RoutingLookupResult(start = start, destination = end, candidates = candidates)
            }
        }

    private fun resolveLocation(rawQuery: String): GeoPoint {
        val trimmed = rawQuery.trim()
        parseDirectCoordinates(trimmed)?.let { return it }

        val cacheKey = trimmed.lowercase(Locale.ROOT)
        geocodeCache[cacheKey]?.let { return it }

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val url = "https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=1&addressdetails=0"
        val response = httpGet(url)
        val point = parseNominatimJson(response, trimmed)
            ?: throw IOException("Ort nicht gefunden: „$trimmed“. Tipp: Stadt oder Straße mitangeben.")
        geocodeCache[cacheKey] = point
        return point
    }

    internal companion object {
        private val coordRegex = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*$""")

        internal fun parseDirectCoordinates(input: String): GeoPoint? {
            val match = coordRegex.matchEntire(input) ?: return null
            val lat = match.groupValues[1].toDoubleOrNull() ?: return null
            val lon = match.groupValues[2].toDoubleOrNull() ?: return null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            return GeoPoint(lat = lat, lon = lon, displayName = input)
        }

        internal fun parseNominatimJson(jsonText: String, fallbackName: String): GeoPoint? {
            val arr = JSONArray(jsonText)
            if (arr.length() == 0) return null
            val first = arr.getJSONObject(0)
            val lat = first.getString("lat").toDoubleOrNull() ?: return null
            val lon = first.getString("lon").toDoubleOrNull() ?: return null
            val display = first.optString("display_name", fallbackName).ifBlank { fallbackName }
            return GeoPoint(lat = lat, lon = lon, displayName = display)
        }

        internal fun parseOsrmRoutesJson(jsonText: String): List<RouteCandidate> {
            val root = JSONObject(jsonText)
            if (root.optString("code") != "Ok") return emptyList()
            val routes = root.optJSONArray("routes") ?: return emptyList()
            val list = mutableListOf<RouteCandidate>()

            for (i in 0 until routes.length()) {
                val r = routes.getJSONObject(i)
                val durationMin = (r.optDouble("duration", 0.0) / 60.0).roundToInt().coerceAtLeast(1)
                val distanceKm = ((r.optDouble("distance", 0.0) / 100.0).roundToInt() / 10.0)
                val legs = r.optJSONArray("legs")
                val leg0 = if (legs != null && legs.length() > 0) legs.getJSONObject(0) else null

                val summary = buildRouteSummary(leg0, i)
                val waypoint = extractMidpointWaypoint(leg0)
                list += RouteCandidate(
                    summary = summary,
                    durationMinutes = durationMin,
                    distanceKm = distanceKm,
                    waypointLat = waypoint?.first,
                    waypointLon = waypoint?.second
                )
            }
            return list
        }

        private fun buildRouteSummary(leg: JSONObject?, index: Int): String {
            val rawSummary = leg?.optString("summary", "").orEmpty().trim()
            if (rawSummary.isNotBlank()) return rawSummary

            val steps = leg?.optJSONArray("steps") ?: return "Route ${index + 1}"
            val roads = linkedSetOf<String>()
            for (s in 0 until steps.length()) {
                val step = steps.getJSONObject(s)
                val ref = step.optString("ref", "").trim()
                val name = step.optString("name", "").trim()
                val label = ref.ifBlank { name }
                if (label.isNotBlank()) roads += label
                if (roads.size >= 2) break
            }
            return if (roads.isNotEmpty()) roads.joinToString(" / ") else "Route ${index + 1}"
        }

        private fun extractMidpointWaypoint(leg: JSONObject?): Pair<Double, Double>? {
            val steps = leg?.optJSONArray("steps") ?: return null
            if (steps.length() < 3) return null
            val midStep = steps.getJSONObject(steps.length() / 2)
            val maneuver = midStep.optJSONObject("maneuver") ?: return null
            val loc = maneuver.optJSONArray("location") ?: return null
            if (loc.length() < 2) return null
            val lon = loc.getDouble(0)
            val lat = loc.getDouble(1)
            return lat to lon
        }

        private fun defaultHttpGet(urlString: String): String {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "MorgenBriefing-Android/1.0")
                setRequestProperty("Accept", "application/json")
            }
            return try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    throw IOException("HTTP $code von Routing-Dienst")
                }
                body
            } finally {
                conn.disconnect()
            }
        }
    }
}
