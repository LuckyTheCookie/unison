package fr.lulu.unison.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.lulu.unison.R
import fr.lulu.unison.friends.AddFriend
import fr.lulu.unison.friends.AddFriendUi
import fr.lulu.unison.friends.Affinity
import fr.lulu.unison.friends.Genres
import fr.lulu.unison.i18n.trn
import fr.lulu.unison.net.nearbyPermissions
import fr.lulu.unison.tap.TapState
import fr.lulu.unison.ui.AppViewModel
import fr.lulu.unison.ui.LocalBottomInset
import fr.lulu.unison.ui.LocalImmersive
import fr.lulu.unison.ui.LocalNav
import fr.lulu.unison.ui.LocalReduceMotion
import fr.lulu.unison.ui.components.Avatar
import fr.lulu.unison.ui.components.GlassButton
import fr.lulu.unison.ui.components.GlassPanel
import fr.lulu.unison.ui.components.Glyph
import fr.lulu.unison.ui.components.IconBtn
import fr.lulu.unison.ui.components.Page
import fr.lulu.unison.ui.components.PrimaryButton
import fr.lulu.unison.ui.components.ShapedIcon
import fr.lulu.unison.ui.components.TrackRow
import fr.lulu.unison.ui.tap.Caption
import fr.lulu.unison.ui.tap.SerifText
import fr.lulu.unison.ui.tap.TapHaptics
import fr.lulu.unison.ui.tap.TapStage
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Type
import fr.lulu.unison.ui.theme.expressive
import kotlinx.coroutines.delay

/** « Ajouter un ami » : l'explication la première fois, l'autorisation, puis le toc. */
@Composable
fun AddFriendScreen(vm: AppViewModel, simulated: Boolean = false) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val state by vm.friendsState.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(simulated || context.nearbyAllowed()) }
    LifecycleResumeEffect(Unit) {
        allowed = simulated || context.nearbyAllowed()
        onPauseOrDispose { }
    }
    // Rien ne part vers l'autre téléphone avant que l'explication ait été lue.
    if (state.explained && allowed) return Tapping(vm, simulated)
    Page(stringResource(R.string.friends_add), nav.back, Modifier.fillMaxSize().statusBarsPadding()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = LocalBottomInset.current + 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!state.explained) Explain(vm.friends::explained) else Permission { allowed = context.nearbyAllowed() }
        }
    }
}

@Composable
private fun Explain(onContinue: () -> Unit) {
    Hero(R.drawable.ic_group_fill, stringResource(R.string.tap_title), stringResource(R.string.tap_explain))
    GlassPanel(Modifier.fillMaxWidth(), padding = PaddingValues(18.dp)) {
        Point(R.drawable.ic_eye_line, stringResource(R.string.tap_explain_sees), stringResource(R.string.tap_explain_sees_detail))
        Spacer(Modifier.height(18.dp))
        Point(R.drawable.ic_eye_off_line, stringResource(R.string.tap_explain_hidden), stringResource(R.string.tap_explain_hidden_detail))
    }
    Text(stringResource(R.string.tap_explain_off), style = Type.Caption, color = Ink.Tertiary, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 16.dp))
    PrimaryButton(stringResource(R.string.tap_continue), onContinue, Modifier.fillMaxWidth())
}

@Composable
private fun Hero(icon: Int, title: String, detail: String) {
    if (expressive) ShapedIcon(icon, 128.dp)
    else Box(Modifier.padding(top = 12.dp).size(84.dp).clip(CircleShape).background(Ink.Fill), contentAlignment = Alignment.Center) { Glyph(icon, size = 38.dp) }
    Text(title, style = Type.Hero, color = Ink.Primary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 18.dp))
    Text(detail, style = Type.Body, color = Ink.Secondary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 22.dp))
}

@Composable
private fun Point(icon: Int, title: String, detail: String) = Row {
    Glyph(icon, tint = Ink.Primary, size = 24.dp)
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
        Text(title, style = Type.Title, color = Ink.Primary)
        Text(detail, style = Type.Body, color = Ink.Secondary)
    }
}

@Composable
private fun Permission(onAnswer: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    /** Refusée pour de bon : Android n'affiche plus sa demande, seul le chemin des réglages reste. */
    var blocked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        onAnswer()
        blocked = answers.filterValues { !it }.keys.any { activity?.shouldShowRequestPermissionRationale(it) == false }
    }
    Hero(R.drawable.ic_bluetooth_line, stringResource(R.string.tap_title), stringResource(R.string.tap_permission))
    if (blocked) PrimaryButton(stringResource(R.string.open_android_settings), {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.fromParts("package", context.packageName, null)))
    }, Modifier.fillMaxWidth())
    else PrimaryButton(stringResource(R.string.turn_on), { launcher.launch(nearbyPermissions) }, Modifier.fillMaxWidth())
}

