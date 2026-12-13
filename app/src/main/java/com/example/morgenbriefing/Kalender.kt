package com.example.morgenbriefing

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class Termin(
    val titel: String,
    val beginn: Long,
    val ende: Long,
    val ganztaegig: Boolean,
    val ort: String?
)

fun ladeTermine(context: Context): List<Termin> {
    val heute = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val von = heute.atStartOfDay(zone).toInstant().toEpochMilli()
    val bis = heute.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, von)
        ContentUris.appendId(it, bis)
    }.build()

    val projektion = arrayOf(
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY,
        CalendarContract.Instances.EVENT_LOCATION
    )

    val liste = mutableListOf<Termin>()
    context.contentResolver.query(
        uri, projektion, null, null, "${CalendarContract.Instances.BEGIN} ASC"
    )?.use { c ->
        while (c.moveToNext()) {
            val beginn = c.getLong(1)
            val ende = c.getLong(2)
            val ganz = c.getInt(3) == 1
            if (ganz) {
                // Ganztägige Termine sind in UTC gespeichert: Datum gesondert prüfen
                val tagBeginn = Instant.ofEpochMilli(beginn).atZone(ZoneOffset.UTC).toLocalDate()
                val tagEnde = Instant.ofEpochMilli(ende).atZone(ZoneOffset.UTC).toLocalDate()
                if (heute.isBefore(tagBeginn) || !heute.isBefore(tagEnde)) continue
            }
            liste += Termin(
                titel = c.getString(0) ?: "(ohne Titel)",
                beginn = beginn,
                ende = ende,
                ganztaegig = ganz,
                ort = c.getString(4)?.takeIf { it.isNotBlank() }
            )
        }
    }
    return liste.sortedWith(compareByDescending<Termin> { it.ganztaegig }.thenBy { it.beginn })
}