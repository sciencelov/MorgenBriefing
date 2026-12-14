package com.example.morgenbriefing.data.traffic

import com.example.morgenbriefing.Wetter
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Intelligent traffic & route interpreter combining OSRM route candidates,
 * live weather conditions, time-of-day rush hours, and user-reported congestion.
 */
object RouteAdvisor {

    private val highwayRegex = Regex("""\b(A\s?\d+|B\s?\d+|Autobahn|Tangente|Ring|Schnellstraße)\b""", RegexOption.IGNORE_CASE)

    fun analyzeRoute(
        route: TrafficRoute,
        candidates: List<RouteCandidate>,
        wetter: Wetter?,
        now: LocalTime = LocalTime.now(),
        dayOfWeek: DayOfWeek = LocalDate.now().dayOfWeek
    ): RouteAdvice {
        val status = VerkehrsStatus.fromLabel(route.verkehrslage)
        val isWeekday = dayOfWeek != DayOfWeek.SATURDAY && dayOfWeek != DayOfWeek.SUNDAY
        val isMorningRush = isWeekday && now.hour in 7..9
        val isEveningRush = isWeekday && now.hour in 16..18
        val isRushHour = isMorningRush || isEveningRush

        val weatherPenalty = weatherDelayRatio(wetter)
        val weatherLabel = weatherFactorLabel(wetter)
        val rushLabel = when {
            isMorningRush -> "morgendlicher Berufsverkehr"
            isEveningRush -> "abendlicher Feierabendverkehr"
            else -> null
        }

        if (candidates.isEmpty()) {
            return buildOfflineAdvice(route, status, weatherPenalty, weatherLabel, isRushHour, rushLabel)
        }

        val primary = candidates.first()
        val primaryIsHighway = isMajorArterial(primary.summary)
        val primaryEst = estimateAdjustedMinutes(
            baseMinutes = primary.durationMinutes,
            status = status,
            isMajorRoad = primaryIsHighway,
            weatherPenalty = weatherPenalty,
            isRushHour = isRushHour,
            isPrimaryRoute = true
        )

        val alternatives = candidates.drop(1)
        val evaluatedAlts = alternatives.map { alt ->
            val altIsHighway = isMajorArterial(alt.summary)
            val altEst = estimateAdjustedMinutes(
                baseMinutes = alt.durationMinutes,
                status = status,
                isMajorRoad = altIsHighway,
                weatherPenalty = weatherPenalty,
                isRushHour = isRushHour,
                isPrimaryRoute = false
            )
            alt to altEst
        }

        val bestAltPair = evaluatedAlts.minByOrNull { it.second }
        val risk = calculateRisk(status, weatherPenalty, isRushHour)

        if (bestAltPair != null) {
            val (bestAlt, bestAltEst) = bestAltPair
            val savedMinutes = primaryEst - bestAltEst
            val minorDetour = (bestAlt.distanceKm - primary.distanceKm) <= 4.0

            // Recommend alternative when it actually saves time OR matches time while bypassing congested major highway
            val bypassesCongestedHighway = primaryIsHighway &&
                !isMajorArterial(bestAlt.summary) &&
                status != VerkehrsStatus.FREIE_FAHRT &&
                bestAltEst <= primaryEst + 1 &&
                minorDetour

            if (savedMinutes >= 2 || bypassesCongestedHighway) {
                val effectiveSaving = savedMinutes.coerceAtLeast(1)
                val factors = buildFactorList(status, weatherLabel, rushLabel)
                val explanation = buildString {
                    append("Hauptroute über „${primary.summary}“ (${primary.durationMinutes} Min Basis, ${formatKm(primary.distanceKm)}) ")
                    if (factors.isNotEmpty()) {
                        append("ist durch ${factors.joinToString(", ")} belastet (ca. $primaryEst Min). ")
                    } else {
                        append("dauert aktuell ca. $primaryEst Min. ")
                    }
                    append("Die Alternative über „${bestAlt.summary}“ (${formatKm(bestAlt.distanceKm)}, ca. $bestAltEst Min) ")
                    if (bypassesCongestedHighway && savedMinutes < 2) {
                        append("umgeht die belastete Hauptachse und bietet ein stabileres Durchkommen.")
                    } else {
                        append("spart voraussichtlich rund $effectiveSaving Min Fahrzeit.")
                    }
                }
                return RouteAdvice(
                    titel = "Ausweichroute über ${bestAlt.summary}",
                    erklaerung = explanation,
                    empfehlung = "Alternative in Maps starten (~$bestAltEst Min statt ~$primaryEst Min)",
                    risikoStufe = risk,
                    geschaetzteDauerMinuten = bestAltEst,
                    zeitErsparnisMinuten = effectiveSaving,
                    bessereAlternative = bestAlt,
                    quelleHinweis = "OSRM-Routenvergleich + Wetter/Tageszeit"
                )
            }
        }

        val bufferMinutes = (primaryEst - primary.durationMinutes).coerceAtLeast(0)
        val factors = buildFactorList(status, weatherLabel, rushLabel)
        val explanation = buildString {
            append("Hauptroute über „${primary.summary}“ (${primary.durationMinutes} Min Basis, ${formatKm(primary.distanceKm)}) ")
            if (factors.isNotEmpty()) {
                append("hat durch ${factors.joinToString(", ")} ca. +$bufferMinutes Min Pufferbedarf (gesamt ~$primaryEst Min). ")
            } else {
                append("läuft voraussichtlich störungsfrei (~$primaryEst Min). ")
            }
            if (bestAltPair != null) {
                val (alt, altEst) = bestAltPair
                val diff = (altEst - primaryEst).coerceAtLeast(1)
                append("Geprüfte Alternative „${alt.summary}“ (${formatKm(alt.distanceKm)}) wäre ca. $diff Min langsamer.")
            } else {
                append("Keine schnellere Alternativroute verfügbar.")
            }
        }

        val action = when {
            bufferMinutes >= 5 -> "$bufferMinutes Min früher losfahren • Live-Stau in Maps prüfen"
            status == VerkehrsStatus.FREIE_FAHRT && weatherPenalty == 0.0 -> "Hauptroute beibehalten • Reguläre Abfahrt"
            else -> "Hauptroute beibehalten • ${bufferMinutes.coerceAtLeast(2)} Min Puffer einplanen"
        }

        return RouteAdvice(
            titel = if (bufferMinutes >= 5) "Hauptroute mit Puffer (${primary.summary})" else "Hauptroute optimal (${primary.summary})",
            erklaerung = explanation,
            empfehlung = action,
            risikoStufe = risk,
            geschaetzteDauerMinuten = primaryEst,
            zeitErsparnisMinuten = 0,
            bessereAlternative = null,
            quelleHinweis = "OSRM-Routenvergleich + Wetter/Tageszeit"
        )
    }

