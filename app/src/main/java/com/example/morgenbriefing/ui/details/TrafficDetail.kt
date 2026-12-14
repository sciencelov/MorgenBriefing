package com.example.morgenbriefing.ui.details

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.BriefingViewModel
import com.example.morgenbriefing.VerkehrViewModel
import com.example.morgenbriefing.data.traffic.RisikoStufe
import com.example.morgenbriefing.data.traffic.RouteCandidate
import com.example.morgenbriefing.data.traffic.TrafficRoute
import com.example.morgenbriefing.data.traffic.VerkehrsStatus
import com.example.morgenbriefing.ui.components.*
import com.example.morgenbriefing.ui.theme.Emerald
import com.example.morgenbriefing.ui.theme.Orange
import com.example.morgenbriefing.ui.theme.Rose
import java.util.Locale

@Composable
fun KachelVerkehr(verkehr: VerkehrViewModel, modifier: Modifier, onClick: () -> Unit) {
    KachelRahmen(VerkehrFarben, "🚗", "Verkehr", 3, modifier, onClick) {
        val erste = verkehr.routen.firstOrNull()
        if (erste == null) {
            Text("Verkehr", color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("Route anlegen", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.weight(1f))
            Pill("Tippen")
        } else {
            val anzeigeMinuten = erste.bewertung?.geschaetzteDauerMinuten ?: erste.dauerMinuten
            Text("$anzeigeMinuten Min", color = Weiss, fontSize = 42.sp, fontWeight = FontWeight.Bold)
            Text(
                erste.bewertung?.titel ?: erste.name,
                color = Weiss.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(1f))
            val pillText = if ((erste.bewertung?.zeitErsparnisMinuten ?: 0) > 0) {
                "Alternativ -${erste.bewertung?.zeitErsparnisMinuten} Min"
            } else {
                erste.verkehrslage
            }
            Pill(pillText)
        }
    }
}

@Composable
fun VerkehrDetail(
    verkehr: VerkehrViewModel,
    briefingVm: BriefingViewModel,
    onZurueck: () -> Unit
) {
    val context = LocalContext.current
    val routen = verkehr.routen
    val aktuellesWetter = briefingVm.wetter

    var showCreateForm by rememberSaveable { mutableStateOf(routen.isEmpty()) }
    var name by rememberSaveable { mutableStateOf("") }
    var von by rememberSaveable { mutableStateOf("") }
    var nach by rememberSaveable { mutableStateOf("") }
    var dauer by rememberSaveable { mutableStateOf("15") }
    val verkehrsOptionen = remember { VerkehrsStatus.entries.map { it.label } }
    var gewaehlteLage by rememberSaveable { mutableStateOf(verkehrsOptionen[0]) }

    fun hinzu() {
        val d = dauer.toIntOrNull() ?: 15
        verkehr.hinzufuegen(name, von, nach, d, gewaehlteLage, aktuellesWetter)
        name = ""
        von = ""
        nach = ""
        dauer = "15"
        showCreateForm = false
    }

    DetailRahmen(
        VerkehrFarben, onZurueck,
        kopf = {
            KopfText("🚗 Verkehr & Routen", "${routen.size} Routen • Live-Analyse & Maps")
        }
    ) {
        verkehr.fehlerMeldung?.let { msg ->
            ErrorBanner(msg) { verkehr.fehlerZuruecksetzen() }
        }

        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().clickable { showCreateForm = !showCreateForm },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Neue Route hinzufügen",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(if (showCreateForm) "▲" else "▼", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (showCreateForm) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Bezeichnung (z.B. Arbeitsweg)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = von,
                            onValueChange = { von = it },
                            label = { Text("Von (Adresse/Stadt)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = nach,
                            onValueChange = { nach = it },
                            label = { Text("Nach (Adresse/Stadt)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dauer,
                            onValueChange = { dauer = it.filter(Char::isDigit) },
                            label = { Text("Basis (Min)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(110.dp)
                        )
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly) {
                            verkehrsOptionen.forEach { lage ->
                                FilterChip(
                                    selected = gewaehlteLage == lage,
                                    onClick = { gewaehlteLage = lage },
                                    label = { Text(lage.takeLast(2)) }
                                )
                            }
                        }
                    }
                    Button(
                        onClick = { hinzu() },
                        enabled = name.isNotBlank() && von.isNotBlank() && nach.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Route speichern & analysieren") }
                }
            }
        }

        if (routen.isEmpty()) {
            InfoKarte("Keine Routen", "Füge deine regelmäßigen Fahrstrecken mit Start- und Zieladresse hinzu.")
        } else {
            routen.forEach { r ->
                RouteAnalysisCard(
                    route = r,
                    isAnalyzing = verkehr.analysiertRouteId == r.id,
                    onAnalyze = { verkehr.routeAnalysieren(r, aktuellesWetter) },
                    onToggleStatus = {
                        val nextStatus = VerkehrsStatus.fromLabel(r.verkehrslage).next().label
                        verkehr.verkehrslageAktualisieren(r, nextStatus, r.dauerMinuten, aktuellesWetter)
                    },
                    onDelete = { verkehr.loeschen(r) },
                    onOpenMaps = { alt ->
                        openGoogleMapsDirections(
                            context = context,
                            route = r,
                            alternative = alt
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun RouteAnalysisCard(
    route: TrafficRoute,
    isAnalyzing: Boolean,
    onAnalyze: () -> Unit,
    onToggleStatus: () -> Unit,
    onDelete: () -> Unit,
    onOpenMaps: (RouteCandidate?) -> Unit
) {
    val advice = route.bewertung
    val riskColor = when (advice?.risikoStufe) {
        RisikoStufe.HOCH -> Rose
        RisikoStufe.MITTEL -> Orange
        else -> Emerald
    }

    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(route.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${route.von} ➔ ${route.nach}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    val est = advice?.geschaetzteDauerMinuten ?: route.dauerMinuten
                    Text("$est Min", fontWeight = FontWeight.Bold, color = Orange, style = MaterialTheme.typography.titleMedium)
                    route.distanzKm?.let { km ->
                        Text(
                            String.format(Locale.GERMANY, "%.1f km", km),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(route.verkehrslage, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                advice?.let {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = riskColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            "Risiko: ${it.risikoStufe.label}",
                            color = riskColor,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                route.letztePruefung?.let { ts ->
                    Text(
                        "• $ts",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (advice != null) {
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = if (advice.bessereAlternative != null) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    }
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            advice.titel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(advice.erklaerung, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Empfehlung: ${advice.empfehlung}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (advice.quelleHinweis.isNotBlank()) {
                            Text(
                                advice.quelleHinweis,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (route.alternativen.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Gefundene Routenoptionen:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    route.alternativen.forEachIndexed { idx, cand ->
                        val prefix = if (idx == 0) "Haupt" else "Alt $idx"
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "$prefix: ${cand.summary} (${cand.durationMinutes} Min, ${String.format(Locale.GERMANY, "%.1f km", cand.distanceKm)})",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (idx > 0) {
                                TextButton(onClick = { onOpenMaps(cand) }) { Text("Maps") }
                            }
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onOpenMaps(advice?.bessereAlternative) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (advice?.bessereAlternative != null) "Alternative in Maps" else "In Maps starten")
                }
                OutlinedButton(
                    onClick = onAnalyze,
                    enabled = !isAnalyzing
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Analysieren")
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onToggleStatus) { Text("Lage ändern") }
                if (advice?.bessereAlternative != null) {
                    TextButton(onClick = { onOpenMaps(null) }) { Text("Hauptroute in Maps") }
                }
                TextButton(onClick = onDelete) {
                    Text("Löschen", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

private fun openGoogleMapsDirections(
    context: Context,
    route: TrafficRoute,
    alternative: RouteCandidate?
) {
    val originParam = route.startKoordinaten?.let { "${it.lat},${it.lon}" } ?: route.von
    val destParam = route.zielKoordinaten?.let { "${it.lat},${it.lon}" } ?: route.nach
    val builder = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
        .appendQueryParameter("api", "1")
        .appendQueryParameter("origin", originParam)
        .appendQueryParameter("destination", destParam)
        .appendQueryParameter("travelmode", "driving")

    if (alternative?.waypointLat != null && alternative.waypointLon != null) {
        builder.appendQueryParameter("waypoints", "${alternative.waypointLat},${alternative.waypointLon}")
    }

    val uri = builder.build()
    val mapsIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        setPackage("com.google.android.apps.maps")
    }
    try {
        context.startActivity(mapsIntent)
    } catch (_: Exception) {
        val fallbackIntent = Intent(Intent.ACTION_VIEW, uri)
        try {
            context.startActivity(fallbackIntent)
        } catch (_: Exception) {
            Toast.makeText(context, "Keine Karten-App oder Browser gefunden.", Toast.LENGTH_SHORT).show()
        }
    }
}