@Composable
private fun Tapping(vm: AppViewModel, simulated: Boolean) {
    val nav = LocalNav.current
    val activity = LocalActivity.current
    val flow = remember { vm.addingFriend(simulated) }
    DisposableEffect(flow) { onDispose { if (activity?.isChangingConfigurations != true) vm.stopAdding() } }
    val ui by flow.ui.collectAsStateWithLifecycle()
    val result = ui.result.takeIf { ui.tap is TapState.Touched }
    if (!LocalReduceMotion.current) {
        val immersive = LocalImmersive.current
        DisposableEffect(Unit) { immersive.value = true; onDispose { immersive.value = false } }
        Box(Modifier.fillMaxSize()) {
            TapStage(ui, now = vm::tapNow, onDuck = vm::duck, approach = { Whisper(ui, flow::start) }) { shown ->
                Caption(shown.person.name, shown.affinity.percent)
                ResultText(vm, shown.person.name, shown.affinity, shown, grand = true)
                Spacer(Modifier.height(22.dp))
                AnswerButtons(vm, flow, ui, shown.person.name)
            }
            IconBtn(R.drawable.ic_left_line, stringResource(R.string.back), nav.back, Modifier.statusBarsPadding().padding(start = 12.dp, top = 6.dp), size = 44.dp, tint = Color.White, background = Color.Black.copy(alpha = 0.35f))
        }
        return
    }
    // « Réduire les animations » : la même chose, en simple fondu.
    val context = LocalContext.current
    LaunchedEffect(result != null) { if (result != null) TapHaptics(context).toc() }
    Page("", nav.back, Modifier.fillMaxSize().statusBarsPadding()) {
        Crossfade(result, label = "toc") { shown ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = LocalBottomInset.current + 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { if (shown != null) TapResult(vm, flow, ui, shown) else Approach(vm, ui, flow::start) }
        }
    }
}

/** Avant le toc : la pastille grossit à mesure que l'autre téléphone approche. */
@Composable
private fun Approach(vm: AppViewModel, ui: AddFriendUi, onRetry: () -> Unit) {
    val me by vm.profile.collectAsStateWithLifecycle()
    val near = ui.tap as? TapState.Near
    Spacer(Modifier.height(60.dp))
    Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) { Avatar(me?.name.orEmpty(), me?.color ?: 0, (96 + 100 * (near?.closeness ?: 0f)).dp) }
    Spacer(Modifier.height(40.dp))
    ApproachText(ui, onRetry)
}

@Composable
internal fun ApproachText(ui: AddFriendUi, onRetry: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    val failed = ui.tap as? TapState.Failed
    val near = ui.tap as? TapState.Near
    Text(
        stringResource(if (near == null) R.string.tap_searching else if (near.ready && near.closeness > READY) R.string.tap_now else R.string.tap_near),
        style = Type.Hero, color = Ink.Primary, textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    Text(
        when {
            // Relié : l'autre est déjà sur sa page, plus rien à lui dire.
            near != null -> ""
            failed == null -> stringResource(R.string.tap_searching_detail)
            failed.reason == TapState.Reason.LOST -> stringResource(R.string.tap_lost)
            else -> failed.message ?: stringResource(R.string.tap_bluetooth_failed)
        },
        style = Type.Body, color = Ink.Secondary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp),
    )
    if (failed != null) PrimaryButton(stringResource(R.string.try_again), onRetry, Modifier.padding(top = 20.dp))
}

/** Pendant l'animation, une phrase discrète en bas de l'écran : la bulle dit le reste. */
@Composable
private fun Whisper(ui: AddFriendUi, onRetry: () -> Unit) {
    if (ui.tap is TapState.Failed) return ApproachText(ui, onRetry)
    val near = ui.tap as? TapState.Near
    // Personne au bout d'un moment : l'autre n'a peut-être pas ouvert la page.
    var alone by remember { mutableStateOf(false) }
    LaunchedEffect(near == null) { alone = false; if (near == null) { delay(ALONE_MS); alone = true } }
    val line = if (near == null) R.string.tap_searching else if (near.ready && near.closeness > READY) R.string.tap_now else R.string.tap_near
    AnimatedContent(line, transitionSpec = { fadeIn(tween(450, 300)) togetherWith fadeOut(tween(280)) }, label = "phrase") {
        SerifText(stringResource(it), 27, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, color = Color.White.copy(alpha = 0.72f))
    }
    val hint by animateFloatAsState(if (alone) 0.5f else 0f, tween(900), label = "aide")
    Text(
        stringResource(R.string.tap_searching_detail), Modifier.padding(top = 10.dp).graphicsLayer { alpha = hint }.then(if (alone) Modifier else Modifier.clearAndSetSemantics { }),
        style = Type.Caption, color = Color.White, textAlign = TextAlign.Center, minLines = 2,
    )
}

