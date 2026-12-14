package com.example.morgenbriefing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.example.morgenbriefing.ui.Kachel
import kotlinx.coroutines.flow.StateFlow

/**
 * Holds top-level UI navigation state inside [SavedStateHandle] so the currently
 * opened tile survives configuration changes (screen rotation) and process death.
 */
class DashboardViewModel(private val savedStateHandle: SavedStateHandle) : ViewModel() {
    val offeneKachelName: StateFlow<String?> = savedStateHandle.getStateFlow(KEY_OPEN_TILE, null)

    fun oeffnen(kachel: Kachel?) {
        savedStateHandle[KEY_OPEN_TILE] = kachel?.name
    }

    fun schliessen() {
        savedStateHandle[KEY_OPEN_TILE] = null
    }

    private companion object {
        const val KEY_OPEN_TILE = "open_tile"
    }
}
