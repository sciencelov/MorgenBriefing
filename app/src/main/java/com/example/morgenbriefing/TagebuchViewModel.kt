package com.example.morgenbriefing

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.morgenbriefing.data.storage.AtomicJsonStore
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class TagebuchEintrag(
    val datumIso: String,
    val stimmung: String,
    val text: String,
    val zeit: String
)

class TagebuchViewModel(app: Application) : AndroidViewModel(app) {
    private val store = AtomicJsonStore(
        file = File(app.filesDir, "tagebuch.json"),
        backupCorruptFile = true,
        fromJson = { o ->
            TagebuchEintrag(
                datumIso = o.getString("datumIso"),
                stimmung = o.optString("stimmung", "😊 Gut"),
                text = o.optString("text", ""),
                zeit = o.optString("zeit", "")
            )
        },
        toJson = {
            JSONObject()
                .put("datumIso", it.datumIso)
                .put("stimmung", it.stimmung)
                .put("text", it.text)
                .put("zeit", it.zeit)
        }
    )

    var eintraege by mutableStateOf(store.loadList())
        private set

    val heuteDatumIso: String
        get() = LocalDate.now().toString()

    val heutigerEintrag: TagebuchEintrag?
        get() = eintraege.firstOrNull { it.datumIso == heuteDatumIso }

    private fun speichern(neu: List<TagebuchEintrag>) {
        eintraege = neu
        viewModelScope.launch { store.saveList(neu) }
    }

    fun eintragSpeichern(text: String, stimmung: String, datumIso: String = heuteDatumIso) {
        val t = text.trim()
        val formattedDatum = try {
            LocalDate.parse(datumIso).format(DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMANY))
        } catch (_: Exception) {
            datumIso
        }
        val existiert = eintraege.firstOrNull { it.datumIso == datumIso }
        val neuEintrag = TagebuchEintrag(
            datumIso = datumIso,
            stimmung = stimmung,
            text = t,
            zeit = formattedDatum
        )
        val neuListe = if (existiert != null) {
            eintraege.map { if (it.datumIso == datumIso) neuEintrag else it }
        } else {
            listOf(neuEintrag) + eintraege
        }
        speichern(neuListe)
    }

    fun loeschen(eintrag: TagebuchEintrag) {
        speichern(eintraege.filter { it.datumIso != eintrag.datumIso })
    }
}
