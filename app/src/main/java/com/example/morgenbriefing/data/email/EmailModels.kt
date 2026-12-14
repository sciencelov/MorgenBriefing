package com.example.morgenbriefing.data.email

enum class EmailQuelle { LOKAL, IMAP }

data class EmailEintrag(
    val id: Long,
    val absender: String,
    val betreff: String,
    val inhalt: String,
    val datum: String,
    val gelesen: Boolean = false,
    val imapUid: Long? = null,
    val quelle: EmailQuelle = EmailQuelle.LOKAL
)

data class ImapConfig(
    val host: String,
    val port: Int = 993,
    val username: String,
    val password: String,
    val folder: String = "INBOX",
    val useTls: Boolean = true,
    val maxMessages: Int = 20
) {
    val isConfigured: Boolean
        get() = host.isNotBlank() && username.isNotBlank() && password.isNotBlank() && port in 1..65535
}

data class ImapPreset(
    val label: String,
    val host: String,
    val port: Int,
    val useTls: Boolean = true
)

val ImapProviderPresets = listOf(
    ImapPreset("GMX", "imap.gmx.net", 993, true),
    ImapPreset("Web.de", "imap.web.de", 993, true),
    ImapPreset("Gmail (App-Passwort)", "imap.gmail.com", 993, true),
    ImapPreset("iCloud", "imap.mail.me.com", 993, true),
    ImapPreset("Posteo", "posteo.de", 993, true),
    ImapPreset("Mailbox.org", "imap.mailbox.org", 993, true),
    ImapPreset("Outlook / Office 365", "outlook.office365.com", 993, true),
    ImapPreset("Benutzerdefiniert", "", 993, true)
)
