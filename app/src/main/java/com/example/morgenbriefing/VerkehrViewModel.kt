package com.example.morgenbriefing

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.morgenbriefing.data.storage.AtomicJsonStore
import com.example.morgenbriefing.data.traffic.TrafficRoute
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

class VerkehrViewModel(app: Application) : AndroidViewModel(app) {
    private val store = AtomicJsonStore(
        file = File(app.filesDir, "verkehr.json"),
        backupCorruptFile = true,
        fromJson = { json ->
            TrafficRoute(
                id = json.getLong("id"),
                name = json.getString("name"),
                von = json.getString("von"),
                nach = json.getString("nach")
            )
        },
        toJson = { route ->
            JSONObject()
                .put("id", route.id)
                .put("name", route.name)
                .put("von", route.von)
                .put("nach", route.nach)
        }
    )

    var routen by mutableStateOf(store.loadList { emptyList() })
        private set

    private fun speichern(neu: List<TrafficRoute>) {
        routen = neu
        viewModelScope.launch { store.saveList(neu) }
    }

    fun hinzufuegen(name: String, von: String, nach: String) {
        val routeName = name.trim()
        val start = von.trim()
        val ziel = nach.trim()
        if (routeName.isEmpty() || start.isEmpty() || ziel.isEmpty()) return

        speichern(
            routen + TrafficRoute(
                id = System.currentTimeMillis(),
                name = routeName,
                von = start,
                nach = ziel
            )
        )
    }

    fun loeschen(route: TrafficRoute) {
        speichern(routen.filterNot { it.id == route.id })
    }
}
