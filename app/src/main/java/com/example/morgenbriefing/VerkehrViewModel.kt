package com.example.morgenbriefing

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.morgenbriefing.data.storage.AtomicJsonStore
import com.example.morgenbriefing.data.traffic.GeoPoint
import com.example.morgenbriefing.data.traffic.RisikoStufe
import com.example.morgenbriefing.data.traffic.RouteAdvice
import com.example.morgenbriefing.data.traffic.RouteAdvisor
import com.example.morgenbriefing.data.traffic.RouteCandidate
import com.example.morgenbriefing.data.traffic.RoutingService
import com.example.morgenbriefing.data.traffic.TrafficRoute
import com.example.morgenbriefing.data.traffic.VerkehrsStatus
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class VerkehrViewModel(app: Application) : AndroidViewModel(app) {
    private val store = AtomicJsonStore(
        file = File(app.filesDir, "verkehr.json"),
        backupCorruptFile = true,
        fromJson = ::routeFromJson,
        toJson = ::routeToJson
    )
    private val routingService = RoutingService()

    var routen by mutableStateOf(store.loadList(::standardRouten))
        private set

    var analysiertRouteId by mutableStateOf<Long?>(null)
        private set

    var fehlerMeldung by mutableStateOf<String?>(null)
        private set

    private fun standardRouten(): List<TrafficRoute> = listOf(
        TrafficRoute(
            id = 1L,
            name = "Arbeitsweg",
            von = "Karlsruhe Hbf",
            nach = "Karlsruhe Marktplatz",
            dauerMinuten = 12,
            verkehrslage = VerkehrsStatus.FREIE_FAHRT.label
        )
    )

    private fun speichern(neu: List<TrafficRoute>) {
        routen = neu
        viewModelScope.launch { store.saveList(neu) }
    }

    fun hinzufuegen(
        name: String,
        von: String,
        nach: String,
        dauerMinuten: Int,
        verkehrslage: String,
        wetter: Wetter? = null
    ) {
        val n = name.trim()
        val s = von.trim()
        val z = nach.trim()
        if (n.isEmpty() || s.isEmpty() || z.isEmpty()) return

        val initial = TrafficRoute(
            id = System.currentTimeMillis(),
            name = n,
            von = s,
            nach = z,
            dauerMinuten = dauerMinuten.coerceAtLeast(1),
            verkehrslage = verkehrslage
        )
        val mitAdvice = initial.copy(
            bewertung = RouteAdvisor.analyzeRoute(initial, emptyList(), wetter)
        )
        speichern(routen + mitAdvice)
        routeAnalysieren(mitAdvice, wetter)
    }

    fun loeschen(r: TrafficRoute) {
        speichern(routen.filter { it.id != r.id })
    }

    fun verkehrslageAktualisieren(
        r: TrafficRoute,
        neueLage: String,
        neueDauer: Int,
        wetter: Wetter? = null
    ) {
        val basis = r.copy(verkehrslage = neueLage, dauerMinuten = neueDauer)
        val aktualisierteBewertung = RouteAdvisor.analyzeRoute(basis, basis.alternativen, wetter)
        val aktualisiert = basis.copy(bewertung = aktualisierteBewertung)
        speichern(routen.map { if (it.id == r.id) aktualisiert else it })
    }

    fun routeAnalysieren(r: TrafficRoute, wetter: Wetter?) {
        if (analysiertRouteId != null) return
        viewModelScope.launch {
            analysiertRouteId = r.id
            fehlerMeldung = null
            routingService.fetchRoutes(r.von, r.nach)
                .onSuccess { lookup ->
                    val haupt = lookup.candidates.first()
                    val basisRoute = r.copy(
                        dauerMinuten = haupt.durationMinutes,
                        distanzKm = haupt.distanceKm,
                        hauptachse = haupt.summary,
                        alternativen = lookup.candidates,
                        startKoordinaten = lookup.start,
                        zielKoordinaten = lookup.destination,
                        letztePruefung = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                    )
                    val advice = RouteAdvisor.analyzeRoute(basisRoute, lookup.candidates, wetter)
                    val fertig = basisRoute.copy(bewertung = advice)
                    speichern(routen.map { if (it.id == r.id) fertig else it })
                }
                .onFailure { err ->
                    val offlineAdvice = RouteAdvisor.analyzeRoute(r, r.alternativen, wetter)
                    val fallbackRoute = r.copy(bewertung = offlineAdvice)
                    speichern(routen.map { if (it.id == r.id) fallbackRoute else it })
                    fehlerMeldung = err.message ?: "Routenabfrage fehlgeschlagen"
                }
            analysiertRouteId = null
        }
    }

    fun bewertungenMitWetterAktualisieren(wetter: Wetter?) {
        if (routen.isEmpty()) return
        val aktualisiert = routen.map { r ->
            r.copy(bewertung = RouteAdvisor.analyzeRoute(r, r.alternativen, wetter))
        }
        speichern(aktualisiert)
    }

    fun fehlerZuruecksetzen() {
        fehlerMeldung = null
    }

    private companion object {
        fun routeFromJson(o: JSONObject): TrafficRoute {
            val altsArr = o.optJSONArray("alternativen")
            val alts = if (altsArr != null) {
                List(altsArr.length()) { idx -> candidateFromJson(altsArr.getJSONObject(idx)) }
            } else emptyList()

            val adviceObj = o.optJSONObject("bewertung")
            val startObj = o.optJSONObject("startKoordinaten")
            val endObj = o.optJSONObject("zielKoordinaten")

            return TrafficRoute(
                id = o.getLong("id"),
                name = o.getString("name"),
                von = o.getString("von"),
                nach = o.getString("nach"),
                dauerMinuten = o.optInt("dauerMinuten", 15),
                verkehrslage = o.optString("verkehrslage", VerkehrsStatus.FREIE_FAHRT.label),
                distanzKm = if (o.has("distanzKm") && !o.isNull("distanzKm")) o.getDouble("distanzKm") else null,
                hauptachse = o.optString("hauptachse", "").ifBlank { null },
                alternativen = alts,
                bewertung = adviceObj?.let(::adviceFromJson),
                letztePruefung = o.optString("letztePruefung", "").ifBlank { null },
                startKoordinaten = startObj?.let(::geoFromJson),
                zielKoordinaten = endObj?.let(::geoFromJson)
            )
        }

        fun routeToJson(r: TrafficRoute): JSONObject = JSONObject().apply {
            put("id", r.id)
            put("name", r.name)
            put("von", r.von)
            put("nach", r.nach)
            put("dauerMinuten", r.dauerMinuten)
            put("verkehrslage", r.verkehrslage)
            r.distanzKm?.let { put("distanzKm", it) }
            r.hauptachse?.let { put("hauptachse", it) }
            if (r.alternativen.isNotEmpty()) {
                put("alternativen", JSONArray().apply { r.alternativen.forEach { put(candidateToJson(it)) } })
            }
            r.bewertung?.let { put("bewertung", adviceToJson(it)) }
            r.letztePruefung?.let { put("letztePruefung", it) }
            r.startKoordinaten?.let { put("startKoordinaten", geoToJson(it)) }
            r.zielKoordinaten?.let { put("zielKoordinaten", geoToJson(it)) }
        }

        fun candidateFromJson(o: JSONObject) = RouteCandidate(
            summary = o.optString("summary", "Route"),
            durationMinutes = o.optInt("durationMinutes", 15),
            distanceKm = o.optDouble("distanceKm", 0.0),
            waypointLat = if (o.has("waypointLat") && !o.isNull("waypointLat")) o.getDouble("waypointLat") else null,
            waypointLon = if (o.has("waypointLon") && !o.isNull("waypointLon")) o.getDouble("waypointLon") else null
        )

        fun candidateToJson(c: RouteCandidate) = JSONObject().apply {
            put("summary", c.summary)
            put("durationMinutes", c.durationMinutes)
            put("distanceKm", c.distanceKm)
            c.waypointLat?.let { put("waypointLat", it) }
            c.waypointLon?.let { put("waypointLon", it) }
        }

        fun adviceFromJson(o: JSONObject) = RouteAdvice(
            titel = o.optString("titel", ""),
            erklaerung = o.optString("erklaerung", ""),
            empfehlung = o.optString("empfehlung", ""),
            risikoStufe = runCatching { RisikoStufe.valueOf(o.optString("risikoStufe", RisikoStufe.NIEDRIG.name)) }
                .getOrDefault(RisikoStufe.NIEDRIG),
            geschaetzteDauerMinuten = o.optInt("geschaetzteDauerMinuten", 15),
            zeitErsparnisMinuten = o.optInt("zeitErsparnisMinuten", 0),
            bessereAlternative = o.optJSONObject("bessereAlternative")?.let(::candidateFromJson),
            quelleHinweis = o.optString("quelleHinweis", "")
        )

        fun adviceToJson(a: RouteAdvice) = JSONObject().apply {
            put("titel", a.titel)
            put("erklaerung", a.erklaerung)
            put("empfehlung", a.empfehlung)
            put("risikoStufe", a.risikoStufe.name)
            put("geschaetzteDauerMinuten", a.geschaetzteDauerMinuten)
            put("zeitErsparnisMinuten", a.zeitErsparnisMinuten)
            a.bessereAlternative?.let { put("bessereAlternative", candidateToJson(it)) }
            put("quelleHinweis", a.quelleHinweis)
        }

        fun geoFromJson(o: JSONObject) = GeoPoint(
            lat = o.getDouble("lat"),
            lon = o.getDouble("lon"),
            displayName = o.optString("displayName", "")
        )

        fun geoToJson(g: GeoPoint) = JSONObject()
            .put("lat", g.lat)
            .put("lon", g.lon)
            .put("displayName", g.displayName)
    }
}
