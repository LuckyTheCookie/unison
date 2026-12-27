package fr.lulu.unison.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.lulu.unison.R
import fr.lulu.unison.data.AvatarColors
import fr.lulu.unison.i18n.trn
import fr.lulu.unison.net.NearbyPerson
import fr.lulu.unison.session.JoinRequest
import fr.lulu.unison.ui.AppViewModel
import fr.lulu.unison.ui.NearbyUi
import fr.lulu.unison.ui.components.Avatar
import fr.lulu.unison.ui.components.GlassButton
import fr.lulu.unison.ui.components.Glyph
import fr.lulu.unison.ui.components.PrimaryButton
import fr.lulu.unison.ui.components.pressable
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Radius
import fr.lulu.unison.ui.theme.Type

/** Ce que Nearby demande pour chercher autour de soi ou se connecter sans Wi-Fi. */
val nearbyPermissions = arrayOf(
    Manifest.permission.BLUETOOTH_SCAN,
    Manifest.permission.BLUETOOTH_ADVERTISE,
    Manifest.permission.BLUETOOTH_CONNECT,
    Manifest.permission.NEARBY_WIFI_DEVICES,
)

private fun Context.nearbyAllowed() =
    nearbyPermissions.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }

/** Violet très sombre, celui du fond des bulles. */
private val Night = Color(0xFF241447)

/** La couleur d'une personne, tirée de son nom : l'annonce de son téléphone ne la donne pas. */
private fun colorOf(name: String) = AvatarColors[Math.floorMod(name.hashCode(), AvatarColors.size)]

/**
 * Les personnes à proximité qui ont ouvert leur file, cherchées tant que cette page est à l'écran. L'autorisation se
 * demande par un bouton, jamais à l'ouverture.
 */
@Composable
fun NearbyPanel(vm: AppViewModel) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var allowed by remember { mutableStateOf(context.nearbyAllowed()) }
    /** Refusée pour de bon : Android n'affiche plus sa demande, seul le chemin des réglages reste. */
    var blocked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        allowed = context.nearbyAllowed()
        blocked = !allowed && answers.filterValues { !it }.keys.any { activity?.shouldShowRequestPermissionRationale(it) == false }
    }
    LifecycleResumeEffect(allowed) {
        allowed = context.nearbyAllowed()
        if (allowed) vm.searchNearby(true)
        onPauseOrDispose { vm.searchNearby(false) }
    }
    if (!allowed) {
        Column(Modifier.fillMaxWidth().clip(Radius.Panel).background(Night).padding(22.dp)) {
            Glyph(R.drawable.ic_bluetooth_line, tint = Ink.Accent, size = 28.dp)
            Text(stringResource(R.string.see_whos_nearby), style = Type.Heading, color = Ink.Primary, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
            Text(stringResource(R.string.see_whos_nearby_detail), style = Type.Body, color = Ink.Secondary)
            Spacer(Modifier.height(16.dp))
            if (blocked) PrimaryButton(stringResource(R.string.open_android_settings), {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.fromParts("package", context.packageName, null)))
            }, Modifier.fillMaxWidth())
            else PrimaryButton(stringResource(R.string.turn_on), { launcher.launch(nearbyPermissions) }, Modifier.fillMaxWidth())
        }
        return
    }
    val nearby by vm.nearby.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val people = (nearby as? NearbyUi.Searching)?.people.orEmpty()
    Bubbles(profile?.name.orEmpty(), profile?.color ?: AvatarColors[5], people, vm::askToJoin)
    val failed = nearby as? NearbyUi.Failed
    Text(
        when {
            failed != null -> stringResource(R.string.nearby_search_failed)
            people.isEmpty() -> stringResource(R.string.nobody_yet)
            else -> trn(R.plurals.n_people_nearby, people.size)
        },
        style = Type.Heading, color = Ink.Primary, modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 4.dp),
    )
    Text(
        failed?.message ?: stringResource(if (people.isEmpty()) R.string.nobody_yet_detail else R.string.tap_someone_to_join),
        style = Type.Body, color = Ink.Secondary, modifier = Modifier.padding(horizontal = 4.dp),
    )
    if (failed != null) GlassButton(stringResource(R.string.try_again), { vm.searchNearby(true) }, Modifier.fillMaxWidth().padding(top = 12.dp))
}

/** Où se posent les bulles autour de soi. Nearby ne donne ni direction ni distance : ces places ne veulent rien dire. */
private val seats = listOf(
    BiasAlignment(-0.86f, -0.78f), BiasAlignment(0.86f, 0.66f), BiasAlignment(0.86f, -0.72f),
    BiasAlignment(-0.86f, 0.72f), BiasAlignment(0f, -0.98f), BiasAlignment(0f, 0.98f),
)

