package com.example.morgenbriefing.data.email

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

data class ParsedEmailHeaders(
    val from: String,
    val subject: String,
    val date: String,
    val contentType: String,
    val transferEncoding: String
)

/**
 * Pure Kotlin RFC 2047 / MIME decoder for IMAP headers and message bodies.
 * Uses only standard JDK APIs so it is fully testable on the local JVM.
 */
object MimeDecoder {
    private val encodedWordRegex = Regex("""=\?([^?]+)\?([QqBb])\?([^?]*)\?=""")
    private val adjacentEncodedWordsRegex = Regex("""(\?=)\s+(=\?)""")
    private val charsetParamRegex = Regex("""charset\s*=\s*"?([A-Za-z0-9._-]+)"?""", RegexOption.IGNORE_CASE)
    private val boundaryParamRegex = Regex("""boundary\s*=\s*(?:"([^"]+)"|([^\s;]+))""", RegexOption.IGNORE_CASE)
    private val htmlTagRegex = Regex("""<[^>]+>""")
    private val styleOrScriptRegex = Regex("""<(style|script)\b[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE)
    private val multiSpaceRegex = Regex("""[ \t]+""")
    private val multiNewlineRegex = Regex("""\n{3,}""")

    fun parseHeaders(rawHeaders: String): ParsedEmailHeaders {
        val unfolded = rawHeaders
            .replace("\r\n", "\n")
            .replace(Regex("""\n[ \t]+"""), " ")

        val map = linkedMapOf<String, String>()
        for (line in unfolded.lineSequence()) {
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase(Locale.ROOT)
                val value = line.substring(idx + 1).trim()
                if (key !in map) {
                    map[key] = value
                }
            }
        }

        val rawFrom = decodeHeaderValue(map["from"].orEmpty())
        val rawSubject = decodeHeaderValue(map["subject"].orEmpty()).ifBlank { "(Kein Betreff)" }
        val formattedDate = formatRfcDate(map["date"].orEmpty())

        return ParsedEmailHeaders(
            from = extractDisplayNameOrAddress(rawFrom).ifBlank { "Unbekannt" },
            subject = rawSubject,
            date = formattedDate,
            contentType = map["content-type"].orEmpty(),
            transferEncoding = map["content-transfer-encoding"].orEmpty()
        )
    }

    fun decodeHeaderValue(input: String): String {
        if (!input.contains("=?")) return input.trim()
        val collapsed = adjacentEncodedWordsRegex.replace(input, "$1$2")
        return encodedWordRegex.replace(collapsed) { match ->
            val charset = resolveCharset(match.groupValues[1])
            val encoding = match.groupValues[2].uppercase(Locale.ROOT)
            val payload = match.groupValues[3]
            try {
                when (encoding) {
                    "B" -> String(Base64.getDecoder().decode(payload), charset)
                    "Q" -> decodeQuotedPrintable(payload.replace('_', ' '), charset)
                    else -> match.value
                }
            } catch (_: Exception) {
                match.value
            }
        }.trim()
    }

    fun extractDisplayNameOrAddress(rawFrom: String): String {
        val trimmed = rawFrom.trim()
        val ltIdx = trimmed.indexOf('<')
        val gtIdx = trimmed.indexOf('>')
        if (ltIdx > 0 && gtIdx > ltIdx) {
            val display = trimmed.substring(0, ltIdx).trim().trim('"', '\'')
            if (display.isNotBlank()) return display
            return trimmed.substring(ltIdx + 1, gtIdx).trim()
        }
        return trimmed.removePrefix("<").removeSuffix(">").trim()
    }

    fun formatRfcDate(rawDate: String, today: LocalDate = LocalDate.now()): String {
        if (rawDate.isBlank()) return "Heute"
        val cleaned = rawDate.trim().replace(Regex("""\s*\([^)]*\)\s*$"""), "")
        return try {
            val zdt = ZonedDateTime.parse(cleaned, DateTimeFormatter.RFC_1123_DATE_TIME)
                .withZoneSameInstant(ZoneId.systemDefault())
            if (zdt.toLocalDate() == today) {
                zdt.format(DateTimeFormatter.ofPattern("HH:mm"))
            } else {
                zdt.format(DateTimeFormatter.ofPattern("dd.MM."))
            }
        } catch (_: Exception) {
            rawDate.take(16).trim().ifBlank { "Heute" }
        }
    }

    fun extractTextSnippet(
        rawBody: ByteArray,
        topContentType: String,
        topTransferEncoding: String,
        maxLength: Int = 500
    ): String {
        val text = extractBestText(rawBody, topContentType, topTransferEncoding)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lines()
            .joinToString("\n") { it.replace(multiSpaceRegex, " ").trim() }
            .replace(multiNewlineRegex, "\n\n")
            .trim()
        return if (text.length > maxLength) text.take(maxLength).trimEnd() + "…" else text
    }

    private fun extractBestText(
        rawBody: ByteArray,
        contentType: String,
        transferEncoding: String,
        depth: Int = 0
    ): String {
        if (depth > 4) return ""
        val boundary = boundaryParamRegex.find(contentType)?.let {
            it.groupValues[1].ifBlank { it.groupValues[2] }
        }

        if (boundary != null) {
            val rawString = String(rawBody, Charsets.ISO_8859_1)
            val marker = "--$boundary"
            val sections = rawString.split(marker)
            var htmlFallback: String? = null

            for (section in sections.drop(1)) {
                if (section.startsWith("--")) break
                val normalized = section.removePrefix("\r\n").removePrefix("\n")
                val separatorIdx = findHeaderBodySeparator(normalized)
                if (separatorIdx < 0) continue

                val partHeaders = normalized.substring(0, separatorIdx)
                val partBodyStr = normalized.substring(separatorIdx).removePrefix("\r\n\r\n").removePrefix("\n\n")
                val parsedPart = parseHeaders(partHeaders)
                val partCt = parsedPart.contentType.lowercase(Locale.ROOT)
                val partBytes = partBodyStr.toByteArray(Charsets.ISO_8859_1)

                if (partCt.contains("multipart/")) {
                    val nested = extractBestText(partBytes, parsedPart.contentType, parsedPart.transferEncoding, depth + 1)
                    if (nested.isNotBlank()) return nested
                } else if (partCt.isBlank() || partCt.contains("text/plain")) {
                    val decoded = decodeTransferBytes(partBytes, parsedPart.transferEncoding, parsedPart.contentType)
                    if (decoded.isNotBlank()) return decoded
                } else if (partCt.contains("text/html") && htmlFallback == null) {
                    val decodedHtml = decodeTransferBytes(partBytes, parsedPart.transferEncoding, parsedPart.contentType)
                    htmlFallback = stripHtml(decodedHtml)
                }
            }
            return htmlFallback.orEmpty()
        }

        val decoded = decodeTransferBytes(rawBody, transferEncoding, contentType)
        return if (contentType.lowercase(Locale.ROOT).contains("text/html")) {
            stripHtml(decoded)
        } else {
            decoded
        }
    }

    private fun findHeaderBodySeparator(text: String): Int {
        val crlf = text.indexOf("\r\n\r\n")
        if (crlf >= 0) return crlf
        return text.indexOf("\n\n")
    }

    private fun decodeTransferBytes(rawBytes: ByteArray, transferEncoding: String, contentType: String): String {
        val charset = charsetParamRegex.find(contentType)?.groupValues?.get(1)?.let(::resolveCharset)
            ?: Charsets.UTF_8
        val rawAscii = String(rawBytes, Charsets.ISO_8859_1)
        return when (transferEncoding.trim().lowercase(Locale.ROOT)) {
            "base64" -> {
                val cleaned = rawAscii.filterNot { it.isWhitespace() }
                try {
                    String(Base64.getMimeDecoder().decode(cleaned), charset)
                } catch (_: Exception) {
                    String(rawBytes, charset)
                }
            }
            "quoted-printable" -> decodeQuotedPrintable(rawAscii, charset)
            else -> String(rawBytes, charset)
        }
    }

    fun decodeQuotedPrintable(input: String, charset: Charset = Charsets.UTF_8): String {
        val normalized = input.replace("=\r\n", "").replace("=\n", "")
        val out = ByteArrayOutputStream(normalized.length)
        var i = 0
        while (i < normalized.length) {
            val ch = normalized[i]
            if (ch == '=' && i + 2 < normalized.length) {
                val hex = normalized.substring(i + 1, i + 3)
                val byteVal = hex.toIntOrNull(16)
                if (byteVal != null) {
                    out.write(byteVal)
                    i += 3
                    continue
                }
            }
            out.write(ch.code and 0xFF)
            i++
        }
        return out.toString(charset.name())
    }

    fun stripHtml(html: String): String {
        return html
            .replace(styleOrScriptRegex, " ")
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</(?:p|div|li|tr|h[1-6])>""", RegexOption.IGNORE_CASE), "\n")
            .replace(htmlTagRegex, " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&auml;", "ä")
            .replace("&ouml;", "ö")
            .replace("&uuml;", "ü")
            .replace("&Auml;", "Ä")
            .replace("&Ouml;", "Ö")
            .replace("&Uuml;", "Ü")
            .replace("&szlig;", "ß")
    }

    private fun resolveCharset(name: String): Charset = try {
        Charset.forName(name.trim())
    } catch (_: Exception) {
        Charsets.UTF_8
    }
}
