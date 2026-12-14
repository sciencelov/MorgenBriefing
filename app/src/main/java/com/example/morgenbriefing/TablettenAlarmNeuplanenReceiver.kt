package com.example.morgenbriefing

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TablettenAlarmNeuplanenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TablettenAlarmPlaner.alleGespeichertenPlanen(context)
    }
}
