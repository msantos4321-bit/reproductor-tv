package com.mauricio.cinecasa.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.media3.common.C as MC
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Text
import com.mauricio.cinecasa.data.SubPrefs
import com.mauricio.cinecasa.data.SubSize
import kotlinx.coroutines.delay
import java.util.Locale

/** Aviso de siguiente episodio, con botones que se pueden elegir con el control. */
@Composable
fun NextEpisodeCard(subtitle: String, seconds: Int, onNext: () -> Unit, onHide: () -> Unit, modifier: Modifier = Modifier, focus: FocusRequester? = null) {
    Column(modifier.background(Color(0xF0161618), RoundedCornerShape(12.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Siguiente episodio en $seconds s", color = Color(0xFF64B5FF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(300.dp))
        Wrap(Modifier.width(320.dp), gap = 10.dp) {
            ActionButton("Ver ahora", onNext, if (focus != null) Modifier.focusRequester(focus) else Modifier, icon = Icons.Filled.SkipNext, primary = true)
            ActionButton("Ocultar", onHide)
        }
    }
}

/** Una pista de audio o de subtítulos que trae el video. */
data class TrackOption(val label: String, val lang: String, val selected: Boolean, val group: Int, val index: Int)

/** Nombre en español del idioma ("eng" → "Inglés"). */
fun languageName(code: String?, fallback: String): String {
    val c = code.orEmpty()
    if (c.isBlank() || c == "und") return fallback
    val es = Locale("es")
    val name = Locale.forLanguageTag(c).getDisplayLanguage(es)
    return if (name.isBlank() || name.equals(c, true)) fallback else name.replaceFirstChar { it.uppercase(es) }
}

@OptIn(UnstableApi::class)
fun trackOptions(player: Player, type: Int): List<TrackOption> {
    val out = ArrayList<TrackOption>()
    player.currentTracks.groups.forEachIndexed { g, group ->
        if (group.type != type) return@forEachIndexed
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val f = group.getTrackFormat(i)
            val name = languageName(f.language, f.label?.takeIf { it.isNotBlank() } ?: "Pista ${out.size + 1}")
            out.add(TrackOption(name, f.language.orEmpty(), group.isTrackSelected(i), g, i))
        }
    }
    // Dos pistas con el mismo nombre se numeran
    return out.mapIndexed { n, o ->
        if (out.count { it.label == o.label } > 1) o.copy(label = "${o.label} (${out.take(n + 1).count { it.label == o.label }})") else o
    }
}

/** Pone la pista elegida. */
@OptIn(UnstableApi::class)
fun chooseTrack(player: Player, type: Int, o: TrackOption) {
    val group = player.currentTracks.groups.getOrNull(o.group) ?: return
    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(type, false)
        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, o.index))
        .build()
}

fun subtitlesOff(player: Player) {
    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(MC.TRACK_TYPE_TEXT, true).build()
}

/** Aplica lo recordado para esta serie. */
fun applySubPrefs(player: Player, p: SubPrefs) {
    val b = player.trackSelectionParameters.buildUpon()
    if (p.audio.isNotBlank()) b.setPreferredAudioLanguage(p.audio)
    if (p.text == "off") b.setTrackTypeDisabled(MC.TRACK_TYPE_TEXT, true)
    else {
        b.setTrackTypeDisabled(MC.TRACK_TYPE_TEXT, false)
        if (p.text.isNotBlank()) b.setPreferredTextLanguage(p.text)
    }
    player.trackSelectionParameters = b.build()
}

/** Menú propio: audio, subtítulos, tamaño de letra y velocidad. */
@Composable
fun TracksDialog(
    audio: List<TrackOption>, text: List<TrackOption>, textOff: Boolean, size: SubSize, speed: Float,
    onAudio: (TrackOption) -> Unit, onText: (TrackOption?) -> Unit, onSize: (SubSize) -> Unit, onSpeed: (Float) -> Unit, onClose: () -> Unit,
) {
    val fr = remember { FocusRequester() }
    Dialog(onDismissRequest = onClose) { TracksCard(audio, text, textOff, size, speed, onAudio, onText, onSize, onSpeed, onClose, Modifier.focusRequester(fr)) }
    LaunchedEffect(Unit) { delay(80); runCatching { fr.requestFocus() } }
}

/** El contenido del menú (aparte para poder dibujarlo en las pruebas). */
@Composable
fun TracksCard(
    audio: List<TrackOption>, text: List<TrackOption>, textOff: Boolean, size: SubSize, speed: Float,
    onAudio: (TrackOption) -> Unit, onText: (TrackOption?) -> Unit, onSize: (SubSize) -> Unit, onSpeed: (Float) -> Unit, onClose: () -> Unit,
    first: Modifier = Modifier,
) {
    Column(
        Modifier.cardWidth(520.dp).heightIn(max = 500.dp).background(C.Panel, RoundedCornerShape(16.dp)).verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Audio y subtítulos", color = C.Hi, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Heading("Audio")
        if (audio.isEmpty()) Text("Este video solo trae un audio.", color = C.Mid, fontSize = 13.sp)
        else Wrap(gap = 8.dp) { audio.forEach { o -> Pill(o.label, o.selected, { onAudio(o) }, icon = if (o.selected) Icons.Filled.Check else null) } }
        Heading("Subtítulos")
        if (text.isEmpty()) Text("Este video no trae subtítulos.", color = C.Mid, fontSize = 13.sp)
        else Wrap(gap = 8.dp) {
            val none = textOff || text.none { it.selected }
            Pill("Sin subtítulos", none, { onText(null) }, icon = if (none) Icons.Filled.Check else null)
            text.forEach { o -> Pill(o.label, !textOff && o.selected, { onText(o) }, icon = if (!textOff && o.selected) Icons.Filled.Check else null) }
        }
        Heading("Tamaño de los subtítulos")
        Wrap(gap = 8.dp) { SubSize.entries.forEach { s -> Pill(s.label, s == size, { onSize(s) }, icon = if (s == size) Icons.Filled.Check else null) } }
        Heading("Velocidad")
        Wrap(gap = 8.dp) {
            listOf(0.75f to "Lenta", 1f to "Normal", 1.25f to "1.25×", 1.5f to "1.5×").forEach { (v, l) -> Pill(l, speed == v, { onSpeed(v) }) }
        }
        ActionButton("Listo", onClose, first, primary = true)
    }
}

@Composable
private fun Heading(t: String) = Text(t, color = C.Low, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
