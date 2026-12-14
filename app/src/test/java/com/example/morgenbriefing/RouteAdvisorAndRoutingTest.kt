package com.example.morgenbriefing

import com.example.morgenbriefing.data.traffic.RisikoStufe
import com.example.morgenbriefing.data.traffic.RouteAdvisor
import com.example.morgenbriefing.data.traffic.RouteCandidate
import com.example.morgenbriefing.data.traffic.RoutingService
import com.example.morgenbriefing.data.traffic.TrafficRoute
import com.example.morgenbriefing.data.traffic.VerkehrsStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime

class RouteAdvisorAndRoutingTest {

    @Test
    fun `parses OSRM routes including alternative and midpoint waypoint`() {
        val osrmJson = """
            {
              "code": "Ok",
              "routes": [
                {
                  "duration": 1200.0,
                  "distance": 18400.0,
                  "legs": [{ "summary": "A5, B10", "steps": [] }]
                },
                {
                  "duration": 1320.0,
                  "distance": 16200.0,
                  "legs": [{
                    "summary": "L605, Kriegsstraße",
                    "steps": [
                      { "name": "Start", "maneuver": { "location": [8.40, 49.00] } },
                      { "name": "L605", "maneuver": { "location": [8.42, 49.01] } },
                      { "name": "Ziel", "maneuver": { "location": [8.45, 49.02] } }
                    ]
                  }]
                }
              ]
            }
        """.trimIndent()

        val routes = RoutingService.parseOsrmRoutesJson(osrmJson)
        assertEquals(2, routes.size)
        assertEquals("A5, B10", routes[0].summary)
        assertEquals(20, routes[0].durationMinutes)
        assertEquals(18.4, routes[0].distanceKm, 0.01)

        assertEquals("L605, Kriegsstraße", routes[1].summary)
        assertEquals(22, routes[1].durationMinutes)
        assertEquals(49.01, routes[1].waypointLat!!, 0.001)
        assertEquals(8.42, routes[1].waypointLon!!, 0.001)
    }

    @Test
    fun `recommends alternative route with explanation when primary highway is congested in rain and rush hour`() {
        val route = TrafficRoute(
            id = 1L,
            name = "Arbeitsweg",
            von = "Karlsruhe",
            nach = "Ettlingen",
            dauerMinuten = 20,
            verkehrslage = VerkehrsStatus.STAU.label
        )
        val candidates = listOf(
            RouteCandidate("A5 / Südtangente", durationMinutes = 20, distanceKm = 18.0),
            RouteCandidate("L605 / Bulacher Straße", durationMinutes = 22, distanceKm = 16.5, waypointLat = 48.98, waypointLon = 8.39)
        )
        val rain = Wetter(jetzt = 11.0, max = 14.0, min = 8.0, regenWahrscheinlichkeit = 80, code = 63)

        val advice = RouteAdvisor.analyzeRoute(
            route = route,
            candidates = candidates,
            wetter = rain,
            now = LocalTime.of(8, 10),
            dayOfWeek = DayOfWeek.MONDAY
        )

        assertNotNull(advice.bessereAlternative)
        assertEquals("L605 / Bulacher Straße", advice.bessereAlternative?.summary)
        assertTrue(advice.zeitErsparnisMinuten >= 2)
        assertEquals(RisikoStufe.HOCH, advice.risikoStufe)
        assertTrue(advice.erklaerung.contains("A5 / Südtangente"))
        assertTrue(advice.erklaerung.contains("L605 / Bulacher Straße"))
        assertTrue(advice.erklaerung.contains("Regen"))
    }

    @Test
    fun `keeps primary route when alternatives are slower`() {
        val route = TrafficRoute(
            id = 2L,
            name = "Büro",
            von = "A",
            nach = "B",
            dauerMinuten = 15,
            verkehrslage = VerkehrsStatus.FREIE_FAHRT.label
        )
        val candidates = listOf(
            RouteCandidate("Kriegsstraße", durationMinutes = 15, distanceKm = 8.0),
            RouteCandidate("Umgehungsstraße Nord", durationMinutes = 26, distanceKm = 14.2)
        )
        val clear = Wetter(jetzt = 20.0, max = 23.0, min = 13.0, regenWahrscheinlichkeit = 0, code = 0)

        val advice = RouteAdvisor.analyzeRoute(
            route = route,
            candidates = candidates,
            wetter = clear,
            now = LocalTime.of(11, 0),
            dayOfWeek = DayOfWeek.WEDNESDAY
        )

        assertNull(advice.bessereAlternative)
        assertEquals(0, advice.zeitErsparnisMinuten)
        assertEquals(RisikoStufe.NIEDRIG, advice.risikoStufe)
        assertTrue(advice.erklaerung.contains("Umgehungsstraße Nord"))
    }

    @Test
    fun `parses direct lat lon coordinates`() {
        val point = RoutingService.parseDirectCoordinates("49.0069, 8.4037")
        assertNotNull(point)
        assertEquals(49.0069, point!!.lat, 0.0001)
        assertEquals(8.4037, point.lon, 0.0001)
    }
}
