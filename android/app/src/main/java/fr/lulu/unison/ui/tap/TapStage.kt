package fr.lulu.unison.ui.tap

import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.icu.text.NumberFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import fr.lulu.unison.R
import fr.lulu.unison.friends.AddFriendUi
import fr.lulu.unison.tap.TapState
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

internal val Serif = FontFamily(Font(R.font.instrument_serif_italic, style = FontStyle.Italic))
private val Rose = Color(0xFFFF5F9A)
private val Blue = Color(0xFF6F9BFF)

/**
 * « Le mélange », en plein écran : dans le noir, une bulle que l'autre téléphone attire vers le haut. Elle éclate au toc, l'onde
 * découvre ses pochettes, puis le compteur s'emballe. Les deux téléphones partent du même instant, celui du choc.
 */
@Composable
internal fun TapStage(
    ui: AddFriendUi,
    now: () -> Long,
    onDuck: (Boolean) -> Unit,
    approach: @Composable () -> Unit,
    /** Sous le pourcentage : le nom, la phrase et le choix. */
    result: @Composable (AddFriendUi.Result) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val latest by rememberUpdatedState(ui)
    val sound = remember { TapSound(context) }
    val haptics = remember { TapHaptics(context) }
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false; sound.quiet(); sound.release(); haptics.stop(); onDuck(false) }
    }
    val t = remember { mutableFloatStateOf(TapTimeline.approach(0f)) }
    val time = remember { mutableFloatStateOf(0f) }
    /** Vrai quand le texte peut arriver. */
    var told by remember { mutableStateOf(false) }
    /** Le dessin se fait en plus petit, puis s'agrandit : de plus en plus petit si le téléphone ne suit pas. */
    var shrink by remember { mutableFloatStateOf(SHRINKS.first()) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        val show = TapShow(sound, haptics, now)
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                var last = withFrameNanos { it }
                var spent = 0L
                var frames = 0
                while (true) {
                    // Une fois tout posé, le fond respire à 30 images par seconde.
                    if (t.floatValue > TapTimeline.SETTLED) { delay(24); frames = 0; spent = 0 }
                    val frame = withFrameNanos { it }
                    val step = frame - last
                    last = frame
                    time.floatValue += step / 1e9f
                    val state = latest
                    onDuck(show.busy(state))
                    t.floatValue = show.advance(state, step / 1e9f)
                    if (show.told != told) told = show.told
                    if (step < 200_000_000) { spent += step; frames++ }
                    if (frames == 40) {
                        if (spent / frames > SLOW_NS) SHRINKS.firstOrNull { it > shrink }?.let { shrink = it }
                        spent = 0; frames = 0
                    }
                }
            } finally {
                sound.quiet()
                onDuck(false)
            }
        }
    }

    val sheet by produceState<BitmapShader?>(null, ui.mine, ui.covers, ui.rose) {
        // Des dégradés d'abord : l'écran ne reste pas noir le temps des pochettes.
        if (value == null) value = TapCovers.sheet(context, emptyList(), emptyList(), ui.rose)
        if (ui.mine.isNotEmpty() || ui.covers.isNotEmpty()) value = TapCovers.sheet(context, ui.mine, ui.covers, ui.rose)
    }
    val percent = ui.result?.affinity?.percent
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        // Un téléphone debout remplit la largeur ; couché ou sur tablette, tout tient dans la hauteur.
        val unit = if (maxWidth < maxHeight * 0.62f) maxWidth else maxHeight * 0.5f
        val met = animateFloatAsState(if (ui.tap is TapState.Near || ui.tap is TapState.Touched) 1f else 0f, tween(1100), label = "rencontre")
        sheet?.let { Mix(it, ui.rose, met, shrink, unit.value * LocalDensity.current.density, t, time, ui.result != null, percent) }
        if (percent != null) Counter(unit.value * LocalDensity.current.density, percent, t, time) { scroll.value.toFloat() }
        AnimatedVisibility(ui.tap !is TapState.Touched, enter = fadeIn(tween(300)), exit = ExitTransition.None) {
            Column(
                Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 40.dp).padding(bottom = maxHeight * 0.07f),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom,
            ) { approach() }
        }
        AnimatedVisibility(told && ui.result != null, enter = fadeIn(tween(450)), exit = fadeOut(tween(150))) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(unit * (if (percent != null) 1.03f else 0.62f)))
                Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { ui.result?.let { result(it) } }
            }
        }
    }
}

