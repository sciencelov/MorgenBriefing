package com.example.morgenbriefing.ui.details

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.VerkehrViewModel
import com.example.morgenbriefing.data.traffic.TrafficRoute
import com.example.morgenbriefing.ui.components.*

@Composable
fun KachelVerkehr(verkehr: VerkehrViewModel, modifier: Modifier, onClick: () -> Unit) {
    KachelRahmen(VerkehrFarben, "🚗", "Verkehr", 3, modifier, onClick) {
        val route = verkehr.routen.firstOrNull()
        if (route == null) {
            Text("Verkehr", color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("Strecke speichern", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.weight(1f))
            Pill("Tippen")
        } else {
            Text(route.name, color = Weiss, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${route.von} → ${route.nach}",
                color = Weiss.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(1f))
            Pill("Strecke gespeichert")
        }
    }
}

@Composable
fun VerkehrDetail(
    verkehr: VerkehrViewModel,
    onZurueck: () -> Unit
) {
    val context = LocalContext.current
    val routen = verkehr.routen
    var showCreateForm by rememberSaveable { mutableStateOf(routen.isEmpty()) }
    var name by rememberSaveable { mutableStateOf("") }
    var von by rememberSaveable { mutableStateOf("") }
    var nach by rememberSaveable { mutableStateOf("") }

    fun hinzu() {
        verkehr.hinzufuegen(name, von, nach)
        name = ""
        von = ""
        nach = ""
        showCreateForm = false
    }

    DetailRahmen(
        VerkehrFarben,
        onZurueck,
        kopf = {
            KopfText("🚗 Meine Strecken", "${routen.size} gespeichert • optional in Maps öffnen")
        }
    ) {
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
                        "Strecke hinzufügen",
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
                        label = { Text("Bezeichnung (z. B. Arbeitsweg)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = von,
                        onValueChange = { von = it },
                        label = { Text("Start") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = nach,
                        onValueChange = { nach = it },
                        label = { Text("Ziel") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "MorgenBriefing speichert deine Strecke. Live-Verkehr und Navigation kannst du bei Bedarf in Maps ansehen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { hinzu() },
                        enabled = name.isNotBlank() && von.isNotBlank() && nach.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Strecke speichern")
                    }
                }
            }
        }

        if (routen.isEmpty()) {
            InfoKarte("Noch keine Strecke", "Speichere deinen Arbeitsweg oder eine andere regelmäßige Strecke.")
        } else {
            routen.forEach { route ->
                GespeicherteRoute(
                    route = route,
                    onOpenMaps = { openMapsDirections(context, route) },
                    onDelete = { verkehr.loeschen(route) }
                )
            }
        }
    }
}

@Composable
private fun GespeicherteRoute(
    route: TrafficRoute,
    onOpenMaps: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(route.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text(
                "${route.von} → ${route.nach}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = onOpenMaps, modifier = Modifier.weight(1f)) {
                    Text("In Maps öffnen")
                }
                TextButton(onClick = onDelete) {
                    Text("Löschen", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

private fun openMapsDirections(context: Context, route: TrafficRoute) {
    val uri = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
        .appendQueryParameter("api", "1")
        .appendQueryParameter("origin", route.von)
        .appendQueryParameter("destination", route.nach)
        .appendQueryParameter("travelmode", "driving")
        .build()
    val mapsIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        setPackage("com.google.android.apps.maps")
    }
    try {
        context.startActivity(mapsIntent)
    } catch (_: Exception) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
            Toast.makeText(context, "Keine Karten-App oder kein Browser gefunden.", Toast.LENGTH_SHORT).show()
        }
    }
}
