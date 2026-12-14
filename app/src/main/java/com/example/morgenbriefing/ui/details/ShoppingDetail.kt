package com.example.morgenbriefing.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.Artikel
import com.example.morgenbriefing.ArtikelStatus
import com.example.morgenbriefing.EinkaufViewModel
import com.example.morgenbriefing.ui.components.*
import com.example.morgenbriefing.ui.theme.Emerald

@Composable
fun KachelEinkauf(einkauf: EinkaufViewModel, modifier: Modifier, onClick: () -> Unit) {
    KachelRahmen(EinkaufFarben, "🛒", "Einkauf", 5, modifier, onClick) {
        val offen = einkauf.artikel.count { it.status == ArtikelStatus.AKTIV }
        val gesamt = einkauf.artikel.size
        when {
            gesamt == 0 -> {
                Text("Leer", color = Weiss, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text("Liste anlegen", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill("Tippen")
            }
            offen == 0 -> {
                Text("Alles da", color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Nichts zu kaufen", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill("$gesamt gespeichert")
            }
            else -> {
                Text("$offen", color = Weiss, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                Text("zu kaufen", color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                Pill("$gesamt gespeichert")
            }
        }
    }
}

@Composable
private fun ArtikelZeile(a: Artikel, onTap: () -> Unit, onLoeschen: () -> Unit) {
    val inaktiv = a.status == ArtikelStatus.INAKTIV
    val erledigt = a.status == ArtikelStatus.ERLEDIGT
    val textFarbe = when {
        inaktiv -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
        erledigt -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onTap)
            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .then(
                    if (erledigt) Modifier.background(Emerald)
                    else Modifier.border(2.dp, if (inaktiv) Color.Gray.copy(alpha = 0.4f) else Emerald, CircleShape)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (erledigt) Text("✓", color = Weiss, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(14.dp))
        Text(
            a.name,
            modifier = Modifier.weight(1f).padding(vertical = 12.dp),
            color = textFarbe,
            style = MaterialTheme.typography.bodyLarge,
            textDecoration = if (erledigt) TextDecoration.LineThrough else null
        )
        TextButton(onClick = onLoeschen) {
            Text("✕", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun ArtikelAbschnitt(titel: String, liste: List<Artikel>, einkauf: EinkaufViewModel) {
    if (liste.isEmpty()) return
    Text(titel, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column {
            liste.forEachIndexed { i, a ->
                ArtikelZeile(a, onTap = { einkauf.antippen(a) }, onLoeschen = { einkauf.loeschen(a) })
                if (i < liste.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@Composable
fun EinkaufDetail(einkauf: EinkaufViewModel, onZurueck: () -> Unit) {
    val liste = einkauf.artikel
    val zuKaufen = liste.filter { it.status == ArtikelStatus.AKTIV }
    val erledigt = liste.filter { it.status == ArtikelStatus.ERLEDIGT }
    val inaktiv = liste.filter { it.status == ArtikelStatus.INAKTIV }
    var eingabe by rememberSaveable { mutableStateOf("") }

    fun hinzu() {
        einkauf.hinzufuegen(eingabe)
        eingabe = ""
    }

    DetailRahmen(
        EinkaufFarben, onZurueck,
        kopf = {
            KopfText(
                "🛒 Einkauf",
                if (zuKaufen.isEmpty()) "Nichts zu kaufen" else "${zuKaufen.size} zu kaufen"
            )
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = eingabe,
                onValueChange = { eingabe = it },
                label = { Text("Artikel hinzufügen") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { hinzu() }),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(10.dp))
            Button(onClick = { hinzu() }, enabled = eingabe.isNotBlank()) { Text("+") }
        }
        if (liste.isEmpty()) {
            InfoKarte(
                "Noch leer",
                "Füge Artikel hinzu. Sie bleiben gespeichert und lassen sich beim nächsten Einkauf mit einem Tipp wieder aktivieren."
            )
        }
        ArtikelAbschnitt("Zu kaufen", zuKaufen, einkauf)
        ArtikelAbschnitt("Erledigt", erledigt, einkauf)
        if (erledigt.isNotEmpty()) {
            Button(onClick = { einkauf.einkaufAbschliessen() }, modifier = Modifier.fillMaxWidth()) {
                Text("Einkauf abschließen")
            }
        }
        ArtikelAbschnitt("Nicht aktuell (zum Aktivieren antippen)", inaktiv, einkauf)
    }
}