/** Le déroulé : où en est l'animation, et les sons et vibrations qui tombent à cet instant. */
private class TapShow(private val sound: TapSound, private val haptics: TapHaptics, private val now: () -> Long) {
    var told = false
        private set
    private var near = 0f
    private var touched = 0L
    /** Attente des goûts de l'autre, une fois l'onde passée. */
    private var late = 0f
    private var counting = false
    private var shown = 0

    /** La musique se tait un peu de l'approche à la fin du compteur. */
    fun busy(ui: AddFriendUi) = (ui.tap as? TapState.Near)?.ready == true || (touched != 0L && !told)

    fun advance(ui: AddFriendUi, step: Float): Float {
        val at = now()
        if (ui.tap !is TapState.Touched || ui.touchedAt == 0L) {
            touched = 0; late = 0f; counting = false; shown = 0; told = false
            val target = (ui.tap as? TapState.Near)?.let { if (it.ready) 0.25f + 0.75f * it.closeness else 0.5f * it.closeness } ?: 0f
            near += (target - near) * (1 - exp(-step * 5))
            sound.approach(near)
            haptics.approach(near, at)
            return TapTimeline.approach(near)
        }
        val raw = (at - ui.touchedAt) / 1000f
        if (touched != ui.touchedAt) {
            touched = ui.touchedAt
            // Écran recréé en cours de route : on reprend où on en est, sans rejouer le toc.
            if (raw < 0.8f) { sound.toc(); haptics.toc() } else { sound.hush(); counting = true }
        }
        val result = ui.result
        if (result == null) { late = (raw - TapTimeline.HOLD).coerceAtLeast(0f); return raw - late }
        val t = raw - late
        val percent = result.affinity.percent
        told = t >= if (percent == null) TapTimeline.NO_COUNT else TapTimeline.TEXT
        if (percent == null) return t
        if (!counting && t >= TapTimeline.HOLD) { counting = true; sound.count(percent) }
        val count = TapTimeline.count(t, percent)
        if (count != shown) {
            if (t >= TapTimeline.COUNT_TO) { if (t < TapTimeline.TEXT) haptics.landed() } else haptics.count(TapTimeline.progress(t), at)
            shown = count
        }
        return t
    }
}

@Composable
private fun Mix(
    sheet: BitmapShader, rose: Boolean, met: State<Float>, shrink: Float, unit: Float,
    t: FloatState, time: FloatState, known: Boolean, percent: Int?,
) {
    val shader = remember { RuntimeShader(TAP_AGSL) }
    val brush = remember(shader) { ShaderBrush(shader) }
    val drops = remember { TapDrops() }
    val side = if (rose) 0f else 1f
    Canvas(
        Modifier.fillMaxSize(1f / shrink).graphicsLayer {
            compositingStrategy = CompositingStrategy.Offscreen
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = shrink; scaleY = shrink
        },
    ) {
        val at = t.floatValue
        drops.update(at, time.floatValue, side, size.height * shrink / unit)
        shader.setInputShader("uArt", sheet)
        shader.setFloatUniform("uWidth", size.width)
        shader.setFloatUniform("uUnit", unit / shrink)
        shader.setFloatUniform("T", at)
        shader.setFloatUniform("uTime", time.floatValue)
        shader.setFloatUniform("sd", side)
        shader.setFloatUniform("K", drops.melt)
        shader.setFloatUniform("film", drops.film)
        shader.setFloatUniform("met", met.value)
        shader.setFloatUniform("sp", drops.at)
        shader.setFloatUniform("uN", if (percent == null) 0f else TapTimeline.progress(at))
        shader.setFloatUniform("uL", if (known && percent == null) TapTimeline.COUNT_FROM else TapTimeline.COUNT_TO)
        drawRect(brush)
    }
}

