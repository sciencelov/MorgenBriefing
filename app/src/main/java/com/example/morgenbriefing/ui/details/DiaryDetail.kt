package com.example.morgenbriefing.ui.details

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.TagebuchViewModel
import com.example.morgenbriefing.ui.components.*

@Composable
fun KachelTagebuch(tagebuch: TagebuchViewModel, modifier: Modifier, onClick: () -> Unit) {
    KachelRahmen(TagebuchFarben, "📓", "Tagebuch", 6, modifier, onClick) {
        val eintrag = tagebuch.heutigerEintrag
        if (eintrag != null) {
            Text(eintrag.stimmung, color = Weiss, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                eintrag.text.ifBlank { "Eintrag verfasst" },
                color = Weiss.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(1f))
            Pill("Heute verfasst ✓")
        } else {
            PlatzhalterInhalt("Mein Tagebuch", "Noch kein Eintrag für heute", "Jetzt eintragen")
        }
    }
}

@Composable
fun TagebuchDetail(tagebuch: TagebuchViewModel, onZurueck: () -> Unit) {
    val eintraege = tagebuch.eintraege
    val heutiger = tagebuch.heutigerEintrag
    val stimmungsListe = remember { listOf("☀️ Super", "😊 Gut", "😐 Neutral", "🌧️ Schlecht") }
    val tagKey = tagebuch.heuteDatumIso

    var gewaehlteStimmung by rememberSaveable(tagKey) { mutableStateOf(heutiger?.stimmung ?: stimmungsListe[1]) }
    var text by rememberSaveable(tagKey) { mutableStateOf(heutiger?.text ?: "") }
    val ungespeichert = text.trim() != (heutiger?.text ?: "") ||
        (heutiger != null && gewaehlteStimmung != heutiger.stimmung)

    DetailRahmen(
        TagebuchFarben, onZurueck,
        kopf = {
            KopfText("📓 Tagebuch", "Dein persönlicher Rückblick")
        }
    ) {
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Eintrag für heute",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (ungespeichert) {
                        Text(
                            "Entwurf",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text("Stimmung wählen:", style = MaterialTheme.typography.bodySmall)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    stimmungsListe.forEach { s ->
                        FilterChip(
                            selected = gewaehlteStimmung == s,
                            onClick = { gewaehlteStimmung = s },
                            label = { Text(s) }
                        )
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Was beschäftigt dich heute? Gedankensplitter, Erlebnisse...") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                    maxLines = 8
                )
                Button(
                    onClick = { tagebuch.eintragSpeichern(text, gewaehlteStimmung) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Heute speichern") }
            }
        }

        if (eintraege.isNotEmpty()) {
            Text("Vergangene Einträge", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            eintraege.forEach { e ->
                Card(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(e.zeit.ifBlank { e.datumIso }, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(e.stimmung, fontSize = 18.sp)
                        }
                        if (e.text.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(e.text, style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { tagebuch.loeschen(e) }) {
                                Text("Löschen", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}
