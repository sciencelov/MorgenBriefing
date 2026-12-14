package com.example.morgenbriefing.data.email

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocketFactory

interface ImapTransport {
    val input: InputStream
    val output: OutputStream
    fun close()
}

fun interface ImapTransportFactory {
    fun connect(host: String, port: Int, useTls: Boolean, timeoutMs: Int): ImapTransport
}

class SocketImapTransportFactory : ImapTransportFactory {
    override fun connect(host: String, port: Int, useTls: Boolean, timeoutMs: Int): ImapTransport {
        val socket: Socket = if (useTls) {
            SSLSocketFactory.getDefault().createSocket()
        } else {
            Socket()
        }
        socket.connect(InetSocketAddress(host, port), timeoutMs)
        socket.soTimeout = timeoutMs
        return object : ImapTransport {
            override val input: InputStream = socket.getInputStream()
            override val output: OutputStream = socket.getOutputStream()
            override fun close() {
                runCatching { socket.close() }
            }
        }
    }
}

internal data class ImapResponseLine(
    val text: String,
    val literal: ByteArray? = null
)

internal data class ImapTaggedResult(
    val status: String,
    val message: String,
    val lines: List<ImapResponseLine>
)

/**
 * Minimal, RFC 3501 compliant IMAPS client over TLS (or plain socket with injectable transport).
 * Properly handles IMAP literal octets `{N}\r\n<N bytes>`, `\Seen` flags, and `BODY.PEEK`.
 */