@Composable
internal fun Bubbles(me: String, color: Int, people: List<NearbyPerson>, onPick: (NearbyPerson) -> Unit) {
    val pulse by rememberInfiniteTransition(label = "nearby").animateFloat(0f, 1f, infiniteRepeatable(tween(3_200, easing = LinearEasing), RepeatMode.Restart), label = "p")
    // Chacun garde sa place tant qu'il est là, même si quelqu'un d'autre s'en va.
    val places = remember { HashMap<String, Int>() }
    places.keys.retainAll(people.map { it.sessionId }.toSet())
    val shown = people.mapNotNull { p ->
        val seat = places[p.sessionId] ?: seats.indices.firstOrNull { it !in places.values }?.also { places[p.sessionId] = it }
        seat?.let { p to seats[it] }
    }
    Box(Modifier.fillMaxWidth().height(330.dp).clip(Radius.Panel).background(Night)) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Ink.Primary.copy(alpha = 0.05f), size.minDimension * 0.62f)
            drawCircle(Ink.Primary.copy(alpha = 0.07f), size.minDimension * 0.36f)
            drawCircle(Ink.Primary.copy(alpha = 0.10f * (1 - pulse)), size.minDimension * (0.12f + 0.5f * pulse))
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(me, color, size = 54.dp)
            Text(stringResource(R.string.nearby_you), style = Type.Caption, color = Ink.Secondary, modifier = Modifier.padding(top = 4.dp))
        }
        shown.forEach { (p, seat) ->
            androidx.compose.runtime.key(p.sessionId) {
                val seen = remember { MutableTransitionState(false).apply { targetState = true } }
                AnimatedVisibility(seen, Modifier.align(seat).padding(12.dp), enter = scaleIn() + fadeIn()) {
                    Column(Modifier.width(104.dp).pressable(scale = 0.92f) { onPick(p) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        PersonBubble(p, 60.dp, Modifier.border(3.dp, Color.White, CircleShape))
                        Text(p.name, style = Type.Label, color = Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        Text(stringResource(if (p.inCar) R.string.nearby_in_car else R.string.nearby_open_queue), style = Type.Caption, color = Ink.Secondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonBubble(p: NearbyPerson, size: Dp, modifier: Modifier = Modifier) {
    if (!p.inCar) return Avatar(p.name, colorOf(p.name), size, modifier)
    Box(modifier.size(size).clip(CircleShape).background(Ink.Accent), contentAlignment = Alignment.Center) {
        Glyph(R.drawable.ic_car_fill, tint = Color.Black, size = size * 0.5f)
    }
}

/** En attendant la réponse de [person]. */
@Composable
fun WaitingForHost(person: NearbyPerson, onScan: () -> Unit, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(148.dp).clip(CircleShape).background(Ink.Fill), contentAlignment = Alignment.Center) { PersonBubble(person, 100.dp) }
        Text(stringResource(R.string.waiting_for_person, person.name), style = Type.Section, color = Ink.Primary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 24.dp, bottom = 6.dp))
        Text(stringResource(R.string.waiting_for_person_detail), style = Type.Body, color = Ink.Secondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(40.dp))
        GlassButton(stringResource(if (person.inCar) R.string.scan_the_cars_qr else R.string.scan_a_qr_code), { onCancel(); onScan() }, Modifier.fillMaxWidth(), icon = R.drawable.ic_scan_line)
        Spacer(Modifier.height(10.dp))
        GlassButton(stringResource(R.string.cancel), onCancel, Modifier.fillMaxWidth())
    }
}

/** Quelqu'un à proximité demande à entrer. Ne pas répondre tout de suite est permis : la demande s'efface seule. */
@Composable
fun JoinRequestDialog(request: JoinRequest, inCar: Boolean, onAnswer: (accept: Boolean, always: Boolean) -> Unit) {
    var always by remember(request.id) { mutableStateOf(false) }
    DialogCard(onDismiss = { onAnswer(false, false) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(request.name, request.color, size = 46.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(if (inCar) R.string.wants_to_get_in else R.string.wants_to_listen_with_you, request.name), style = Type.Title, color = Ink.Primary)
                Text(stringResource(if (inCar) R.string.join_request_car_detail else R.string.join_request_detail), style = Type.Body, color = Ink.Secondary)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).pressable(scale = 0.99f) { always = !always }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(24.dp).clip(Radius.Control).background(if (always) Ink.Accent else Color.Transparent).border(1.5.dp, if (always) Ink.Accent else Ink.Tertiary, Radius.Control),
                contentAlignment = Alignment.Center,
            ) { if (always) Glyph(R.drawable.ic_check_line, tint = Color.Black, size = 16.dp) }
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.let_in_directly_next_time, request.name), style = Type.Body, color = Ink.Secondary)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(stringResource(R.string.accept), { onAnswer(true, always) }, Modifier.fillMaxWidth())
            GlassButton(stringResource(R.string.decline), { onAnswer(false, false) }, Modifier.fillMaxWidth())
        }
    }
}
