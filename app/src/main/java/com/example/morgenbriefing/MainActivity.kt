package com.example.morgenbriefing

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.morgenbriefing.ui.theme.MorgenBriefingTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MorgenBriefingTheme { Briefing() } }
    }
}

@Composable
fun Briefing() {
    val context = LocalContext.current
    var neuLaden by remember { mutableIntStateOf(0) }
    var wetter by remember { mutableStateOf<Wetter?>(null) }
    var wetterFehler by remember { mutableStateOf(false) }
    var termine by remember { mutableStateOf<List<Termin>?>(null) }
    var kalenderErlaubt by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        kalenderErlaubt = it
    }

    LaunchedEffect(neuLaden) {
        wetterFehler = false
        try {
            wetter = ladeWetter()
        } catch (e: Exception) {
            wetterFehler = true
        }
    }
    LaunchedEffect(kalenderErlaubt, neuLaden) {
        if (kalenderErlaubt) {
            termine = withContext(Dispatchers.IO) { ladeTermine(context) }
        }
    }

    val datum = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY))
    val zeit = DateTimeFormatter.ofPattern("HH:mm")

    Scaffold(modifier = Modifier.fillMaxSize()) { pad ->
        Column(
            Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Guten Morgen", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(datum, style = MaterialTheme.typography.titleMedium)

            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Wetter", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    val w = wetter
                    when {
                        w != null -> {
                            Text("${w.jetzt.toInt()} °C · ${wetterText(w.code)}", style = MaterialTheme.typography.headlineSmall)
                            Text("Heute ${w.min.toInt()} bis ${w.max.toInt()} °C, Regenrisiko ${w.regenWahrscheinlichkeit} %")
                        }
                        wetterFehler -> Text("Wetter konnte nicht geladen werden.")
                        else -> Text("Lade …")
                    }
                }
            }

            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Termine heute", style = MaterialTheme.typography.titleMedium)
                    val t = termine
                    when {
                        !kalenderErlaubt -> {
                            Text("Für die Termine braucht die App Zugriff auf deinen Kalender.")
                            Button(onClick = { launcher.launch(Manifest.permission.READ_CALENDAR) }) {
                                Text("Kalender erlauben")
                            }
                        }
                        t == null -> Text("Lade …")
                        t.isEmpty() -> Text("Keine Termine heute.")
                        else -> t.forEach { termin ->
                            Column {
                                val uhr = if (termin.ganztaegig) "Ganztägig" else {
                                    val z = ZoneId.systemDefault()
                                    val von = Instant.ofEpochMilli(termin.beginn).atZone(z).format(zeit)
                                    val bis = Instant.ofEpochMilli(termin.ende).atZone(z).format(zeit)
                                    "$von – $bis"
                                }
                                Text(termin.titel, fontWeight = FontWeight.SemiBold)
                                Text(
                                    uhr + (termin.ort?.let { " · $it" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            TextButton(onClick = { neuLaden++ }) { Text("Aktualisieren") }
        }
    }
}