/** Le pourcentage, en deux copies rose et bleue qui se rejoignent en blanc quand il s'arrête. */
@Composable
private fun Counter(unit: Float, percent: Int, t: FloatState, time: FloatState, scrolled: () -> Float) {
    val measurer = rememberTextMeasurer(cacheSize = 48)
    val locale = LocalConfiguration.current.locales[0]
    val format = remember(locale) { NumberFormat.getPercentInstance(locale) }
    val size = with(LocalDensity.current) { (unit * 0.31f).toSp() }
    val style = remember(size) { TextStyle(fontFamily = Serif, fontStyle = FontStyle.Italic, fontSize = size, color = Color.White) }
    Canvas(Modifier.fillMaxSize()) {
        val at = t.floatValue
        val seen = ((at - 2f) / 0.35f).coerceIn(0f, 1f)
        if (seen <= 0f) return@Canvas
        val n = TapTimeline.progress(at)
        val after = at - TapTimeline.COUNT_TO
        val gap = if (after < 0) 0.009f * (1 - n) + 0.007f + 0.004f * n * sin(time.floatValue * 47) else 0.03f * exp(-after * 7) * cos(after * 26)
        val zoom = (0.66f + 0.34f * n) * if (after < 0) 1f else 1 + 0.17f * exp(-after * 5)
        val text = format.format(TapTimeline.count(at, percent) / 100.0)
        val centre = Offset(this.size.width / 2, unit * 0.875f - scrolled())
        scale(zoom, centre) { digits(measurer, style, text, centre, gap * unit, seen, if (after < 0) 0.92f else 1f) }
    }
}

/** Chaque chiffre a la même largeur : le nombre ne tremble pas en défilant. */
private fun DrawScope.digits(measurer: TextMeasurer, style: TextStyle, text: String, centre: Offset, gap: Float, alpha: Float, white: Float) {
    val cell = measurer.measure("0", style).size.width * 1.02f
    val parts = text.map { c -> measurer.measure(c.toString(), style).let { it to if (c.isDigit()) cell else it.size.width.toFloat() } }
    var x = centre.x - parts.sumOf { it.second.toDouble() }.toFloat() / 2
    for ((layout, width) in parts) {
        val at = Offset(x + (width - layout.size.width) / 2, centre.y - layout.size.height / 2f)
        if (abs(gap) > 0.5f) {
            drawText(layout, Rose, at + Offset(gap, 0f), alpha = alpha * 0.9f, blendMode = BlendMode.Screen)
            drawText(layout, Blue, at - Offset(gap, 0f), alpha = alpha * 0.9f, blendMode = BlendMode.Screen)
        }
        drawText(layout, Color.White, at, alpha = alpha * white)
        x += width
    }
}

/** Le nom ou une phrase, dans la grande écriture de l'animation. */
@Composable
internal fun SerifText(text: String, size: Int, modifier: Modifier = Modifier, lines: Int = 3, color: Color = Color.White) = Text(
    text, modifier, color = color, fontFamily = Serif, fontStyle = FontStyle.Italic, fontSize = size.sp, lineHeight = (size * 1.08f).sp,
    textAlign = TextAlign.Center, maxLines = lines, overflow = TextOverflow.Ellipsis, style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
)

/** « en commun avec Léa », ou le nom en grand s'il n'y a pas de score. Un lecteur d'écran lit aussi le pourcentage dessiné au-dessus. */
@Composable
internal fun Caption(name: String, percent: Int?) {
    val spoken = if (percent != null) stringResource(R.string.tap_percent, percent.toString()) + ", " + name else name
    val said = Modifier.semantics { contentDescription = spoken; liveRegion = LiveRegionMode.Polite }
    if (percent == null) SerifText(name, 64, said, lines = 2)
    else Text(
        stringResource(R.string.tap_in_common, name), said,
        color = Color.White.copy(alpha = 0.8f), fontSize = 17.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}

private val SHRINKS = listOf(2f, 3f, 4f, 6f)
/** Au-delà de 19 ms par image, l'animation accroche. */
private const val SLOW_NS = 19_000_000L
