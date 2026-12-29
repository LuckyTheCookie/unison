package fr.lulu.unison.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.lulu.unison.R
import fr.lulu.unison.ui.components.Glyph
import fr.lulu.unison.ui.components.MorphingShape
import fr.lulu.unison.ui.components.pressable
import fr.lulu.unison.ui.components.rememberSpin
import fr.lulu.unison.ui.theme.AppFont
import fr.lulu.unison.ui.theme.CoverSeed
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Radius
import fr.lulu.unison.ui.theme.Skin
import fr.lulu.unison.ui.theme.Symbols
import fr.lulu.unison.ui.theme.Type
import fr.lulu.unison.ui.theme.UNISON_SEED
import fr.lulu.unison.ui.theme.expressiveSkin
import kotlin.math.PI
import kotlin.math.sin

/** Le thème de l'app : Unison ou Material, chacun montré par son lecteur. */
@Composable
internal fun ThemeChoice(material3: Boolean, onPick: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.widthIn(max = 360.dp).fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        PreviewOption(stringResource(R.string.theme_unison), !material3, Modifier.weight(1f), { onPick(false) }) { ClassicPreview(full = true, it, named = true) }
        PreviewOption(stringResource(R.string.theme_material), material3, Modifier.weight(1f), { onPick(true) }) { MaterialPreview(full = false, it, named = true) }
    }
}

/** Le titre d'exemple, dans la police de l'habillage montré ; sa taille suit l'aperçu, pas le réglage du téléphone. */
@Composable
internal fun PreviewTitle(skin: Skin, w: Dp, title: Float, artist: Float) {
    val density = LocalDensity.current
    fun TextStyle.sized(part: Float) = with(density) { copy(fontSize = (w * part).toSp(), lineHeight = (w * part * 1.2f).toSp()) }
    Column(Modifier.clearAndSetSemantics {}) {
        Text("petal", style = skin.type.playerTitle.sized(title), color = skin.ink.primary, maxLines = 1)
        Text("Ariana Grande", style = skin.type.playerArtist.sized(artist), color = skin.ink.secondary, maxLines = 1)
    }
}

/** Le lecteur Material 3 en petit, aux couleurs de la pochette d'exemple. */
@Composable
internal fun MaterialPreview(full: Boolean, modifier: Modifier, named: Boolean = false) {
    val context = LocalContext.current
    val seed by produceState(UNISON_SEED) { value = CoverSeed.load(context, PREVIEW_COVER) }
    val skin = remember(seed) { expressiveSkin(seed) }
    val c = skin.scheme
    BoxWithConstraints(modifier.background(c.surface).clipToBounds()) {
        val w = maxWidth
        val h = maxHeight
        if (full) Box(Modifier.fillMaxSize().previewFade()) { PreviewCover(Modifier.fillMaxWidth().height(w * PREVIEW_RATIO)) }
        else {
            Box(Modifier.offset(x = -w * 0.08f, y = h * 0.05f).requiredSizeAt(w * 0.96f).clip(MaterialShapes.VerySunny.toShape()).background(c.primaryContainer))
            Box(Modifier.offset(x = w * 0.68f, y = h * 0.05f).requiredSizeAt(w * 0.38f).clip(MaterialShapes.SoftBurst.toShape()).background(c.tertiaryContainer))
            PreviewCover(Modifier.offset(x = w * 0.09f, y = h * 0.105f).size(w * 0.8f).clip(MaterialShapes.Cookie9Sided.toShape()))
        }
        PreviewBar(w * 0.12f, 2.dp, c.onSurface.copy(alpha = 0.6f), Modifier.align(Alignment.TopCenter).offset(y = h * 0.035f))
        Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = w * 0.06f).padding(bottom = h * 0.035f)) {
            if (named) PreviewTitle(skin, w, title = 0.15f, artist = 0.075f)
            else {
                PreviewBar(w * 0.5f, w * 0.07f, c.onSurface)
                PreviewBar(w * 0.28f, w * 0.035f, c.onSurfaceVariant, Modifier.padding(top = w * 0.03f))
            }
            Wave(c.primary, c.surfaceContainerHighest, Modifier.padding(top = w * 0.045f).fillMaxWidth().height(w * 0.06f))
            Row(Modifier.fillMaxWidth().padding(top = w * 0.045f), Arrangement.spacedBy(w * 0.015f)) {
                val round = RoundedCornerShape(50)
                Key(R.drawable.ic_shuffle_line, c.tertiary, c.onTertiary, RoundedCornerShape(w * 0.04f), w, 0.72f)
                Key(R.drawable.ic_prev_fill, c.secondaryContainer, c.onSecondaryContainer, round, w, 1f)
                Key(R.drawable.ic_pause_fill, c.primary, c.onPrimary, RoundedCornerShape(w * 0.07f), w, 1.6f, icon = 0.13f)
                Key(R.drawable.ic_next_fill, c.secondaryContainer, c.onSecondaryContainer, round, w, 1f)
                Key(R.drawable.ic_repeat_line, c.surfaceContainerHigh, c.onSurfaceVariant, round, w, 0.72f)
            }
            Row(Modifier.fillMaxWidth().padding(top = w * 0.045f).clip(round50), Arrangement.spacedBy(w * 0.008f)) {
                for (icon in listOf(R.drawable.ic_lyrics_line, R.drawable.ic_group_line, R.drawable.ic_headphone_line, R.drawable.ic_queue_line)) {
                    Box(Modifier.weight(1f).height(w * 0.15f).background(c.surfaceContainerHigh), contentAlignment = Alignment.Center) { PlainIcon(Symbols.bold(icon), w * 0.075f, c.onSurfaceVariant) }
                }
            }
        }
    }
}

