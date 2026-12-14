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

enum class ArtikelStatus { INAKTIV, AKTIV, ERLEDIGT }

data class Artikel(val id: Long, val name: String, val status: ArtikelStatus)

class EinkaufViewModel(app: Application) : AndroidViewModel(app) {
    private val store = AtomicJsonStore(
        file = File(app.filesDir, "einkauf.json"),
        backupCorruptFile = true,
        fromJson = { o ->
            Artikel(
                id = o.getLong("id"),
                name = o.getString("name"),
                status = runCatching { ArtikelStatus.valueOf(o.getString("status")) }
                    .getOrDefault(ArtikelStatus.AKTIV)
            )
        },
        toJson = {
            JSONObject()
                .put("id", it.id)
                .put("name", it.name)
                .put("status", it.status.name)
        }
    )

    var artikel by mutableStateOf(store.loadList())
        private set

    private fun speichern(neu: List<Artikel>) {
        artikel = neu
        viewModelScope.launch { store.saveList(neu) }
    }

    fun hinzufuegen(eingabe: String) {
        val name = eingabe.trim()
        if (name.isEmpty()) return
        val vorhanden = artikel.firstOrNull { it.name.equals(name, ignoreCase = true) }
        if (vorhanden != null) {
            speichern(artikel.map { if (it.id == vorhanden.id) it.copy(status = ArtikelStatus.AKTIV) else it })
        } else {
            speichern(artikel + Artikel(System.currentTimeMillis(), name, ArtikelStatus.AKTIV))
        }
    }

    fun antippen(a: Artikel) {
        val neu = when (a.status) {
            ArtikelStatus.AKTIV -> ArtikelStatus.ERLEDIGT
            ArtikelStatus.ERLEDIGT -> ArtikelStatus.AKTIV
            ArtikelStatus.INAKTIV -> ArtikelStatus.AKTIV
        }
        speichern(artikel.map { if (it.id == a.id) it.copy(status = neu) else it })
    }

    fun loeschen(a: Artikel) = speichern(artikel.filter { it.id != a.id })

    fun einkaufAbschliessen() = speichern(
        artikel.map { if (it.status == ArtikelStatus.ERLEDIGT) it.copy(status = ArtikelStatus.INAKTIV) else it }
    )
}
