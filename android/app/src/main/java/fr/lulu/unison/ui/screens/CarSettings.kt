package fr.lulu.unison.ui.screens

import fr.lulu.unison.ui.components.PanelCut
import fr.lulu.unison.ui.theme.expressive
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.lulu.unison.R
import fr.lulu.unison.auto.CarBluetooth
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.ui.AppViewModel
import fr.lulu.unison.ui.components.GlassButton
import fr.lulu.unison.ui.components.GlassPanel
import fr.lulu.unison.ui.components.Glyph
import fr.lulu.unison.ui.components.pressable
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Type

private const val ANDROID_AUTO = "com.google.android.projection.gearhead"

/** Réglages « En voiture ». L'autorisation Bluetooth n'est demandée qu'ici, en activant l'option. */
@Composable
internal fun CarPage(vm: AppViewModel) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val suggestion by vm.carSuggestion.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(CarBluetooth.allowed(context)) }
    var devices by remember { mutableStateOf(CarBluetooth.paired(context)) }
    var refused by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = CarBluetooth.allowed(context)
        devices = CarBluetooth.paired(context)
        refused = !allowed
        if (allowed) vm.setCarSuggestion(true)
    }
    // On revient peut-être des réglages d'Android, Bluetooth allumé ou autorisation donnée.
    LifecycleResumeEffect(Unit) {
        allowed = CarBluetooth.allowed(context)
        devices = CarBluetooth.paired(context)
        onPauseOrDispose { }
    }
    val on = suggestion.on && allowed
    GlassPanel(Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
        SwitchRow(stringResource(R.string.suggest_car_mode), stringResource(R.string.suggest_car_mode_detail), on) {
            if (on) vm.setCarSuggestion(false)
            else if (allowed) vm.setCarSuggestion(true)
            else if (refused && activity?.shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT) == false) {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.fromParts("package", context.packageName, null)))
            } else launcher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS))
        }
        if (refused && !allowed) {
            Text(stringResource(R.string.car_needs_bluetooth), style = Type.Caption, color = Ink.Danger, modifier = Modifier.padding(top = 10.dp))
        }
    }
    if (on) {
        Label(stringResource(R.string.your_car))
        GlassPanel(Modifier.fillMaxWidth(), padding = PaddingValues(vertical = 4.dp)) {
            if (devices.isEmpty()) {
                Text(stringResource(R.string.no_paired_device), style = Type.Body, color = Ink.Secondary, modifier = Modifier.padding(16.dp))
                GlassButton(stringResource(R.string.open_android_settings), { runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
            }
            devices.forEachIndexed { i, d ->
                if (expressive && i > 0) PanelCut()
                val chosen = d.address in suggestion.cars
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) { role = Role.Checkbox; selected = chosen }
                        .pressable(scale = 0.99f) { vm.toggleCar(d.address) }.heightIn(min = 56.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph(if (d.car) R.drawable.ic_car_fill else R.drawable.ic_bluetooth_line, tint = Ink.Secondary, size = 22.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(d.name, style = Type.Row, color = Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (chosen) Glyph(R.drawable.ic_check_line, tint = Ink.Accent, size = 22.dp)
                }
            }
        }
        if (devices.isNotEmpty() && devices.none { it.address in suggestion.cars }) {
            Text(stringResource(R.string.choose_your_car), style = Type.Caption, color = Ink.Accent, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
        }
    }
    Label(stringResource(R.string.android_auto))
    GlassPanel(Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
        Text(stringResource(R.string.unison_missing_in_car), style = Type.Row, color = Ink.Primary)
        Text(stringResource(R.string.unison_missing_in_car_detail), style = Type.Body, color = Ink.Secondary, modifier = Modifier.padding(top = 4.dp))
        listOf(R.string.unknown_sources_1, R.string.unknown_sources_2, R.string.unknown_sources_3, R.string.unknown_sources_4).forEachIndexed { i, step ->
            Text("${i + 1}. " + stringResource(step), style = Type.Body, color = Ink.Primary, modifier = Modifier.padding(top = 10.dp))
        }
        Spacer(Modifier.height(14.dp))
        // La fiche de l'app dans les réglages mène à ses propres réglages ; son écran à elle n'a pas d'adresse sûre.
        GlassButton(stringResource(R.string.open_android_auto_settings), {
            runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.fromParts("package", ANDROID_AUTO, null))) }
                .onFailure { vm.toast(tr(R.string.no_android_auto)) }
        }, Modifier.fillMaxWidth())
    }
    Label(stringResource(R.string.car_mode))
    Text(stringResource(R.string.car_mode_where), style = Type.Body, color = Ink.Secondary, modifier = Modifier.padding(horizontal = 4.dp))
}
