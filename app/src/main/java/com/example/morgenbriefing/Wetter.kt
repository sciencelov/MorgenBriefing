package com.example.morgenbriefing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Wetter(
    val jetzt: Double,
    val max: Double,
    val min: Double,
    val regenWahrscheinlichkeit: Int,
    val code: Int
)

// Beispielwerte (Karlsruhe), ändere sie auf deinen Ort
const val LAT = 49.0069
const val LON = 8.4037

suspend fun ladeWetter(): Wetter = withContext(Dispatchers.IO) {
    val url = URL(
        "https://api.open-meteo.com/v1/forecast?latitude=$LAT&longitude=$LON" +
                "&current=temperature_2m,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=1"
    )
    val verbindung = url.openConnection() as HttpURLConnection
    try {
        verbindung.connectTimeout = 10_000
        verbindung.readTimeout = 10_000
        val text = verbindung.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(text)
        val aktuell = json.getJSONObject("current")
        val tag = json.getJSONObject("daily")
        Wetter(
            jetzt = aktuell.getDouble("temperature_2m"),
            code = aktuell.getInt("weather_code"),
            max = tag.getJSONArray("temperature_2m_max").getDouble(0),
            min = tag.getJSONArray("temperature_2m_min").getDouble(0),
            regenWahrscheinlichkeit = tag.getJSONArray("precipitation_probability_max").optInt(0)
        )
    } finally {
        verbindung.disconnect()
    }
}

fun wetterText(code: Int): String = when (code) {
    0 -> "Klar"
    1 -> "Überwiegend klar"
    2 -> "Teils bewölkt"
    3 -> "Bedeckt"
    45, 48 -> "Nebel"
    51, 53, 55, 56, 57 -> "Nieselregen"
    61, 63, 65, 66, 67 -> "Regen"
    71, 73, 75, 77 -> "Schnee"
    80, 81, 82 -> "Regenschauer"
    85, 86 -> "Schneeschauer"
    95, 96, 99 -> "Gewitter"
    else -> "Unbekannt"
}