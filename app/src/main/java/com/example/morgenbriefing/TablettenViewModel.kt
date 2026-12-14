package com.example.morgenbriefing

import android.app.Application
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.core.content.ContextCompat
import com.example.morgenbriefing.data.storage.AtomicJsonStore
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.Locale

enum class TablettenStatus { AKTIV, EINGENOMMEN, INAKTIV }

data class Tablette(
    val id: Long,
    val name: String,
    val stunde: Int,
    val minute: Int,
    val status: TablettenStatus,
    val notiz: String = "",
    val erinnerungAktiv: Boolean = true
) {
    val uhrzeitFormatted: String
        get() = String.format(Locale.getDefault(), "%02d:%02d", stunde, minute)
}

class TablettenViewModel(app: Application) : AndroidViewModel(app) {
    private val appContext = app.applicationContext
    private val store = AtomicJsonStore(
        file = File(app.filesDir, "tabletten.json"),
        backupCorruptFile = true,
        fromJson = { o ->
            Tablette(
                id = o.getLong("id"),
                name = o.getString("name"),
                stunde = o.optInt("stunde", 8),
                minute = o.optInt("minute", 0),
                status = runCatching { TablettenStatus.valueOf(o.getString("status")) }
                    .getOrDefault(TablettenStatus.AKTIV),
                notiz = o.optString("notiz", ""),
                erinnerungAktiv = o.optBoolean("erinnerungAktiv", true)
            )
        },
        toJson = {
            JSONObject()
                .put("id", it.id)
                .put("name", it.name)
                .put("stunde", it.stunde)
                .put("minute", it.minute)
                .put("status", it.status.name)
                .put("notiz", it.notiz)
                .put("erinnerungAktiv", it.erinnerungAktiv)
        }
    )

    var tabletten by mutableStateOf(store.loadList())
        private set

    var exakteAlarmeErlaubt by mutableStateOf(false)
        private set

    var benachrichtigungenErlaubt by mutableStateOf(false)
        private set

    var klingeltonUri by mutableStateOf(TablettenAlarmPlaner.gespeicherterKlingelton(appContext))
        private set

    init {
        berechtigungenAktualisieren()
        tabletten.forEach { alarmPlanen(it) }
    }

    fun berechtigungenAktualisieren() {
        exakteAlarmeErlaubt = TablettenAlarmPlaner.exakteAlarmeErlaubt(appContext)
        benachrichtigungenErlaubt =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
    }

    fun alleAlarmeNeuPlanen() {
        berechtigungenAktualisieren()
        tabletten.forEach { alarmPlanen(it) }
    }

    fun klingeltonSpeichern(uri: Uri?) {
        TablettenAlarmPlaner.klingeltonSpeichern(appContext, uri)
        klingeltonUri = uri
    }

    private fun speichern(neu: List<Tablette>) {
        tabletten = neu
        viewModelScope.launch { store.saveList(neu) }
    }

    fun hinzufuegen(name: String, stunde: Int, minute: Int, notiz: String = "", erinnerungAktiv: Boolean = true) {
        val bereinigterName = name.trim()
        if (bereinigterName.isEmpty()) return
        val t = Tablette(
            id = System.currentTimeMillis(),
            name = bereinigterName,
            stunde = stunde,
            minute = minute,
            status = TablettenStatus.AKTIV,
            notiz = notiz.trim(),
            erinnerungAktiv = erinnerungAktiv
        )
        val neu = tabletten + t
        speichern(neu)
        alarmPlanen(t)
    }

    fun antippen(t: Tablette) {
        val neuStatus = when (t.status) {
            TablettenStatus.AKTIV -> TablettenStatus.EINGENOMMEN
            TablettenStatus.EINGENOMMEN -> TablettenStatus.AKTIV
            TablettenStatus.INAKTIV -> TablettenStatus.AKTIV
        }
        val geaendert = t.copy(status = neuStatus)
        speichern(tabletten.map { if (it.id == t.id) geaendert else it })
        alarmPlanen(geaendert)
    }

    fun notizSpeichern(t: Tablette, neueNotiz: String) {
        val geaendert = t.copy(notiz = neueNotiz.trim())
        speichern(tabletten.map { if (it.id == t.id) geaendert else it })
    }

    fun erinnerungUmschalten(t: Tablette) {
        val geaendert = t.copy(erinnerungAktiv = !t.erinnerungAktiv)
        speichern(tabletten.map { if (it.id == t.id) geaendert else it })
        alarmPlanen(geaendert)
    }

    fun loeschen(t: Tablette) {
        alarmLoeschen(t.id)
        speichern(tabletten.filter { it.id != t.id })
    }

    fun tagZuruecksetzen() {
        val neu = tabletten.map {
            if (it.status == TablettenStatus.EINGENOMMEN) it.copy(status = TablettenStatus.AKTIV) else it
        }
        speichern(neu)
        neu.forEach { alarmPlanen(it) }
    }

    private fun alarmPlanen(t: Tablette) {
        if (!t.erinnerungAktiv || t.status != TablettenStatus.AKTIV) {
            TablettenAlarmPlaner.loeschen(appContext, t.id)
            return
        }
        TablettenAlarmPlaner.planen(appContext, t.id, t.name, t.stunde, t.minute)
    }

    private fun alarmLoeschen(id: Long) {
        TablettenAlarmPlaner.loeschen(appContext, id)
    }
}
