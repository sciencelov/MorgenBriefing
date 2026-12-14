package com.example.morgenbriefing.data.traffic

data class GeoPoint(
    val lat: Double,
    val lon: Double,
    val displayName: String = ""
)

data class RouteCandidate(
    val summary: String,
    val durationMinutes: Int,
    val distanceKm: Double,
    val waypointLat: Double? = null,
    val waypointLon: Double? = null
)

enum class RisikoStufe(val label: String) {
    NIEDRIG("Niedrig"),
    MITTEL("Mittel"),
    HOCH("Hoch")
}

enum class VerkehrsStatus(val label: String) {
    FREIE_FAHRT("Freie Fahrt 🟢"),
    LEICHTER_STAU("Leichter Stau 🟡"),
    STAU("Zähflüssig 🔴");

    fun next(): VerkehrsStatus = when (this) {
        FREIE_FAHRT -> LEICHTER_STAU
        LEICHTER_STAU -> STAU
        STAU -> FREIE_FAHRT
    }

    companion object {
        fun fromLabel(label: String): VerkehrsStatus =
            entries.firstOrNull { it.label == label } ?: when {
                label.contains("Stau", ignoreCase = true) && !label.contains("Leichter", ignoreCase = true) -> STAU
                label.contains("Zäh", ignoreCase = true) -> STAU
                label.contains("Leicht", ignoreCase = true) -> LEICHTER_STAU
                else -> FREIE_FAHRT
            }
    }
}

data class RouteAdvice(
    val titel: String,
    val erklaerung: String,
    val empfehlung: String,
    val risikoStufe: RisikoStufe,
    val geschaetzteDauerMinuten: Int,
    val zeitErsparnisMinuten: Int = 0,
    val bessereAlternative: RouteCandidate? = null,
    val quelleHinweis: String = ""
)

data class TrafficRoute(
    val id: Long,
    val name: String,
    val von: String,
    val nach: String,
    val dauerMinuten: Int,
    val verkehrslage: String,
    val distanzKm: Double? = null,
    val hauptachse: String? = null,
    val alternativen: List<RouteCandidate> = emptyList(),
    val bewertung: RouteAdvice? = null,
    val letztePruefung: String? = null,
    val startKoordinaten: GeoPoint? = null,
    val zielKoordinaten: GeoPoint? = null
)