    private fun buildOfflineAdvice(
        route: TrafficRoute,
        status: VerkehrsStatus,
        weatherPenalty: Double,
        weatherLabel: String?,
        isRushHour: Boolean,
        rushLabel: String?
    ): RouteAdvice {
        val est = estimateAdjustedMinutes(
            baseMinutes = route.dauerMinuten.coerceAtLeast(1),
            status = status,
            isMajorRoad = true,
            weatherPenalty = weatherPenalty,
            isRushHour = isRushHour,
            isPrimaryRoute = true
        )
        val buffer = (est - route.dauerMinuten).coerceAtLeast(0)
        val factors = buildFactorList(status, weatherLabel, rushLabel)
        val risk = calculateRisk(status, weatherPenalty, isRushHour)

        val explanation = if (factors.isEmpty()) {
            "Aktuell keine besonderen Verzögerungsfaktoren erkannt. Geschätzte Fahrzeit: ca. $est Min."
        } else {
            "Aktive Einflussfaktoren: ${factors.joinToString(", ")}. Geschätzte Fahrzeit inkl. Puffer: ca. $est Min (+$buffer Min)."
        }
        val recommendation = if (buffer >= 4) {
            "$buffer Min früher starten und Ausweichroute direkt in Google Maps prüfen"
        } else {
            "Normale Abfahrt • Optional Live-Verkehr in Maps öffnen"
        }

        return RouteAdvice(
            titel = if (buffer >= 4) "Erhöhter Zeitpuffer nötig" else "Lage im Rahmen",
            erklaerung = explanation,
            empfehlung = recommendation,
            risikoStufe = risk,
            geschaetzteDauerMinuten = est,
            zeitErsparnisMinuten = 0,
            bessereAlternative = null,
            quelleHinweis = "Lokale Bewertung (tippe „Route analysieren“ für echte Alternativen)"
        )
    }

