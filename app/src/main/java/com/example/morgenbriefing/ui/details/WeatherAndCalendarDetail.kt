package com.example.morgenbriefing.ui.details

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.BriefingViewModel
import com.example.morgenbriefing.Termin
import com.example.morgenbriefing.Wetter
import com.example.morgenbriefing.ui.components.*
import com.example.morgenbriefing.ui.theme.Teal
import com.example.morgenbriefing.wetterText
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun KachelTermine(vm: BriefingViewModel, modifier: Modifier, onClick: () -> Unit) {
    KachelRahmen(TermineFarben, "📅", "Termine", 1, modifier, onClick) {
        val liste = vm.termine
        when {
            !vm.kalenderErlaubt -> {
                Text("Kalender verbinden", color = Weiss, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Pill("Tippen")
            }
            liste == null -> Text("Lade …", color = Weiss, style = MaterialTheme.typography.titleMedium)
            liste.isEmpty() -> {
                Text("Frei", color = Weiss, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text("Keine Termine heute", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
            }
            else -> {
                val jetzt = System.currentTimeMillis()
                val naechster = liste.firstOrNull { !it.ganztaegig && it.ende > jetzt } ?: liste.first()
                Text(
                    if (naechster.ganztaegig) "Ganztägig" else uhrzeit(naechster.beginn),
                    color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold
                )
                Text(
                    naechster.titel,
                    color = Weiss.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.weight(1f))
                Pill("${liste.size} heute")
            }
        }
    }
}

@Composable
fun KachelWetter(vm: BriefingViewModel, modifier: Modifier, onClick: () -> Unit) {
    val w = vm.wetter
    KachelRahmen(
        wetterFarben(w?.code),
        w?.let { wetterEmoji(it.code) } ?: "🌡️",
        "Wetter", 2, modifier, onClick
    ) {
        if (w == null) {
            Text(
                if (vm.wetterFehler) "Nicht verfügbar" else "Lade …",
                color = Weiss, style = MaterialTheme.typography.titleMedium
            )
        } else {
            WetterInhalt(w)
        }
    }
}

@Composable
private fun ColumnScope.WetterInhalt(w: Wetter) {
    var ziel by remember { mutableIntStateOf(0) }
    LaunchedEffect(w.jetzt) { ziel = w.jetzt.roundToInt() }
    val temp by animateIntAsState(ziel, tween(900), label = "temp")

    var regen by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(w.regenWahrscheinlichkeit) { regen = w.regenWahrscheinlichkeit / 100f }
    val regenAnim by animateFloatAsState(regen, tween(900), label = "regen")

    Text("$temp°", color = Weiss, fontSize = 44.sp, fontWeight = FontWeight.Bold)
    Text(wetterText(w.code), color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.weight(1f))
    Text(
        "↓${w.min.roundToInt()}°  ↑${w.max.roundToInt()}°",
        color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall
    )
    Spacer(Modifier.height(4.dp))
    LinearProgressIndicator(
        progress = { regenAnim },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        color = Weiss,
        trackColor = Weiss.copy(alpha = 0.25f)
    )
    Spacer(Modifier.height(4.dp))
    Text(
        "Regen ${w.regenWahrscheinlichkeit} %",
        color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.labelSmall
    )
}

@Composable
private fun TerminKarte(t: Termin) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(84.dp)) {
                Text(
                    if (t.ganztaegig) "Ganztägig" else uhrzeit(t.beginn),
                    fontWeight = FontWeight.Bold, color = Teal
                )
                if (!t.ganztaegig) {
                    Text(
                        "bis ${uhrzeit(t.ende)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column {
                Text(t.titel, fontWeight = FontWeight.SemiBold)
                t.ort?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun TermineDetail(
    vm: BriefingViewModel,
    onKalenderErlauben: () -> Unit,
    onZurueck: () -> Unit
) {
    val liste = vm.termine
    DetailRahmen(
        TermineFarben, onZurueck,
        kopf = {
            KopfText(
                "📅 " + when {
                    !vm.kalenderErlaubt -> "Kalender nicht verbunden"
                    liste == null -> "Lade …"
                    liste.isEmpty() -> "Heute frei"
                    else -> "${liste.size} Termine heute"
                },
                LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY))
            )
        }
    ) {
        if (!vm.kalenderErlaubt) {
            InfoKarte("Zugriff nötig", "Für die Termine braucht die App Zugriff auf deinen Kalender.")
            Button(onClick = onKalenderErlauben) { Text("Kalender erlauben") }
        } else {
            liste?.forEach { TerminKarte(it) }
        }
    }
}

@Composable
fun WetterDetail(vm: BriefingViewModel, onZurueck: () -> Unit) {
    val w = vm.wetter
    DetailRahmen(
        wetterFarben(w?.code), onZurueck,
        kopf = {
            if (w == null) {
                KopfText("🌡️ Wetter", if (vm.wetterFehler) "Nicht verfügbar" else "Lade …")
            } else {
                Text("${wetterEmoji(w.code)} ${w.jetzt.roundToInt()}°", color = Weiss, fontSize = 56.sp, fontWeight = FontWeight.Bold)
                Text(wetterText(w.code), color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.titleMedium)
            }
        }
    ) {
        if (w != null) {
            InfoKarte("Heute", "${w.min.roundToInt()}° bis ${w.max.roundToInt()}°")
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Regenrisiko", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${w.regenWahrscheinlichkeit} %", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    LinearProgressIndicator(
                        progress = { w.regenWahrscheinlichkeit / 100f },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                    )
                }
            }
        }
    }
}