/** Après le toc : le score, la phrase, et le choix d'ajouter ou non. */
@Composable
internal fun TapResult(vm: AppViewModel, flow: AddFriend, ui: AddFriendUi, result: AddFriendUi.Result) {
    val person = result.person
    val affinity = result.affinity
    Avatar(person.name, person.color, 96.dp, Modifier.padding(top = 24.dp))
    Text(person.name, style = Type.Hero, color = Ink.Primary, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
    affinity.percent?.let { Text(stringResource(R.string.tap_percent, it.toString()), style = Type.Section, color = Ink.Accent, modifier = Modifier.padding(top = 6.dp)) }
    ResultText(vm, person.name, affinity, result)
    Spacer(Modifier.height(24.dp))
    AnswerButtons(vm, flow, ui, person.name)
}

@Composable
internal fun ResultText(vm: AppViewModel, name: String, affinity: Affinity, result: AddFriendUi.Result, grand: Boolean = false) {
    if (grand && affinity.percent != null) SerifText(sentence(affinity), 34, Modifier.padding(top = 16.dp))
    else Text(sentence(affinity), style = Type.Title, color = Ink.Primary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
    if (affinity.songs > 0) Text(trn(R.plurals.tap_songs, affinity.songs), style = Type.Body, color = Ink.Secondary, modifier = Modifier.padding(top = 4.dp))
    if (affinity.headline == Affinity.Headline.Discover && result.suggestions.isNotEmpty()) {
        Text(stringResource(R.string.tap_discover_detail, name), style = Type.Label, color = Ink.Secondary, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
        GlassPanel(Modifier.fillMaxWidth()) { result.suggestions.forEachIndexed { i, t -> TrackRow(t, { vm.play(result.suggestions, i) }) } }
    }
}

@Composable
private fun sentence(a: Affinity): String = when (val h = a.headline) {
    is Affinity.Headline.Fans -> stringResource(R.string.tap_fans, h.artist)
    is Affinity.Headline.Genre -> stringResource(R.string.tap_genre, Genres.label(h.genre))
    is Affinity.Headline.Meet -> stringResource(R.string.tap_meet, h.artist)
    Affinity.Headline.Discover -> stringResource(R.string.tap_discover)
    Affinity.Headline.Unknown -> stringResource(R.string.tap_not_enough)
}

@Composable
internal fun AnswerButtons(vm: AppViewModel, flow: AddFriend, ui: AddFriendUi, name: String) {
    val nav = LocalNav.current
    val session by vm.account.session.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (ui.answer) {
            AddFriendUi.Answer.None -> {
                PrimaryButton(stringResource(R.string.tap_add, name), flow::accept, Modifier.fillMaxWidth(), icon = R.drawable.ic_user_add_line)
                GlassButton(stringResource(R.string.tap_not_now), { flow.decline(); nav.back() }, Modifier.fillMaxWidth())
            }
            AddFriendUi.Answer.Declined -> Unit
            AddFriendUi.Answer.Waiting -> {
                Text(stringResource(R.string.tap_waiting, name), style = Type.Title, color = Ink.Primary, textAlign = TextAlign.Center)
                GlassButton(stringResource(R.string.tap_done), nav.back, Modifier.fillMaxWidth())
            }
            AddFriendUi.Answer.Refused -> {
                Text(stringResource(R.string.tap_they_declined, name), style = Type.Title, color = Ink.Primary, textAlign = TextAlign.Center)
                GlassButton(stringResource(R.string.tap_done), nav.back, Modifier.fillMaxWidth())
            }
            AddFriendUi.Answer.Friends -> {
                Text(stringResource(R.string.tap_friends, name), style = Type.Title, color = Ink.Primary, textAlign = TextAlign.Center)
                val id = ui.friendId
                when {
                    id != null -> PrimaryButton(stringResource(R.string.tap_open_friend, name), { nav.back(); nav.friend(id) }, Modifier.fillMaxWidth())
                    session == null -> {
                        Text(stringResource(R.string.tap_need_account, name), style = Type.Body, color = Ink.Secondary, textAlign = TextAlign.Center)
                        PrimaryButton(stringResource(R.string.sign_in), { nav.back(); nav.settingsPage(SettingsPage.Unison.route) }, Modifier.fillMaxWidth())
                    }
                    else -> Text(stringResource(R.string.tap_later), style = Type.Body, color = Ink.Secondary, textAlign = TextAlign.Center)
                }
                GlassButton(stringResource(R.string.tap_done), nav.back, Modifier.fillMaxWidth())
            }
        }
    }
}

/** Assez près pour cogner. */
private const val READY = 0.6f
private const val ALONE_MS = 6_000L
