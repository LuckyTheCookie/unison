package fr.lulu.unison.ui.screens

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import fr.lulu.unison.R
import fr.lulu.unison.ui.theme.expressive
import fr.lulu.unison.ui.components.ShapedIcon
import fr.lulu.unison.ui.components.Glyph
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import fr.lulu.unison.diag.ErrorReport
import fr.lulu.unison.ui.components.GlassButton
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Recherche en échec : l'erreur à l'écran, pour une capture, et le journal complet à partager. */
@Composable
fun SearchFailure(error: String, bottom: PaddingValues, onRetry: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp).padding(bottom),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (expressive) ShapedIcon(R.drawable.ic_wifi_line, size = 72.dp) else Glyph(R.drawable.ic_wifi_line, tint = Ink.Tertiary, size = 40.dp)
        Text(stringResource(R.string.search_failed), style = Type.Title, color = Ink.Primary, textAlign = TextAlign.Center)
        SelectionContainer { Text(error, style = Type.Body.copy(fontFamily = FontFamily.Monospace), color = Ink.Secondary) }
        Text(stringResource(R.string.send_a_screenshot_of_this_error), style = Type.Body, color = Ink.Primary, textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.please_send_the_developer_this_log),
            style = Type.Title.copy(fontWeight = FontWeight.Black), color = Color(0xFFFF5A4F), textAlign = TextAlign.Center,
        )
        GlassButton(stringResource(R.string.share_the_full_log), { scope.launch { shareLog(context, error) } })
        GlassButton(stringResource(R.string.try_again), onRetry)
    }
}

private suspend fun shareLog(context: Context, error: String) {
    val file = withContext(Dispatchers.IO) { ErrorReport.write(context, error) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(file.name, uri)
    context.startActivity(Intent.createChooser(send, null))
}
