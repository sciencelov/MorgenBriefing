package com.example.morgenbriefing

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime

class BriefingViewModel(app: Application) : AndroidViewModel(app) {
    var wetter by mutableStateOf<Wetter?>(null)
    var wetterFehler by mutableStateOf(false)
    var termine by mutableStateOf<List<Termin>?>(null)
    var laedt by mutableStateOf(false)
    var aktualisiert by mutableStateOf<LocalTime?>(null)
    var kalenderErlaubt by mutableStateOf(
        ContextCompat.checkSelfPermission(app, Manifest.permission.READ_CALENDAR) ==
                PackageManager.PERMISSION_GRANTED
    )

    fun kalenderErlaubtSetzen(ok: Boolean) {
        kalenderErlaubt = ok
        laden()
    }

    fun laden() {
        if (laedt) return
        viewModelScope.launch {
            laedt = true
            try {
                val ctx = getApplication<Application>()
                val wetterJob = async { runCatching { ladeWetter() } }
                val terminJob = async {
                    if (kalenderErlaubt) {
                        runCatching { withContext(Dispatchers.IO) { ladeTermine(ctx) } }
                    } else null
                }
                val neu = wetterJob.await().getOrNull()
                if (neu != null) wetter = neu
                wetterFehler = wetter == null
                terminJob.await()?.getOrNull()?.let { termine = it }
                aktualisiert = LocalTime.now()
            } finally {
                laedt = false
            }
        }
    }
}