class ImapClient(
    private val transportFactory: ImapTransportFactory = SocketImapTransportFactory(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val timeoutMs: Int = 12_000
) {
    suspend fun testConnection(config: ImapConfig): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            withSession(config) { session ->
                session.selectFolder(config.folder)
            }
        }
    }

    suspend fun fetchRecentEmails(config: ImapConfig): Result<List<EmailEintrag>> = withContext(ioDispatcher) {
        runCatching {
            withSession(config) { session ->
                session.selectFolder(config.folder)
                val uids = session.searchAllUids()
                if (uids.isEmpty()) return@withSession emptyList()
                val latestUids = uids.takeLast(config.maxMessages.coerceIn(1, 50))
                session.fetchMessages(latestUids).sortedByDescending { it.imapUid ?: it.id }
            }
        }
    }

    suspend fun setSeenFlag(config: ImapConfig, uid: Long, seen: Boolean): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            withSession(config) { session ->
                session.selectFolder(config.folder)
                val op = if (seen) "+FLAGS.SILENT" else "-FLAGS.SILENT"
                session.command("UID STORE $uid $op (\\Seen)")
                Unit
            }
        }
    }

    private fun <T> withSession(config: ImapConfig, block: (ImapSession) -> T): T {
        val transport = transportFactory.connect(config.host.trim(), config.port, config.useTls, timeoutMs)
        val session = ImapSession(transport)
        return try {
            session.expectGreeting()
            session.login(config.username.trim(), config.password)
            val result = block(session)
            runCatching { session.logout() }
            result
        } finally {
            transport.close()
        }
    }

    private class ImapSession(private val transport: ImapTransport) {
        private val reader = BufferedInputStream(transport.input)
        private val writer = transport.output
        private var tagCounter = 0

        fun expectGreeting() {
            val line = readLineBytes()
            val text = String(line, Charsets.UTF_8)
            if (!text.startsWith("* OK", ignoreCase = true) && !text.startsWith("* PREAUTH", ignoreCase = true)) {
                throw IOException("Unerwartete IMAP-Begrüßung: $text")
            }
        }

        fun login(username: String, password: String) {
            try {
                command("LOGIN ${quoteImapString(username)} ${quoteImapString(password)}")
            } catch (e: ImapCommandException) {
                throw IOException("Anmeldung fehlgeschlagen: Benutzername oder App-Passwort prüfen (${e.detail})")
            }
        }

        fun selectFolder(folder: String): Int {
            val result = command("SELECT ${quoteImapString(folder)}")
            for (line in result.lines) {
                val match = existsRegex.find(line.text)
                if (match != null) {
                    return match.groupValues[1].toIntOrNull() ?: 0
                }
            }
            return 0
        }

        fun searchAllUids(): List<Long> {
            val result = command("UID SEARCH ALL")
            val uids = mutableListOf<Long>()
            for (line in result.lines) {
                if (line.text.startsWith("* SEARCH", ignoreCase = true)) {
                    line.text.removePrefix("* SEARCH").trim()
                        .split(Regex("""\s+"""))
                        .mapNotNull { it.toLongOrNull() }
                        .forEach { uids += it }
                }
            }
            return uids.sorted()
        }

        fun fetchMessages(uids: List<Long>): List<EmailEintrag> {
            val uidSet = uids.joinToString(",")
            val result = command(
                "UID FETCH $uidSet (UID FLAGS BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE CONTENT-TYPE CONTENT-TRANSFER-ENCODING)] BODY.PEEK[TEXT]<0.8192>)"
            )
            return parseFetchLines(result.lines)
        }

        fun logout() {
            command("LOGOUT")
        }

        fun command(rawCommand: String): ImapTaggedResult {
            tagCounter += 1
            val tag = "A%04d".format(tagCounter)
            val payload = "$tag $rawCommand\r\n".toByteArray(Charsets.UTF_8)
            writer.write(payload)
            writer.flush()

            val collected = mutableListOf<ImapResponseLine>()
            while (true) {
                val lineText = String(readLineBytes(), Charsets.ISO_8859_1)
                val literalMatch = literalSuffixRegex.find(lineText)
                if (literalMatch != null) {
                    val literalLen = literalMatch.groupValues[1].toInt()
                    val literalBytes = readExactBytes(literalLen)
                    collected += ImapResponseLine(lineText, literalBytes)
                    continue
                }
                if (lineText.startsWith("$tag ")) {
                    val remainder = lineText.removePrefix("$tag ").trim()
                    val spaceIdx = remainder.indexOf(' ')
                    val status = if (spaceIdx > 0) remainder.substring(0, spaceIdx) else remainder
                    val detail = if (spaceIdx > 0) remainder.substring(spaceIdx + 1) else ""
                    if (!status.equals("OK", ignoreCase = true)) {
                        throw ImapCommandException(status, detail)
                    }
                    return ImapTaggedResult(status, detail, collected)
                }
                collected += ImapResponseLine(lineText, null)
            }
        }

        private fun readLineBytes(): ByteArray {
            val out = ByteArrayOutputStream()
            while (true) {
                val b = reader.read()
                if (b == -1) {
                    if (out.size() == 0) throw EOFException("Verbindung vom IMAP-Server unerwartet geschlossen")
                    break
                }
                if (b == '\n'.code) break
                if (b != '\r'.code) out.write(b)
            }
            return out.toByteArray()
        }

        private fun readExactBytes(count: Int): ByteArray {
            val buffer = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val read = reader.read(buffer, offset, count - offset)
                if (read == -1) throw EOFException("Unvollständiges IMAP-Literal ($offset/$count Bytes)")
                offset += read
            }
            return buffer
        }

        private fun quoteImapString(value: String): String {
            val escaped = value.replace("\\", "\\\\").replace("\"", "\\\"")
            return "\"$escaped\""
        }
    }

    internal class ImapCommandException(val status: String, val detail: String) :
        IOException("IMAP $status: $detail")

    internal companion object {
        private val existsRegex = Regex("""^\*\s+(\d+)\s+EXISTS\b""", RegexOption.IGNORE_CASE)
        private val literalSuffixRegex = Regex("""[{](\d+)[}]$""")
        private val fetchStartRegex = Regex("""^\*\s+\d+\s+FETCH\s+\((.*)$""", RegexOption.IGNORE_CASE)
        private val uidRegex = Regex("""\bUID\s+(\d+)\b""", RegexOption.IGNORE_CASE)
        private val flagsRegex = Regex("""\bFLAGS\s+\(([^)]*)\)""", RegexOption.IGNORE_CASE)

        internal fun parseFetchLines(lines: List<ImapResponseLine>): List<EmailEintrag> {
            val result = mutableListOf<EmailEintrag>()
            var currentMeta = StringBuilder()
            var currentHeaderBytes: ByteArray? = null
            var currentBodyBytes: ByteArray? = null
            var inFetch = false

            fun flushCurrent() {
                if (!inFetch) return
                val meta = currentMeta.toString()
                val uid = uidRegex.find(meta)?.groupValues?.get(1)?.toLongOrNull()
                if (uid != null) {
                    val flags = flagsRegex.find(meta)?.groupValues?.get(1).orEmpty()
                    val isSeen = flags.contains("\\Seen", ignoreCase = true)
                    val headerText = String(currentHeaderBytes ?: ByteArray(0), Charsets.ISO_8859_1)
                    val parsed = MimeDecoder.parseHeaders(headerText)
                    val snippet = MimeDecoder.extractTextSnippet(
                        rawBody = currentBodyBytes ?: ByteArray(0),
                        topContentType = parsed.contentType,
                        topTransferEncoding = parsed.transferEncoding
                    )
                    result += EmailEintrag(
                        id = uid,
                        absender = parsed.from,
                        betreff = parsed.subject,
                        inhalt = snippet,
                        datum = parsed.date,
                        gelesen = isSeen,
                        imapUid = uid,
                        quelle = EmailQuelle.IMAP
                    )
                }
                inFetch = false
                currentMeta = StringBuilder()
                currentHeaderBytes = null
                currentBodyBytes = null
            }

            for (line in lines) {
                val fetchMatch = fetchStartRegex.find(line.text)
                if (fetchMatch != null) {
                    flushCurrent()
                    inFetch = true
                    currentMeta.append(fetchMatch.groupValues[1])
                    if (line.literal != null) {
                        assignLiteral(line.text, line.literal,
                            onHeader = { currentHeaderBytes = it },
                            onBody = { currentBodyBytes = it },
                            fallback = {
                                if (currentHeaderBytes == null) currentHeaderBytes = it else currentBodyBytes = it
                            }
                        )
                    }
                    if (line.literal == null && line.text.trimEnd().endsWith(")")) {
                        flushCurrent()
                    }
                } else if (inFetch) {
                    currentMeta.append(' ').append(line.text)
                    if (line.literal != null) {
                        assignLiteral(line.text, line.literal,
                            onHeader = { currentHeaderBytes = it },
                            onBody = { currentBodyBytes = it },
                            fallback = {
                                if (currentHeaderBytes == null) currentHeaderBytes = it else currentBodyBytes = it
                            }
                        )
                    } else if (line.text.trim() == ")") {
                        flushCurrent()
                    }
                }
            }
            flushCurrent()
            return result
        }

        private inline fun assignLiteral(
            lineText: String,
            bytes: ByteArray,
            onHeader: (ByteArray) -> Unit,
            onBody: (ByteArray) -> Unit,
            fallback: (ByteArray) -> Unit
        ) {
            val upper = lineText.uppercase()
            when {
                upper.contains("BODY[HEADER") -> onHeader(bytes)
                upper.contains("BODY[TEXT") || upper.contains("BODY[1") -> onBody(bytes)
                else -> fallback(bytes)
            }
        }
    }
}
