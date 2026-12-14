package com.example.morgenbriefing.ui.details

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.EmailViewModel
import com.example.morgenbriefing.data.email.EmailQuelle
import com.example.morgenbriefing.data.email.ImapProviderPresets
import com.example.morgenbriefing.ui.components.*
import java.time.format.DateTimeFormatter

@Composable
fun KachelEmail(email: EmailViewModel, modifier: Modifier, onClick: () -> Unit) {
    KachelRahmen(EmailFarben, "✉️", "E-Mail", 0, modifier, onClick) {
        val ungelesen = email.emails.count { !it.gelesen }
        val gesamt = email.emails.size
        when {
            !email.hatImapKonto && gesamt == 0 -> {
                Text("IMAP", color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Postfach verbinden", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill("Einrichten")
            }
            gesamt == 0 -> {
                Text("Postfach", color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Keine Nachrichten", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill(if (email.hatImapKonto) "IMAP aktiv" else "Tippen")
            }
            ungelesen > 0 -> {
                Text("$ungelesen", color = Weiss, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                Text("ungelesen", color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                Pill(if (email.hatImapKonto) "$gesamt • IMAP" else "$gesamt Nachrichten")
            }
            else -> {
                Text("Postfach", color = Weiss, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("Alles gelesen", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill(if (email.hatImapKonto) "$gesamt • IMAP" else "$gesamt Nachrichten")
            }
        }
    }
}

@Composable
fun EmailDetail(email: EmailViewModel, onZurueck: () -> Unit) {
    val liste = email.emails
    val ungelesen = liste.count { !it.gelesen }
    val cfg = email.imapConfig

    var showImapDialog by rememberSaveable { mutableStateOf(false) }
    var showLocalForm by rememberSaveable { mutableStateOf(false) }

    var absender by rememberSaveable { mutableStateOf("") }
    var betreff by rememberSaveable { mutableStateOf("") }
    var inhalt by rememberSaveable { mutableStateOf("") }

    var presetIdx by rememberSaveable { mutableIntStateOf(0) }
    var imapHost by rememberSaveable { mutableStateOf(cfg?.host ?: ImapProviderPresets[0].host) }
    var imapPort by rememberSaveable { mutableStateOf((cfg?.port ?: 993).toString()) }
    var imapUser by rememberSaveable { mutableStateOf(cfg?.username ?: "") }
    var imapPass by rememberSaveable { mutableStateOf("") }
    var imapFolder by rememberSaveable { mutableStateOf(cfg?.folder ?: "INBOX") }
    var imapTls by rememberSaveable { mutableStateOf(cfg?.useTls ?: true) }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    fun hinzu() {
        email.hinzufuegen(absender, betreff, inhalt)
        absender = ""
        betreff = ""
        inhalt = ""
        showLocalForm = false
    }

    if (showImapDialog) {
        AlertDialog(
            onDismissRequest = { if (!email.istLaden) showImapDialog = false },
            title = { Text("Direkter IMAP-Zugang") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Anbieter wählen (Passwort wird per Android Keystore AES-256 verschlüsselt):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ImapProviderPresets.forEachIndexed { idx, preset ->
                            FilterChip(
                                selected = presetIdx == idx,
                                onClick = {
                                    presetIdx = idx
                                    if (preset.host.isNotBlank()) {
                                        imapHost = preset.host
                                        imapPort = preset.port.toString()
                                        imapTls = preset.useTls
                                    }
                                },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = imapHost,
                        onValueChange = { imapHost = it },
                        label = { Text("IMAP-Server (z.B. imap.gmx.net)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = imapPort,
                            onValueChange = { imapPort = it.filter(Char::isDigit) },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(96.dp)
                        )
                        OutlinedTextField(
                            value = imapFolder,
                            onValueChange = { imapFolder = it },
                            label = { Text("Ordner") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = imapUser,
                        onValueChange = { imapUser = it },
                        label = { Text("E-Mail / Benutzername") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = imapPass,
                        onValueChange = { imapPass = it },
                        label = {
                            Text(if (cfg?.password?.isNotBlank() == true) "Passwort (leer = behalten)" else "Passwort / App-Passwort")
                        },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showPassword = !showPassword }) {
                                Text(if (showPassword) "Verbergen" else "Zeigen", fontSize = 11.sp)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = imapTls, onCheckedChange = { imapTls = it })
                        Text("SSL/TLS-Verschlüsselung verwenden", style = MaterialTheme.typography.bodySmall)
                    }
                    email.fehlerMeldung?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !email.istLaden && imapHost.isNotBlank() && imapUser.isNotBlank(),
                    onClick = {
                        email.imapKonfigurierenUndTesten(
                            host = imapHost,
                            port = imapPort.toIntOrNull() ?: 993,
                            username = imapUser,
                            password = imapPass,
                            folder = imapFolder,
                            useTls = imapTls,
                            onSuccess = {
                                imapPass = ""
                                showImapDialog = false
                            }
                        )
                    }
                ) {
                    if (email.istLaden) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Testen & verbinden")
                }
            },
            dismissButton = {
                Row {
                    if (email.hatImapKonto) {
                        TextButton(
                            enabled = !email.istLaden,
                            onClick = {
                                email.imapTrennen()
                                showImapDialog = false
                            }
                        ) { Text("Trennen", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(enabled = !email.istLaden, onClick = { showImapDialog = false }) {
                        Text("Abbrechen")
                    }
                }
            }
        )
    }

    DetailRahmen(
        EmailFarben, onZurueck,
        kopf = {
            KopfText(
                "✉️ E-Mail",
                when {
                    !email.hatImapKonto -> "Kein IMAP-Konto verbunden"
                    ungelesen == 0 -> "Alle IMAP-Mails gelesen"
                    else -> "$ungelesen ungelesene Nachrichten"
                }
            )
        }
    ) {
        email.fehlerMeldung?.let { msg ->
            ErrorBanner(msg) { email.fehlerZuruecksetzen() }
        }

        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (email.hatImapKonto) "IMAP: ${cfg?.username}" else "Direkter IMAP-Abruf",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (email.hatImapKonto) {
                                val sync = email.letzteAktualisierung?.format(DateTimeFormatter.ofPattern("HH:mm"))
                                "${cfg?.host}:${cfg?.port} (${cfg?.folder})" + (if (sync != null) " • Sync $sync" else "")
                            } else {
                                "Verbinde dein Postfach per IMAPS (Port 993), um echte E-Mails inkl. Gelesen-Status direkt abzurufen."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                email.statusMeldung?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (email.hatImapKonto) {
                        Button(
                            onClick = { email.aktualisieren() },
                            enabled = !email.istLaden,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (email.istLaden) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Weiss)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text("Abrufen")
                        }
                        OutlinedButton(
                            onClick = {
                                imapHost = cfg?.host ?: imapHost
                                imapPort = (cfg?.port ?: 993).toString()
                                imapUser = cfg?.username ?: ""
                                imapFolder = cfg?.folder ?: "INBOX"
                                imapTls = cfg?.useTls ?: true
                                showImapDialog = true
                            }
                        ) { Text("Konto") }
                    } else {
                        Button(
                            onClick = { showImapDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("IMAP-Postfach verbinden") }
                    }
                }
            }
        }

        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().clickable { showLocalForm = !showLocalForm },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Lokale E-Mail-Notiz hinzufügen",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(if (showLocalForm) "▲" else "▼", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (showLocalForm) {
                    OutlinedTextField(
                        value = absender,
                        onValueChange = { absender = it },
                        label = { Text("Absender (z.B. Dr. Weber)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = betreff,
                        onValueChange = { betreff = it },
                        label = { Text("Betreff") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = inhalt,
                        onValueChange = { inhalt = it },
                        label = { Text("Inhalt / Notiz (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3
                    )
                    Button(
                        onClick = { hinzu() },
                        enabled = absender.isNotBlank() && betreff.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Notiz speichern") }
                }
            }
        }

        if (liste.isEmpty()) {
            InfoKarte(
                "Postfach leer",
                if (email.hatImapKonto) "Tippe oben auf „Abrufen“, um deine neuesten E-Mails zu laden."
                else "Verbinde oben dein IMAP-Konto oder lege eine lokale Notiz an."
            )
        } else {
            liste.forEach { e ->
                Card(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (!e.gelesen) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                e.absender,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    if (e.quelle == EmailQuelle.IMAP) "IMAP" else "Notiz",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(e.datum, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(e.betreff, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        if (e.inhalt.isNotBlank()) {
                            Text(
                                e.inhalt,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { email.gelesenUmschalten(e) }) {
                                Text(if (e.gelesen) "Als ungelesen" else "Gelesen ✓")
                            }
                            TextButton(onClick = { email.loeschen(e) }) {
                                Text(
                                    if (e.quelle == EmailQuelle.IMAP) "Ausblenden" else "Löschen",
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
