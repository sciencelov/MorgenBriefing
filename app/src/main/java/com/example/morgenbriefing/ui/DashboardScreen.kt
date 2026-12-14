package com.example.morgenbriefing.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.morgenbriefing.BriefingViewModel
import com.example.morgenbriefing.DashboardViewModel
import com.example.morgenbriefing.EinkaufViewModel
import com.example.morgenbriefing.EmailViewModel
import com.example.morgenbriefing.TablettenViewModel
import com.example.morgenbriefing.TagebuchViewModel
import com.example.morgenbriefing.VerkehrViewModel
import com.example.morgenbriefing.ui.components.KachelHoehe
import com.example.morgenbriefing.ui.details.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Kachel { EMAIL, TERMINE, WETTER, VERKEHR, TABLETTEN, EINKAUF, TAGEBUCH }

@Composable
fun DashboardScreen(
    dashboardVm: DashboardViewModel,
    vm: BriefingViewModel,
    einkauf: EinkaufViewModel,
    tabletten: TablettenViewModel,
    email: EmailViewModel,
    verkehr: VerkehrViewModel,
    tagebuch: TagebuchViewModel,
    onKalenderErlauben: () -> Unit
) {
    val offenName by dashboardVm.offeneKachelName.collectAsState()
    val offen = offenName?.let { runCatching { Kachel.valueOf(it) }.getOrNull() }

    LaunchedEffect(vm.wetter) {
        verkehr.bewertungenMitWetterAktualisieren(vm.wetter)
    }

    BackHandler(enabled = offen != null) { dashboardVm.schliessen() }

    AnimatedContent(
        targetState = offen,
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        transitionSpec = {
            (fadeIn(tween(260)) + scaleIn(initialScale = 0.94f, animationSpec = tween(260))) togetherWith
                fadeOut(tween(160))
        },
        label = "ansicht"
    ) { ziel ->
        if (ziel == null) {
            Uebersicht(vm, einkauf, tabletten, email, verkehr, tagebuch) { dashboardVm.oeffnen(it) }
        } else {
            Detail(
                kachel = ziel,
                vm = vm,
                einkauf = einkauf,
                tabletten = tabletten,
                email = email,
                verkehr = verkehr,
                tagebuch = tagebuch,
                onKalenderErlauben = onKalenderErlauben,
                onZurueck = { dashboardVm.schliessen() }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Uebersicht(
    vm: BriefingViewModel,
    einkauf: EinkaufViewModel,
    tabletten: TablettenViewModel,
    email: EmailViewModel,
    verkehr: VerkehrViewModel,
    tagebuch: TagebuchViewModel,
    onOeffnen: (Kachel) -> Unit
) {
    val stunde = LocalTime.now().hour
    val gruss = when {
        stunde < 11 -> "Guten Morgen"
        stunde < 17 -> "Guten Tag"
        else -> "Guten Abend"
    }
    val datum = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY))

    PullToRefreshBox(
        isRefreshing = vm.laedt || email.istLaden,
        onRefresh = {
            vm.laden()
            email.aktualisieren()
        },
        modifier = Modifier.fillMaxSize()
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 600.dp
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column {
                    Text(gruss, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    Text(
                        datum,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    vm.aktualisiert?.let {
                        Text(
                            "Aktualisiert ${it.format(DateTimeFormatter.ofPattern("HH:mm"))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                if (isWide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        KachelEmail(email, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.EMAIL) }
                        KachelTermine(vm, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.TERMINE) }
                        KachelWetter(vm, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.WETTER) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        KachelVerkehr(verkehr, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.VERKEHR) }
                        KachelTabletten(tabletten, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.TABLETTEN) }
                        KachelEinkauf(einkauf, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.EINKAUF) }
                    }
                    KachelTagebuch(tagebuch, Modifier.fillMaxWidth().height(130.dp)) { onOeffnen(Kachel.TAGEBUCH) }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        KachelEmail(email, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.EMAIL) }
                        KachelTermine(vm, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.TERMINE) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        KachelWetter(vm, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.WETTER) }
                        KachelVerkehr(verkehr, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.VERKEHR) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        KachelTabletten(tabletten, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.TABLETTEN) }
                        KachelEinkauf(einkauf, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.EINKAUF) }
                    }
                    KachelTagebuch(tagebuch, Modifier.fillMaxWidth().height(130.dp)) { onOeffnen(Kachel.TAGEBUCH) }
                }
            }
        }
    }
}

@Composable
private fun Detail(
    kachel: Kachel,
    vm: BriefingViewModel,
    einkauf: EinkaufViewModel,
    tabletten: TablettenViewModel,
    email: EmailViewModel,
    verkehr: VerkehrViewModel,
    tagebuch: TagebuchViewModel,
    onKalenderErlauben: () -> Unit,
    onZurueck: () -> Unit
) {
    when (kachel) {
        Kachel.EMAIL -> EmailDetail(email, onZurueck)
        Kachel.VERKEHR -> VerkehrDetail(verkehr, vm, onZurueck)
        Kachel.TABLETTEN -> TablettenDetail(tabletten, onZurueck)
        Kachel.TAGEBUCH -> TagebuchDetail(tagebuch, onZurueck)
        Kachel.EINKAUF -> EinkaufDetail(einkauf, onZurueck)
        Kachel.TERMINE -> TermineDetail(vm, onKalenderErlauben, onZurueck)
        Kachel.WETTER -> WetterDetail(vm, onZurueck)
    }
}