    internal fun estimateAdjustedMinutes(
        baseMinutes: Int,
        status: VerkehrsStatus,
        isMajorRoad: Boolean,
        weatherPenalty: Double,
        isRushHour: Boolean,
        isPrimaryRoute: Boolean
    ): Int {
        val statusRatio = when (status) {
            VerkehrsStatus.FREIE_FAHRT -> 0.0
            VerkehrsStatus.LEICHTER_STAU -> if (isPrimaryRoute) (if (isMajorRoad) 0.22 else 0.14) else 0.08
            VerkehrsStatus.STAU -> if (isPrimaryRoute) (if (isMajorRoad) 0.42 else 0.25) else 0.12
        }
        val rushRatio = if (isRushHour) {
            if (isPrimaryRoute) (if (isMajorRoad) 0.18 else 0.10) else 0.07
        } else 0.0

        val totalRatio = statusRatio + rushRatio + weatherPenalty
        return (baseMinutes * (1.0 + totalRatio)).roundToInt().coerceAtLeast(baseMinutes)
    }

    private fun weatherDelayRatio(wetter: Wetter?): Double = when (wetter?.code) {
        null -> 0.0
        in listOf(95, 96, 99, 71, 73, 75, 77, 85, 86) -> 0.25
        in listOf(45, 48, 61, 63, 65, 66, 67, 80, 81, 82) -> 0.15
        in listOf(51, 53, 55, 56, 57) -> 0.08
        else -> 0.0
    }

    private fun weatherFactorLabel(wetter: Wetter?): String? = when (wetter?.code) {
        null -> null
        in listOf(95, 96, 99) -> "Gewitter (+Brems-/Sichtpuffer)"
        in listOf(71, 73, 75, 77, 85, 86) -> "Schnee/Glättegefahr"
        in listOf(61, 63, 65, 66, 67, 80, 81, 82) -> "Regen / nasse Fahrbahn"
        in listOf(45, 48) -> "Nebel / eingeschränkte Sicht"
        in listOf(51, 53, 55, 56, 57) -> "leichter Nieselregen"
        else -> null
    }

    private fun calculateRisk(status: VerkehrsStatus, weatherPenalty: Double, isRushHour: Boolean): RisikoStufe {
        val score = (when (status) {
            VerkehrsStatus.FREIE_FAHRT -> 0
            VerkehrsStatus.LEICHTER_STAU -> 2
            VerkehrsStatus.STAU -> 4
        }) + (if (weatherPenalty >= 0.15) 2 else if (weatherPenalty > 0.0) 1 else 0) + (if (isRushHour) 1 else 0)
        return when {
            score >= 4 -> RisikoStufe.HOCH
            score >= 2 -> RisikoStufe.MITTEL
            else -> RisikoStufe.NIEDRIG
        }
    }

    private fun buildFactorList(
        status: VerkehrsStatus,
        weatherLabel: String?,
        rushLabel: String?
    ): List<String> = buildList {
        if (status != VerkehrsStatus.FREIE_FAHRT) add(status.label.substringBefore(" 🟡").substringBefore(" 🔴"))
        if (rushLabel != null) add(rushLabel)
        if (weatherLabel != null) add(weatherLabel)
    }

    private fun isMajorArterial(summary: String): Boolean = highwayRegex.containsMatchIn(summary)

    private fun formatKm(km: Double): String = String.format(Locale.GERMANY, "%.1f km", km)
}
