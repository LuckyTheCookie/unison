package fr.lulu.unison.ui.components

import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import fr.lulu.unison.R
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Symbols
import fr.lulu.unison.ui.theme.Type

/*
 * Les composants partagés de l'app, version Material 3 Expressive. Les écrans ne les appellent pas : PrimaryButton,
 * Chip, Toggle… s'en remettent à eux quand cet habillage est choisi.
 */

/** Dans une barre de hauteur fixe : le texte suit la taille choisie dans Android, mais s'arrête avant d'être coupé. */
@Composable
internal fun BarText(max: Float = 1.3f, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(max)), content = content)
}

/** Les tailles demandées par l'app sont déjà confortables : Material ne doit pas les agrandir à 48 dp, tout bougerait. */
@Composable
internal fun ExactSize(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified, content = content)

@Composable
internal fun ExpressivePrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier, @DrawableRes icon: Int?, enabled: Boolean) {
    Button(
        onClick, shapes = ButtonDefaults.shapesFor(BUTTON), modifier = modifier.heightIn(min = BUTTON), enabled = enabled,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
    ) {
        if (icon != null) { Glyph(icon, tint = Ink.ButtonText, size = 22.dp); Spacer(Modifier.width(8.dp)) }
        Text(text, style = Type.Button, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ExpressiveTonalButton(text: String?, onClick: () -> Unit, modifier: Modifier, @DrawableRes icon: Int?, tint: Color, enabled: Boolean) {
    val scheme = MaterialTheme.colorScheme
    // Une teinte voulue par l'écran (supprimer, quitter…) reste lisible sur un fond neutre.
    val plain = tint == Ink.Primary
    val content = if (plain) scheme.onSecondaryContainer else tint
    FilledTonalButton(
        onClick, shapes = ButtonDefaults.shapesFor(BUTTON), modifier = modifier.heightIn(min = BUTTON), enabled = enabled,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = if (plain) scheme.secondaryContainer else scheme.surfaceContainerHighest, contentColor = content),
        contentPadding = PaddingValues(horizontal = if (text == null) 14.dp else 20.dp, vertical = 8.dp),
    ) {
        if (icon != null) Glyph(icon, tint = content, size = 22.dp)
        if (icon != null && text != null) Spacer(Modifier.width(8.dp))
        if (text != null) Text(text, style = Type.Button, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Petit bouton d'une rangée (« Tout lire », « Historique ») : il change de forme sous le doigt. */
@Composable
internal fun ExpressiveSmallButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) = FilledTonalButton(
    onClick, shapes = ButtonDefaults.shapesFor(40.dp), modifier = modifier.heightIn(min = 40.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
) { Text(text, style = Type.Label, maxLines = 1) }

@Composable
internal fun ExpressiveIconBtn(
    @DrawableRes icon: Int, label: String, onClick: () -> Unit, modifier: Modifier, size: Dp, iconSize: Dp, tint: Color, background: Color, enabled: Boolean,
) = ExactSize {
    IconButton(
        onClick, shapes = IconButtonDefaults.shapes(), modifier = modifier.size(size), enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(containerColor = background, contentColor = tint, disabledContentColor = tint.copy(alpha = 0.38f)),
    ) { Icon(painterResource(Symbols.of(icon)), contentDescription = label, modifier = Modifier.size(iconSize)) }
}

/** Un choix parmi d'autres : la pilule devient un carré arrondi plein quand il est pris. */
@Composable
internal fun ExpressiveChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) = ExactSize {
    ToggleButton(
        checked = selected, onCheckedChange = { onClick() }, modifier = modifier.heightIn(min = 40.dp),
        colors = ToggleButtonDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest, contentColor = Ink.Primary,
            checkedContainerColor = Ink.ButtonBg, checkedContentColor = Ink.ButtonText,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) { Text(text, style = Type.Label, maxLines = 1) }
}

/** Interrupteur Material, avec sa coche ; la ligne entière est cliquable, il ne prend donc pas le toucher. */
@Composable
internal fun ExpressiveSwitch(on: Boolean, modifier: Modifier) = Switch(
    checked = on, onCheckedChange = null, modifier = modifier,
    thumbContent = { Glyph(if (on) R.drawable.ic_check_line else R.drawable.ic_close_line, tint = if (on) Ink.Accent else MaterialTheme.colorScheme.surfaceContainerHighest, size = 16.dp) },
)

/** Chargement : une forme qui se change en une autre. */
@Composable
internal fun ExpressiveLoading(size: Dp, color: Color, modifier: Modifier) =
    LoadingIndicator(modifier.size(size).clearAndSetSemantics {}, color = color)

/** Bouton lecture / pause plein, [icon] sur [container] : rond à l'arrêt, carré arrondi pendant la lecture. */
@Composable
internal fun ExpressivePlayButton(
    playing: Boolean, buffering: Boolean, label: String, onClick: () -> Unit, modifier: Modifier, iconSize: Dp, container: Color, icon: Color,
) = ExactSize {
    FilledIconToggleButton(
        checked = playing, onCheckedChange = { onClick() }, shapes = IconButtonDefaults.toggleableShapes(),
        modifier = modifier.semantics { contentDescription = label },
        colors = IconButtonDefaults.filledIconToggleButtonColors(
            containerColor = container, contentColor = icon, checkedContainerColor = container, checkedContentColor = icon,
        ),
    ) { PlayPauseIcon(playing, buffering, icon, iconSize) }
}

/** Icône posée dans une forme, pour les écrans vides et les messages. */
@Composable
internal fun ShapedIcon(@DrawableRes icon: Int, size: Dp = 104.dp, shape: RoundedPolygon = MaterialShapes.SoftBurst) {
    Box(Modifier.size(size).clip(shape.toShape()).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Glyph(icon, tint = MaterialTheme.colorScheme.onPrimaryContainer, size = size * 0.42f)
    }
}

/** Les formes qui vont bien à une image : assez pleines pour qu'on la reconnaisse. */
private val ImageShapes by lazy {
    listOf(
        MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Cookie12Sided, MaterialShapes.Sunny, MaterialShapes.Cookie6Sided,
        MaterialShapes.Flower, MaterialShapes.Cookie7Sided, MaterialShapes.Clover8Leaf, MaterialShapes.Cookie4Sided, MaterialShapes.Pentagon, MaterialShapes.Gem, MaterialShapes.Puffy,
    )
}

private val DiceShapes by lazy {
    listOf(
        MaterialShapes.Cookie9Sided, MaterialShapes.Cookie12Sided, MaterialShapes.Cookie6Sided,
        MaterialShapes.Cookie7Sided, MaterialShapes.Cookie4Sided,
        MaterialShapes.Cookie9Sided, MaterialShapes.Cookie12Sided, MaterialShapes.Cookie6Sided,
        MaterialShapes.Cookie7Sided, MaterialShapes.Cookie4Sided,
        MaterialShapes.Clover4Leaf, MaterialShapes.Clover4Leaf, MaterialShapes.Pentagon,
    )
}

/** Weighted toward the dice's cookie and clover forms, with pentagons mixed in. */
internal fun randomDiceShape(excluding: RoundedPolygon? = null): RoundedPolygon =
    DiceShapes.filterNot { it === excluding }.random()

/** Toujours la même forme pour la même chose : un titre, un artiste, une personne. */
fun shapeFor(key: String): RoundedPolygon = ImageShapes[key.hashCode().mod(ImageShapes.size)]

/** [shapeFor], prête à découper. */
@Composable
fun imageShape(key: String): Shape = shapeFor(key).toShape()

private val BUTTON = 52.dp
