package fr.lulu.unison.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import fr.lulu.unison.R
import fr.lulu.unison.ui.components.pressable
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Skin
import fr.lulu.unison.ui.theme.Type

/** Pochette du lecteur : bord à bord ou en carte (dans une forme, en Material 3), chacune montrée par un petit lecteur. */
@Composable
internal fun PlayerCoverChoice(full: Boolean, material3: Boolean, onPick: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.widthIn(max = 360.dp).fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        PreviewOption(stringResource(R.string.full_screen), full, Modifier.weight(1f), { onPick(true) }) { if (material3) MaterialPreview(full = true, it) else ClassicPreview(full = true, it) }
        PreviewOption(stringResource(if (material3) R.string.cover_shapes else R.string.centered), !full, Modifier.weight(1f), { onPick(false) }) {
            if (material3) MaterialPreview(full = false, it) else ClassicPreview(full = false, it)
        }
    }
}

/** Un choix montré par une image de l'app, [preview]. */
@Composable
internal fun PreviewOption(label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit, preview: @Composable (Modifier) -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.semantics(mergeDescendants = true) { role = Role.RadioButton; selected = on }.pressable(scale = 0.98f, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.border(if (on) 2.5.dp else 1.dp, if (on) Ink.Accent else Ink.FillStrong, shape).padding(5.dp)) {
            preview(Modifier.fillMaxWidth().aspectRatio(0.53f).clip(RoundedCornerShape(15.dp)))
        }
        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(18.dp).border(if (on) 5.dp else 1.5.dp, if (on) Ink.Accent else Ink.Tertiary, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(label, style = Type.Row, color = if (on) Ink.Primary else Ink.Secondary, maxLines = 1)
        }
    }
}

/** Le lecteur d'Unison en petit : mêmes proportions que le vrai, le texte remplacé par des barres sauf si [named]. */
@Composable
internal fun ClassicPreview(full: Boolean, modifier: Modifier, named: Boolean = false) {
    BoxWithConstraints(modifier.background(Color.Black)) {
        val w = maxWidth
        val h = maxHeight
        PreviewCover(Modifier.fillMaxSize().clipToBounds().blur(28.dp))
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
        if (full) {
            // Le fondu va jusqu'en bas de l'aperçu : arrêté au bord de la pochette, il y laissait un trait.
            Box(Modifier.fillMaxSize().previewFade()) { PreviewCover(Modifier.fillMaxWidth().height(w * PREVIEW_RATIO)) }
        } else {
            PreviewCover(Modifier.offset(x = w * 0.09f, y = h * 0.17f).size(w * 0.82f).clip(RoundedCornerShape(w * 0.045f)))
        }
        Bar(w * 0.12f, 2.dp, 0.6f, Modifier.align(Alignment.TopCenter).offset(y = h * 0.035f))
        Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = w * 0.08f).padding(bottom = h * 0.05f)) {
            if (named) PreviewTitle(Skin.Classic, w, title = 0.105f, artist = 0.07f)
            else {
                Bar(w * 0.46f, w * 0.05f, 0.95f)
                Bar(w * 0.28f, w * 0.035f, 0.55f, Modifier.padding(top = w * 0.03f))
            }
            Box(Modifier.padding(top = w * 0.07f)) {
                Bar(w * 0.84f, 2.dp, 0.3f)
                Bar(w * 0.32f, 2.dp, 1f)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = w * 0.05f), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Icon(R.drawable.ic_shuffle_line, w * 0.08f)
                Icon(R.drawable.ic_prev_fill, w * 0.12f)
                Icon(R.drawable.ic_pause_fill, w * 0.18f)
                Icon(R.drawable.ic_next_fill, w * 0.12f)
                Icon(R.drawable.ic_repeat_line, w * 0.08f)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceAround, Alignment.CenterVertically) {
                for (icon in listOf(R.drawable.ic_lyrics_line, R.drawable.ic_group_line, R.drawable.ic_headphone_line, R.drawable.ic_queue_line)) Icon(icon, w * 0.08f)
            }
        }
    }
}

@Composable
private fun Icon(icon: Int, size: Dp) = PlainIcon(icon, size, Color.White)

@Composable
private fun Bar(width: Dp, height: Dp, alpha: Float, modifier: Modifier = Modifier) = PreviewBar(width, height, Color.White.copy(alpha = alpha), modifier)

@Composable
internal fun PreviewBar(width: Dp, height: Dp, color: Color, modifier: Modifier = Modifier) = Box(modifier.size(width, height).clip(CircleShape).background(color))

/** Fond le bas de la pochette dans l'aperçu, posé sur l'aperçu entier. */
internal fun Modifier.previewFade() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val end = size.width * PREVIEW_RATIO / size.height
    drawRect(
        Brush.verticalGradient(0.66f * end to Color.Black, 0.85f * end to Color.Black.copy(alpha = 0.45f), 0.98f * end to Color.Transparent, 1f to Color.Transparent),
        blendMode = BlendMode.DstIn,
    )
}

internal const val PREVIEW_RATIO = 1.22f

/** « petal », d'Ariana Grande. */
internal const val PREVIEW_COVER = "https://yt3.googleusercontent.com/6LDZTIjk3nbSSsG8J0M2_ME4KWzt4MTZ7oqrZlWg-uZ1gRWnBKt9ySPibZ5l7GJ_-j6gB6hv-qLNaPE=w544-h544-l90-rj"

/** La pochette d'exemple, par-dessus les anneaux d'Unison qui restent visibles sans réseau. */
@Composable
internal fun PreviewCover(modifier: Modifier) {
    Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF6A2F9C), Color(0xFFD9566F), Color(0xFF2B5A9A)))), contentAlignment = Alignment.Center) {
        UnisonRings(Modifier.fillMaxWidth(0.6f).aspectRatio(RINGS_RATIO))
        AsyncImage(PREVIEW_COVER, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