private val round50 = RoundedCornerShape(50)

/** Le décor déborde de l'aperçu : il garde sa taille au lieu d'être ramené à celle du cadre. */
private fun Modifier.requiredSizeAt(size: Dp) = this.size(size).requiredSize(size)

@Composable
private fun androidx.compose.foundation.layout.RowScope.Key(@DrawableRes res: Int, color: Color, on: Color, shape: RoundedCornerShape, w: Dp, weight: Float, icon: Float = 0.08f) =
    Box(Modifier.weight(weight).height(w * 0.22f).clip(shape).background(color), contentAlignment = Alignment.Center) { PlainIcon(Symbols.bold(res), w * icon, on) }

/** Une icône telle quelle, sans passer par l'habillage actif : l'aperçu montre l'autre. */
@Composable
internal fun PlainIcon(@DrawableRes res: Int, size: Dp, tint: Color) = Icon(painterResource(res), contentDescription = null, tint = tint, modifier = Modifier.size(size))

@Composable
private fun Wave(color: Color, track: Color, modifier: Modifier) = Canvas(modifier) {
    val mid = size.height / 2
    val stroke = size.height * 0.26f
    val end = size.width * 0.45f
    val path = Path().apply {
        moveTo(stroke / 2, mid)
        var x = stroke / 2
        while (x < end) { x += 2f; lineTo(x, mid + sin(x / size.width * 11 * PI).toFloat() * size.height * 0.3f) }
    }
    drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round))
    drawLine(track, androidx.compose.ui.geometry.Offset(end + stroke * 3.4f, mid), androidx.compose.ui.geometry.Offset(size.width - stroke / 2, mid), stroke, StrokeCap.Round)
    drawLine(color, androidx.compose.ui.geometry.Offset(end + stroke * 1.4f, 0f), androidx.compose.ui.geometry.Offset(end + stroke * 1.4f, size.height), stroke * 0.8f, StrokeCap.Round)
}

/** Police de toute l'app : chaque nom est écrit dans la sienne. */
@Composable
internal fun FontChoice(font: AppFont, onPick: (AppFont) -> Unit) {
    Column(Modifier.selectableGroup()) {
        AppFont.entries.forEach { f ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics(mergeDescendants = true) { role = Role.RadioButton; selected = f == font }
                    .pressable(scale = 0.99f) { onPick(f) }.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(f.label), style = f.family?.let { Type.Title.copy(fontFamily = it) } ?: Type.Title, color = Ink.Primary)
                    if (f == AppFont.THEME) Text(
                        stringResource(if (Skin.current.expressive) R.string.font_theme_material else R.string.font_theme_unison), style = Type.Caption, color = Ink.Tertiary,
                    )
                }
                if (f == font) Glyph(R.drawable.ic_check_line, tint = Ink.Accent, size = 20.dp)
            }
        }
    }
}

private val IconSamples = listOf(R.drawable.ic_heart_line, R.drawable.ic_search_line, R.drawable.ic_library_line, R.drawable.ic_settings_line)

/** Icônes fines ou grasses, montrées côte à côte. */
@Composable
internal fun IconChoice(bold: Boolean, onPick: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconOption(stringResource(R.string.icons_simple), !bold, { it }, Modifier.weight(1f)) { onPick(false) }
        IconOption(stringResource(R.string.icons_bold), bold, Symbols::bold, Modifier.weight(1f)) { onPick(true) }
    }
}

@Composable
private fun IconOption(label: String, on: Boolean, icon: (Int) -> Int, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.semantics(mergeDescendants = true) { role = Role.RadioButton; selected = on }.pressable(scale = 0.97f, onClick = onClick)
            .border(if (on) 2.5.dp else 1.dp, if (on) Ink.Accent else Ink.FillStrong, Radius.Art).padding(vertical = 16.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) { IconSamples.forEach { PlainIcon(icon(it), 24.dp, Ink.Primary) } }
        Text(label, style = Type.Row, color = if (on) Ink.Primary else Ink.Secondary, modifier = Modifier.padding(top = 12.dp))
    }
}

/** Fond de la présentation en Material 3 : deux grandes formes discrètes, au lieu de l'aurore d'Unison. */
@Composable
internal fun ExpressiveBackdrop() {
    val spin = rememberSpin(running = true, periodMs = 90_000)
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val w = maxWidth
        val color = MaterialTheme.colorScheme.surfaceContainerHigh
        MorphingShape(MaterialShapes.SoftBurst, { color }, Modifier.align(Alignment.TopEnd).offset(x = w * 0.35f, y = -w * 0.3f).size(w * 0.95f)) { spin.value }
        MorphingShape(MaterialShapes.Cookie9Sided, { color }, Modifier.align(Alignment.BottomStart).offset(x = -w * 0.4f, y = w * 0.3f).size(w * 0.95f)) { -spin.value }
    }
}
