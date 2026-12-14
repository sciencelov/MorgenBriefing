package com.example.morgenbriefing

import com.example.morgenbriefing.data.email.MimeDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MimeDecoderTest {

    @Test
    fun `decodes RFC 2047 Q and B encoded words with umlauts`() {
        val qEncoded = "=?UTF-8?Q?R=C3=BCckmeldung_f=C3=BCr_Morgen?= =?UTF-8?B?QnJpZWZpbmc=?="
        val decoded = MimeDecoder.decodeHeaderValue(qEncoded)
        assertEquals("Rückmeldung für MorgenBriefing", decoded)
    }

    @Test
    fun `parses headers and extracts sender display name`() {
        val raw = "From: \"Arztpraxis Dr. Weber\" <praxis@weber.de>\r\n" +
            "Subject: =?UTF-8?Q?Terminbest=C3=A4tigung?=\r\n" +
            "Date: Mon, 14 Dec 2026 08:15:00 +0100\r\n" +
            "Content-Type: text/plain; charset=UTF-8\r\n"

        val headers = MimeDecoder.parseHeaders(raw)
        assertEquals("Arztpraxis Dr. Weber", headers.from)
        assertEquals("Terminbestätigung", headers.subject)
    }

    @Test
    fun `formats RFC date as HH mm when same day and dd MM when older`() {
        val sameDay = MimeDecoder.formatRfcDate(
            "Mon, 14 Dec 2026 07:30:00 +0000",
            today = LocalDate.of(2026, 12, 14)
        )
        val older = MimeDecoder.formatRfcDate(
            "Sun, 13 Dec 2026 07:30:00 +0000",
            today = LocalDate.of(2026, 12, 14)
        )
        assertTrue(sameDay.contains(":"))
        assertEquals("13.12.", older)
    }

    @Test
    fun `extracts plain text part from multipart alternative`() {
        val body = (
            "--bound123\r\n" +
                "Content-Type: text/plain; charset=UTF-8\r\n" +
                "Content-Transfer-Encoding: quoted-printable\r\n\r\n" +
                "Hallo,=0Adas ist ein Test mit =C3=9Cmlaut.\r\n" +
                "--bound123\r\n" +
                "Content-Type: text/html; charset=UTF-8\r\n\r\n" +
                "<p>HTML Version</p>\r\n" +
                "--bound123--\r\n"
            ).toByteArray(Charsets.ISO_8859_1)

        val snippet = MimeDecoder.extractTextSnippet(
            rawBody = body,
            topContentType = "multipart/alternative; boundary=\"bound123\"",
            topTransferEncoding = ""
        )
        assertTrue(snippet.contains("Hallo,"))
        assertTrue(snippet.contains("Test mit Ümlaut."))
    }

    @Test
    fun `strips HTML when only text html is present`() {
        val html = "<html><body><h1>Titel</h1><p>Hallo&nbsp;Welt &amp; Mehr</p></body></html>"
        val snippet = MimeDecoder.extractTextSnippet(
            rawBody = html.toByteArray(Charsets.UTF_8),
            topContentType = "text/html; charset=UTF-8",
            topTransferEncoding = "8bit"
        )
        assertEquals("Titel\nHallo Welt & Mehr", snippet)
    }
}
