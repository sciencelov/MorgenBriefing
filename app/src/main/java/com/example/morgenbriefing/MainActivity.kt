package com.example.morgenbriefing

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.example.morgenbriefing.ui.DashboardScreen
import com.example.morgenbriefing.ui.theme.MorgenbriefingTheme

class MainActivity : ComponentActivity() {
    private val dashboardVm: DashboardViewModel by viewModels()
    private val vm: BriefingViewModel by viewModels()
    private val einkauf: EinkaufViewModel by viewModels()
    private val tabletten: TablettenViewModel by viewModels()
    private val email: EmailViewModel by viewModels()
    private val verkehr: VerkehrViewModel by viewModels()
    private val tagebuch: TagebuchViewModel by viewModels()

    private val kalenderLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm.kalenderErlaubtSetzen(it) }

    private val benachrichtigungLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                benachrichtigungLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            MorgenbriefingTheme {
                DashboardScreen(dashboardVm, vm, einkauf, tabletten, email, verkehr, tagebuch) {
                    kalenderLauncher.launch(Manifest.permission.READ_CALENDAR)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.laden()
        tabletten.alleAlarmeNeuPlanen()
        if (email.hatImapKonto && email.letzteAktualisierung == null) {
            email.aktualisieren()
        }
    }
}
