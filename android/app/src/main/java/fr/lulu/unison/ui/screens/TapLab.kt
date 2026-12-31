package fr.lulu.unison.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.lulu.unison.R
import fr.lulu.unison.net.nearbyPermissions
import fr.lulu.unison.tap.TapSession
import fr.lulu.unison.tap.TapState
import fr.lulu.unison.tap.TapTuning
import fr.lulu.unison.ui.AppViewModel
import fr.lulu.unison.ui.LocalBottomInset
import fr.lulu.unison.ui.LocalNav
import fr.lulu.unison.ui.components.GlassButton
import fr.lulu.unison.ui.components.GlassPanel
import fr.lulu.unison.ui.components.Page
import fr.lulu.unison.ui.components.PrimaryButton
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Type
import kotlinx.coroutines.delay
import java.util.Locale

/** Menu développeur : ce que le toc mesure, en direct, et ses réglages. */
@Composable
fun TapLabScreen(vm: AppViewModel) {
    val nav = LocalNav.current
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.nearbyAllowed()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { allowed = context.nearbyAllowed() }
    val tuning by vm.tap.tuning.collectAsStateWithLifecycle()
    var round by remember { mutableIntStateOf(0) }
    var count by rememberSaveable { mutableIntStateOf(0) }
    var session by remember { mutableStateOf<TapSession?>(null) }

    // Un toc après l'autre, tant que la page est ouverte.
    LaunchedEffect(allowed, round) {
        if (!allowed) return@LaunchedEffect
        val s = vm.labTap()
        session = s
        s.answer(false)
        s.run()
    }
    val state = session?.state?.collectAsStateWithLifecycle()?.value
    val trace = session?.trace?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(state is TapState.Touched) {
        if (state !is TapState.Touched) return@LaunchedEffect
        count++
        delay(2_500)
        round++
    }

    Page(stringResource(R.string.tap_lab), nav.back, Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = LocalBottomInset.current + 16.dp)) {
            Text(stringResource(R.string.tap_lab_detail), style = Type.Body, color = Ink.Secondary, modifier = Modifier.padding(4.dp))
            if (!allowed) { PrimaryButton(stringResource(R.string.turn_on), { ask.launch(nearbyPermissions) }, Modifier.fillMaxWidth()); return@Column }
            GlassPanel(Modifier.fillMaxWidth().padding(top = 10.dp), padding = PaddingValues(16.dp)) {
                Text(
                    when (state) {
                        is TapState.Touched -> stringResource(R.string.tap_lab_touched)
                        is TapState.Failed -> state.message ?: state.reason.name
                        is TapState.Near -> "%d %%".format((state.closeness * 100).toInt()) + if (state.ready) " · OK" else " · …"
                        else -> stringResource(R.string.tap_lab_waiting)
                    },
                    style = Type.Hero, color = Ink.Primary,
                )
                Text(stringResource(R.string.tap_lab_count, count), style = Type.Title, color = Ink.Accent, modifier = Modifier.padding(vertical = 6.dp))
                trace?.let { t ->
                    // Des mesures brutes, à recopier telles quelles dans un rapport.
                    val lines = t.peers.map { (id, rssi) -> "${id.take(6)}  ${rssi.toInt()} dBm" + if (id in t.linked) "  L2CAP" else "" } + listOf(
                        "connect ${t.linkMs ?: "-"} ms · rtt ${t.rttMs} ms",
                        "shock ${"%.1f".format(Locale.US, t.lastStrength)} m/s² · ${t.shocks} / ${t.theirShocks}",
                        "gap ${t.lastGapMs ?: "-"} ms",
                    )
                    lines.forEach { Text(it, style = Type.Body, color = Ink.Secondary) }
                }
            }
            GlassPanel(Modifier.fillMaxWidth().padding(top = 14.dp), padding = PaddingValues(16.dp)) {
                Text(stringResource(R.string.tap_lab_shock, "%.1f".format(tuning.shock)), style = Type.Row, color = Ink.Primary)
                Slider(tuning.shock, { vm.tap.tune(tuning.copy(shock = it)) }, valueRange = 1f..12f)
                Text(stringResource(R.string.tap_lab_window, tuning.windowMs), style = Type.Row, color = Ink.Primary)
                Slider(tuning.windowMs.toFloat(), { vm.tap.tune(tuning.copy(windowMs = it.toInt())) }, valueRange = 40f..400f)
                Text(stringResource(R.string.tap_lab_reach, tuning.reach), style = Type.Row, color = Ink.Primary)
                Slider(tuning.reach.toFloat(), { vm.tap.tune(tuning.copy(reach = it.toInt())) }, valueRange = -90f..-50f)
                Spacer(Modifier.height(8.dp))
                GlassButton(stringResource(R.string.tap_lab_defaults), { vm.tap.tune(TapTuning()) }, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(12.dp))
            GlassButton(stringResource(R.string.try_again), { round++ }, Modifier.fillMaxWidth())
        }
    }
}
