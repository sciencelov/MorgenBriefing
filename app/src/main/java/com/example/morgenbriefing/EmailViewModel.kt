package com.example.morgenbriefing

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.morgenbriefing.data.email.EmailEintrag
import com.example.morgenbriefing.data.email.EmailQuelle
import com.example.morgenbriefing.data.email.ImapAccountStore
import com.example.morgenbriefing.data.email.ImapClient
import com.example.morgenbriefing.data.email.ImapConfig
import com.example.morgenbriefing.data.security.AndroidKeyStoreCipher
import com.example.morgenbriefing.data.storage.AtomicJsonStore
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class EmailViewModel(app: Application) : AndroidViewModel(app) {
    private val emailStore = AtomicJsonStore(
        file = File(app.filesDir, "email.json"),
        backupCorruptFile = true,
        fromJson = { o ->
            EmailEintrag(
                id = o.getLong("id"),
                absender = o.getString("absender"),
                betreff = o.getString("betreff"),
                inhalt = o.optString("inhalt", ""),
                datum = o.optString("datum", "Heute"),
                gelesen = o.optBoolean("gelesen", false),
                imapUid = if (o.has("imapUid") && !o.isNull("imapUid")) o.getLong("imapUid") else null,
                quelle = runCatching { EmailQuelle.valueOf(o.optString("quelle", EmailQuelle.LOKAL.name)) }
                    .getOrDefault(EmailQuelle.LOKAL)
            )
        },
        toJson = {
            JSONObject()
                .put("id", it.id)
                .put("absender", it.absender)
                .put("betreff", it.betreff)
                .put("inhalt", it.inhalt)
                .put("datum", it.datum)
                .put("gelesen", it.gelesen)
                .put("imapUid", it.imapUid)
                .put("quelle", it.quelle.name)
        }
    )

    private val accountStore = ImapAccountStore(
        file = File(app.filesDir, "email_imap_config.json"),
        cipher = AndroidKeyStoreCipher()
    )
    private val imapClient = ImapClient()

    var emails by mutableStateOf(emailStore.loadList())
        private set

    var imapConfig by mutableStateOf(accountStore.load())
        private set

    var istLaden by mutableStateOf(false)
        private set

    var fehlerMeldung by mutableStateOf<String?>(null)
        private set

    var statusMeldung by mutableStateOf<String?>(null)
        private set

    var letzteAktualisierung by mutableStateOf<LocalTime?>(null)
        private set

    val hatImapKonto: Boolean
        get() = imapConfig?.isConfigured == true

    private fun speichern(neu: List<EmailEintrag>) {
        emails = neu
        viewModelScope.launch { emailStore.saveList(neu) }
    }

    fun aktualisieren() {
        val cfg = imapConfig
        if (cfg == null || !cfg.isConfigured || istLaden) return

        viewModelScope.launch {
            istLaden = true
            fehlerMeldung = null
            imapClient.fetchRecentEmails(cfg)
                .onSuccess { imapMails ->
                    val lokaleNotizen = emails.filter { it.quelle == EmailQuelle.LOKAL }
                    speichern(imapMails + lokaleNotizen)
                    letzteAktualisierung = LocalTime.now()
                    statusMeldung = "${imapMails.size} IMAP-Nachrichten synchronisiert"
                }
                .onFailure { err ->
                    fehlerMeldung = err.message ?: "IMAP-Abruf fehlgeschlagen"
                }
            istLaden = false
        }
    }

    fun imapKonfigurierenUndTesten(
        host: String,
        port: Int,
        username: String,
        password: String,
        folder: String,
        useTls: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        val cleanHost = host.trim()
        val cleanUser = username.trim()
        val cleanFolder = folder.trim().ifBlank { "INBOX" }
        val effectivePassword = if (password.isNotBlank()) password else imapConfig?.password.orEmpty()

        val candidate = ImapConfig(
            host = cleanHost,
            port = port,
            username = cleanUser,
            password = effectivePassword,
            folder = cleanFolder,
            useTls = useTls
        )
        if (!candidate.isConfigured) {
            fehlerMeldung = "Bitte Server, Port, Benutzername und Passwort vollständig ausfüllen."
            return
        }

        viewModelScope.launch {
            istLaden = true
            fehlerMeldung = null
            statusMeldung = null
            val testResult = imapClient.testConnection(candidate)
            testResult
                .onSuccess { messageCount ->
                    accountStore.save(candidate)
                    imapConfig = candidate
                    statusMeldung = "Verbunden ($cleanFolder: $messageCount Nachrichten)"
                    onSuccess()
                    imapClient.fetchRecentEmails(candidate)
                        .onSuccess { imapMails ->
                            val lokaleNotizen = emails.filter { it.quelle == EmailQuelle.LOKAL }
                            speichern(imapMails + lokaleNotizen)
                            letzteAktualisierung = LocalTime.now()
                        }
                        .onFailure { err ->
                            fehlerMeldung = err.message ?: "Postfach konnte nicht geladen werden"
                        }
                }
                .onFailure { err ->
                    fehlerMeldung = err.message ?: "Verbindung zum IMAP-Server fehlgeschlagen"
                }
            istLaden = false
        }
    }

    fun imapTrennen() {
        viewModelScope.launch {
            accountStore.save(null)
            imapConfig = null
            statusMeldung = "IMAP-Konto getrennt"
            fehlerMeldung = null
            speichern(emails.filter { it.quelle == EmailQuelle.LOKAL })
        }
    }

    fun hinzufuegen(absender: String, betreff: String, inhalt: String) {
        val abs = absender.trim()
        val betr = betreff.trim()
        if (abs.isEmpty() || betr.isEmpty()) return
        val jetzt = try {
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
        } catch (_: Exception) {
            "08:00"
        }
        val e = EmailEintrag(
            id = System.currentTimeMillis(),
            absender = abs,
            betreff = betr,
            inhalt = inhalt.trim(),
            datum = jetzt,
            gelesen = false,
            quelle = EmailQuelle.LOKAL
        )
        speichern(listOf(e) + emails)
    }

    fun gelesenUmschalten(e: EmailEintrag) {
        val neuerStatus = !e.gelesen
        speichern(emails.map { if (it.id == e.id) it.copy(gelesen = neuerStatus) else it })

        val cfg = imapConfig
        val uid = e.imapUid
        if (e.quelle == EmailQuelle.IMAP && uid != null && cfg != null && cfg.isConfigured) {
            viewModelScope.launch {
                imapClient.setSeenFlag(cfg, uid, neuerStatus)
                    .onFailure { err ->
                        // Roll back local flag on server sync error so UI remains consistent
                        speichern(emails.map { if (it.id == e.id) it.copy(gelesen = !neuerStatus) else it })
                        fehlerMeldung = "Status-Sync fehlgeschlagen: ${err.message}"
                    }
            }
        }
    }

    fun loeschen(e: EmailEintrag) {
        speichern(emails.filter { it.id != e.id })
    }

    fun fehlerZuruecksetzen() {
        fehlerMeldung = null
    }
}
