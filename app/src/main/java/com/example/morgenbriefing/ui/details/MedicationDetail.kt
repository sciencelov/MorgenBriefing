package com.example.morgenbriefing.ui.details

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import com.example.morgenbriefing.Tablette
import com.example.morgenbriefing.TablettenStatus
import com.example.morgenbriefing.TablettenViewModel
import com.example.morgenbriefing.ui.components.*
import com.example.morgenbriefing.ui.theme.Rose
import java.util.Locale

@Composable
fun KachelTabletten(tabletten: TablettenViewModel, modifier: Modifier, onClick: () -> Unit) {
    KachelRahmen(TablettenFarben, "💊", "Tabletten", 4, modifier, onClick) {
        val liste = tabletten.tabletten
        val faellig = liste.count { it.status == TablettenStatus.AKTIV }
        val gesamt = liste.size
        when {
            gesamt == 0 -> {
                Text("Leer", color = Weiss, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text("Plan anlegen", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill("Tippen")
            }
            faellig == 0 -> {
                Text("Alle da", color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Alles eingenommen", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill("$gesamt eingerichtet")
            }
            else -> {
                Text("$faellig", color = Weiss, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                Text("heute fällig", color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                Pill("$gesamt eingerichtet")
            }
        }
    }
}

@Composable
private fun TablettenZeile(
    t: Tablette,
    onTap: () -> Unit,
    onNotizBearbeiten: () -> Unit,
    onErinnerungToggle: () -> Unit,
    onLoeschen: () -> Unit
) {
    val inaktiv = t.status == TablettenStatus.INAKTIV
    val eingenommen = t.status == TablettenStatus.EINGENOMMEN
    val textFarbe = when {
        inaktiv -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
        eingenommen -> MaterialTheme.colorScheme.onSurfaceVariant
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
                    if (eingenommen) Modifier.background(Rose)
                    else Modifier.border(2.dp, if (inaktiv) Color.Gray.copy(alpha = 0.4f) else Rose, CircleShape)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (eingenommen) Text("✓", color = Weiss, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(
                t.name,
                color = textFarbe,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (eingenommen) TextDecoration.LineThrough else null
            )
            Text(
                "⏰ ${t.uhrzeitFormatted} Uhr",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (t.notiz.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "📝 ${t.notiz}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = onNotizBearbeiten) {
            Text("📝", fontSize = 16.sp)
        }
        IconButton(onClick = onErinnerungToggle) {
            Text(if (t.erinnerungAktiv) "🔔" else "🔕", fontSize = 16.sp)
        }
        TextButton(onClick = onLoeschen) {
            Text("✕", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun TablettenAbschnitt(
    titel: String,
    liste: List<Tablette>,
    tabletten: TablettenViewModel,
    onNotizBearbeiten: (Tablette) -> Unit
) {
    if (liste.isEmpty()) return
    Text(titel, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column {
            liste.forEachIndexed { i, t ->
                TablettenZeile(
                    t,
                    onTap = { tabletten.antippen(t) },
                    onNotizBearbeiten = { onNotizBearbeiten(t) },
                    onErinnerungToggle = { tabletten.erinnerungUmschalten(t) },
                    onLoeschen = { tabletten.loeschen(t) }
                )
                if (i < liste.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TablettenDetail(tabletten: TablettenViewModel, onZurueck: () -> Unit) {
    val context = LocalContext.current
    val liste = tabletten.tabletten
    val faellig = liste.filter { it.status == TablettenStatus.AKTIV }
    val eingenommen = liste.filter { it.status == TablettenStatus.EINGENOMMEN }
    val inaktiv = liste.filter { it.status == TablettenStatus.INAKTIV }

    var eingabe by rememberSaveable { mutableStateOf("") }
    var notizEingabe by rememberSaveable { mutableStateOf("") }
    var stunde by rememberSaveable { mutableIntStateOf(8) }
    var minute by rememberSaveable { mutableIntStateOf(0) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var editingTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    val ringtonePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.let {
                IntentCompat.getParcelableExtra(
                    it,
                    RingtoneManager.EXTRA_RINGTONE_PICKED_URI,
                    Uri::class.java
                )
            }
            tabletten.klingeltonSpeichern(uri)
        }
    }

    val defaultRingtone = RingtoneManager.getActualDefaultRingtoneUri(
        context,
        RingtoneManager.TYPE_ALARM
    ) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    val activeRingtone = tabletten.klingeltonUri ?: defaultRingtone
    val ringtoneName = activeRingtone?.let {
        RingtoneManager.getRingtone(context, it)?.getTitle(context)
    } ?: "System-Alarmton"

    fun hinzu() {
        tabletten.hinzufuegen(eingabe, stunde, minute, notizEingabe)
        eingabe = ""
        notizEingabe = ""
    }

    if (showTimePicker) {
        val pickerState = rememberTimePickerState(
            initialHour = stunde,
            initialMinute = minute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Uhrzeit wählen") },
            text = {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TimePicker(state = pickerState)
                }
            },
            confirmButton = {
                Button(onClick = {
                    stunde = pickerState.hour
                    minute = pickerState.minute
                    showTimePicker = false
                }) { Text("Übernehmen") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Abbrechen") }
            }
        )
    }

    val editingTarget = editingTargetId?.let { id -> liste.firstOrNull { it.id == id } }
    if (editingTarget != null) {
        var tempNotiz by rememberSaveable(editingTarget.id) { mutableStateOf(editingTarget.notiz) }
        AlertDialog(
            onDismissRequest = { editingTargetId = null },
            title = { Text("Notiz bearbeiten") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(editingTarget.name, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = tempNotiz,
                        onValueChange = { tempNotiz = it },
                        label = { Text("Dosierung, Nebenwirkungen, Hinweise...") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    tabletten.notizSpeichern(editingTarget, tempNotiz)
                    editingTargetId = null
                }) { Text("Speichern") }
            },
            dismissButton = {
                TextButton(onClick = { editingTargetId = null }) { Text("Abbrechen") }
            }
        )
    }

    DetailRahmen(
        TablettenFarben, onZurueck,
        kopf = {
            KopfText(
                "💊 Tabletten",
                if (faellig.isEmpty()) "Alles eingenommen" else "${faellig.size} heute fällig"
            )
        }
    ) {
        if (!tabletten.exakteAlarmeErlaubt || !tabletten.benachrichtigungenErlaubt) {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Damit die Erinnerung klingelt, müssen die Android-Berechtigungen aktiv sein.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (!tabletten.exakteAlarmeErlaubt) {
                        Button(
                            onClick = {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Exakte Alarme erlauben")
                        }
                    }
                    if (!tabletten.benachrichtigungenErlaubt) {
                        Button(
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Benachrichtigungen erlauben")
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = eingabe,
                    onValueChange = { eingabe = it },
                    label = { Text("Tablette hinzufügen") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { showTimePicker = true }) {
                    Text(String.format(Locale.getDefault(), "%02d:%02d", stunde, minute))
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { hinzu() }, enabled = eingabe.isNotBlank()) { Text("+") }
            }
            OutlinedTextField(
                value = notizEingabe,
                onValueChange = { notizEingabe = it },
                label = { Text("Notiz / Dosierung / Nebenwirkungen (optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { hinzu() }),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                onClick = {
                    val pickerIntent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Alarmton wählen")
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, defaultRingtone)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, activeRingtone)
                    }
                    ringtonePicker.launch(pickerIntent)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("🔔 Alarmton: $ringtoneName")
            }
        }

        if (liste.isEmpty()) {
            InfoKarte(
                "Keine Tabletten eingetragen",
                "Füge deine täglichen Medikamente mit Uhrzeit und optionalen Notizen hinzu. Du wirst pünktlich an die Einnahme erinnert!"
            )
        }
        TablettenAbschnitt("Heute fällig", faellig, tabletten) { editingTargetId = it.id }
        TablettenAbschnitt("Heute eingenommen", eingenommen, tabletten) { editingTargetId = it.id }
        if (eingenommen.isNotEmpty()) {
            Button(onClick = { tabletten.tagZuruecksetzen() }, modifier = Modifier.fillMaxWidth()) {
                Text("Einnahme für neuen Tag zurücksetzen")
            }
        }
        TablettenAbschnitt("Nicht aktuell (zum Aktivieren antippen)", inaktiv, tabletten) { editingTargetId = it.id }
    }
}
