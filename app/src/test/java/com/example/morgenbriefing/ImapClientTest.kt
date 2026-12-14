package com.example.morgenbriefing

import com.example.morgenbriefing.data.email.EmailQuelle
import com.example.morgenbriefing.data.email.ImapClient
import com.example.morgenbriefing.data.email.ImapConfig
import com.example.morgenbriefing.data.email.ImapTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.concurrent.thread

class ImapClientTest {

    private val sampleConfig = ImapConfig(
        host = "imap.example.com",
        port = 993,
        username = "user@example.com",
        password = "secret",
        folder = "INBOX",
        useTls = true,
        maxMessages = 10
    )

    @Test
    fun `fetchRecentEmails parses UIDs, flags, headers and literal body`() = runBlocking {
        val headerLiteral = (
            "From: Alice <alice@example.com>\r\n" +
                "Subject: =?UTF-8?Q?Guten_Morgen?=\r\n" +
                "Date: Mon, 14 Dec 2026 07:00:00 +0100\r\n" +
                "Content-Type: text/plain; charset=UTF-8\r\n\r\n"
            ).toByteArray(Charsets.ISO_8859_1)
        val bodyLiteral = "Kaffee steht bereit!".toByteArray(Charsets.UTF_8)

        val client = ImapClient(transportFactory = { _, _, _, _ ->
            createScriptedTransport { cmd ->
                when {
                    cmd.contains("LOGIN ") -> listOf("${cmd.substringBefore(' ')} OK Logged in\r\n".toByteArray())
                    cmd.contains("SELECT ") -> listOf(
                        "* 1 EXISTS\r\n".toByteArray(),
                        "${cmd.substringBefore(' ')} OK [READ-WRITE] Select completed\r\n".toByteArray()
                    )
                    cmd.contains("UID SEARCH ALL") -> listOf(
                        "* SEARCH 101 102\r\n".toByteArray(),
                        "${cmd.substringBefore(' ')} OK Search completed\r\n".toByteArray()
                    )
                    cmd.contains("UID FETCH") -> listOf(
                        "* 1 FETCH (UID 102 FLAGS () BODY[HEADER.FIELDS (FROM SUBJECT DATE CONTENT-TYPE CONTENT-TRANSFER-ENCODING)] {${headerLiteral.size}}\r\n".toByteArray(),
                        headerLiteral,
                        " BODY[TEXT]<0> {${bodyLiteral.size}}\r\n".toByteArray(),
                        bodyLiteral,
                        ")\r\n".toByteArray(),
                        "${cmd.substringBefore(' ')} OK Fetch completed\r\n".toByteArray()
                    )
                    cmd.contains("LOGOUT") -> listOf("${cmd.substringBefore(' ')} OK Bye\r\n".toByteArray())
                    else -> listOf("${cmd.substringBefore(' ')} BAD Unknown\r\n".toByteArray())
                }
            }
        })

        val result = client.fetchRecentEmails(sampleConfig)
        assertTrue(result.isSuccess)
        val emails = result.getOrThrow()
        assertEquals(1, emails.size)
        val mail = emails.first()
        assertEquals(102L, mail.imapUid)
        assertEquals("Alice", mail.absender)
        assertEquals("Guten Morgen", mail.betreff)
        assertEquals("Kaffee steht bereit!", mail.inhalt)
        assertFalse(mail.gelesen)
        assertEquals(EmailQuelle.IMAP, mail.quelle)
    }

    @Test
    fun `testConnection fails cleanly on authentication error`() = runBlocking {
        val client = ImapClient(transportFactory = { _, _, _, _ ->
            createScriptedTransport { cmd ->
                when {
                    cmd.contains("LOGIN ") -> listOf("${cmd.substringBefore(' ')} NO [AUTHENTICATIONFAILED] Invalid credentials\r\n".toByteArray())
                    else -> listOf("${cmd.substringBefore(' ')} OK\r\n".toByteArray())
                }
            }
        })

        val res = client.testConnection(sampleConfig)
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()?.message?.contains("Anmeldung fehlgeschlagen") == true)
    }

    @Test
    fun `setSeenFlag sends UID STORE command`() = runBlocking {
        val sentCommands = mutableListOf<String>()
        val client = ImapClient(transportFactory = { _, _, _, _ ->
            createScriptedTransport { cmd ->
                sentCommands += cmd
                val tag = cmd.substringBefore(' ')
                listOf("$tag OK Done\r\n".toByteArray())
            }
        })

        val res = client.setSeenFlag(sampleConfig, uid = 102L, seen = true)
        assertTrue(res.isSuccess)
        assertTrue(sentCommands.any { it.contains("UID STORE 102 +FLAGS.SILENT (\\Seen)") })
    }

    private fun createScriptedTransport(responder: (String) -> List<ByteArray>): ImapTransport {
        val serverToClientIn = PipedInputStream()
        val serverToClientOut = PipedOutputStream(serverToClientIn)
        val clientToServerIn = PipedInputStream()
        val clientToServerOut = PipedOutputStream(clientToServerIn)

        thread(isDaemon = true) {
            serverToClientOut.write("* OK Mock IMAP ready\r\n".toByteArray())
            serverToClientOut.flush()
            val reader = clientToServerIn.bufferedReader(Charsets.UTF_8)
            while (true) {
                val line = reader.readLine() ?: break
                val chunks = responder(line)
                for (chunk in chunks) {
                    serverToClientOut.write(chunk)
                }
                serverToClientOut.flush()
                if (line.contains("LOGOUT")) break
            }
            runCatching { serverToClientOut.close() }
        }

        return object : ImapTransport {
            override val input: InputStream = serverToClientIn
            override val output: OutputStream = clientToServerOut
            override fun close() {
                runCatching { serverToClientIn.close() }
                runCatching { clientToServerOut.close() }
            }
        }
    }
}
