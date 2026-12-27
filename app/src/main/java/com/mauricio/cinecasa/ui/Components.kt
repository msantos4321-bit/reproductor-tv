package com.mauricio.cinecasa.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon

import androidx.tv.material3.Text
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Guarda qué elemento tenía el foco en cada pantalla para regresar ahí al volver. */
class FocusMemory {
    var key: String? = null
    private val requesters = HashMap<String, FocusRequester>()
    /** Se quitó una tarjeta manteniendo OK: al soltarlo, ese OK no debe abrir la tarjeta vecina. */
    private var ignoreRelease = false

    fun requester(k: String): FocusRequester = requesters.getOrPut(k) { FocusRequester() }
    fun focus(k: String?): Boolean = k != null && requesters[k]?.let { r -> runCatching { r.requestFocus() }.isSuccess } == true

    /** Quita algo de una lista sin perder el foco: primero pasa a la tarjeta vecina y luego borra. */
    fun removing(keys: List<String>, key: String, fallback: FocusRequester? = null, remove: () -> Unit) {
        ignoreRelease = true
        val moved = focus(neighborKey(keys, key))
        remove()
        if (!moved && fallback != null) uiScope.launch { delay(80); runCatching { fallback.requestFocus() } }
    }

    internal fun swallow(e: androidx.compose.ui.input.key.KeyEvent): Boolean {
        if (!ignoreRelease || (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter)) return false
        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) { ignoreRelease = false; return false } // un OK nuevo
        if (e.type == KeyEventType.KeyUp) ignoreRelease = false
        return true
    }
}

/** La tarjeta que queda junto a la que se va a quitar: la siguiente o, si era la última, la anterior. */
fun neighborKey(keys: List<String>, gone: String): String? {
    val i = keys.indexOf(gone)
    return if (i < 0) null else keys.getOrNull(i + 1) ?: keys.getOrNull(i - 1)
}

fun Modifier.rememberFocus(mem: FocusMemory?, key: String): Modifier {
    if (mem == null) return this
    return this.onFocusChanged { if (it.isFocused) mem.key = key }.focusRequester(mem.requester(key)).onPreviewKeyEvent { mem.swallow(it) }
}

/** [ready] = ya hay contenido; mientras no, espera en vez de rendirse. */
@Composable
fun RestoreFocus(mem: FocusMemory, fallback: FocusRequester? = null, ready: Boolean = true) {
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        delay(60)
        val key = mem.key
        if (key != null) repeat(3) {
            if (mem.focus(key)) return@LaunchedEffect
            delay(80)
        }
        if (fallback != null) {
            repeat(5) {
                if (runCatching { fallback.requestFocus() }.isSuccess) return@LaunchedEffect
                delay(100)
            }
        }
    }
}

@Composable
fun Img(url: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop, fallback: String? = null) {
    var failed by remember(url) { mutableStateOf(false) }
    val model = if (url.isNullOrBlank() || failed) fallback else url
    if (model.isNullOrBlank()) return
    AsyncImage(model = model, contentDescription = null, modifier = modifier, contentScale = contentScale,
        onError = { if (!failed && !fallback.isNullOrBlank() && model == url) failed = true })
}

private val cardShape = RoundedCornerShape(8.dp)

@Composable
fun PosterCard(
    title: String,
    image: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 112.dp,
    progress: Float? = null,
    badge: String? = null,
    watched: Boolean = false,
    showTitle: Boolean = true,
    onFocused: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier.width(width)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() },
            shape = ClickableSurfaceDefaults.shape(cardShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, C.Accent), shape = cardShape)),
            colors = ClickableSurfaceDefaults.colors(containerColor = C.Panel2, focusedContainerColor = C.Panel2),
        ) {
            Box(Modifier.fillMaxSize()) {
                Text(
                    title, Modifier.align(Alignment.Center).padding(8.dp), color = C.Mid, fontSize = 12.sp,
                    textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis,
                )
                Img(image, Modifier.fillMaxSize())
                if (badge != null) {
                    Text(
                        badge, Modifier.align(Alignment.TopStart).padding(5.dp).background(Color(0xCC000000), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
                        color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    )
                }
                if (watched) {
                    Icon(Icons.Filled.CheckCircle, null, Modifier.align(Alignment.TopEnd).padding(5.dp).size(18.dp), tint = C.Good)
                }
                if (progress != null && progress > 0f) ProgressBar(progress, Modifier.align(Alignment.BottomCenter).fillMaxWidth())
            }
        }
        if (showTitle) {
            Text(
                title, Modifier.padding(top = 6.dp), color = if (focused) C.Hi else C.Low, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun WideCard(
    title: String,
    subtitle: String,
    image: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 210.dp,
    progress: Float? = null,
    watched: Boolean = false,
    onFocused: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    fit: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier.width(width)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() },
            shape = ClickableSurfaceDefaults.shape(cardShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, C.Accent), shape = cardShape)),
            colors = ClickableSurfaceDefaults.colors(containerColor = C.Panel2, focusedContainerColor = C.Panel2),
        ) {
            Box(Modifier.fillMaxSize()) {
                Text(title, Modifier.align(Alignment.Center).padding(10.dp), color = C.Mid, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 3)
                if (fit) Img(image, Modifier.fillMaxSize().padding(18.dp), ContentScale.Fit)
                else {
                    Img(image, Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xCC000000))))
                }
                if (watched) Icon(Icons.Filled.CheckCircle, null, Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp), tint = C.Good)
                if (progress != null && progress > 0f) ProgressBar(progress, Modifier.align(Alignment.BottomCenter).fillMaxWidth())
            }
        }
        Text(title, Modifier.padding(top = 6.dp), color = if (focused) C.Hi else C.Mid, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotBlank()) Text(subtitle, color = C.Low, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ProgressBar(p: Float, modifier: Modifier = Modifier, height: Dp = 3.dp) {
    Box(modifier.height(height).background(Color(0x55888888))) {
        Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).height(height).background(C.Accent))
    }
}

@Composable
fun Pill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onFocused: () -> Unit = {},
    leading: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(50)
    Surface(
        onClick = onClick,
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocused() },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) C.AccentSoft else C.Panel,
            contentColor = if (selected) C.Accent else C.Mid,
            focusedContainerColor = C.Accent,
            focusedContentColor = C.OnAccent,
        ),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
            }
            if (leading != null) { leading(); Spacer(Modifier.width(7.dp)) }
            Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) C.Strong else C.Panel,
            contentColor = if (primary) C.OnStrong else C.Hi,
            focusedContainerColor = C.Accent,
            focusedContentColor = C.OnAccent,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (primary) Border.None else Border(BorderStroke(1.dp, C.Line), shape = shape),
            focusedBorder = Border.None,
        ),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = if (LocalCompact.current) 2 else 1)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(bottom = 8.dp), color = C.Hi, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun Spinner(modifier: Modifier = Modifier, size: Dp = 36.dp) {
    val t = rememberInfiniteTransition(label = "spin")
    val a by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "a")
    Canvas(modifier.size(size)) {
        drawArc(
            color = C.Accent, startAngle = a, sweepAngle = 270f, useCenter = false,
            topLeft = Offset(4f, 4f), size = Size(this.size.width - 8f, this.size.height - 8f),
            style = Stroke(width = 6f, cap = StrokeCap.Round),
        )
    }
}

@Composable
fun CenterMessage(title: String, sub: String = "", loading: Boolean = false, action: (@Composable () -> Unit)? = null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (loading) Spinner()
            Text(title, color = C.Hi, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            if (sub.isNotBlank()) Text(sub, color = C.Mid, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 520.dp).padding(horizontal = 16.dp))
            action?.invoke()
        }
    }
}

/**
 * Campo de texto pensado para control remoto: se enfoca como un botón y al presionar OK
 * se abre el teclado. Arriba/abajo o Atrás salen del campo.
 */
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {},
    leading: ImageVector? = null,
    boxRequester: FocusRequester = remember { FocusRequester() },
    startEditing: Boolean = false,
) {
    var editing by remember { mutableStateOf(startEditing) }
    var focused by remember { mutableStateOf(false) }
    val fieldFr = remember { FocusRequester() }
    val kb = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(10.dp)

    fun exit() {
        editing = false
        kb?.hide()
        runCatching { boxRequester.requestFocus() }
    }

    Surface(
        onClick = { editing = true },
        modifier = modifier.focusRequester(boxRequester).onFocusChanged { focused = it.hasFocus },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, if (editing) C.Accent else C.Line), shape = shape),
            focusedBorder = Border(BorderStroke(2.dp, C.Accent), shape = shape),
        ),
        colors = ClickableSurfaceDefaults.colors(containerColor = C.Panel2, focusedContainerColor = C.Panel, contentColor = C.Hi, focusedContentColor = C.Hi),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                Icon(leading, null, Modifier.size(20.dp), tint = if (focused || editing) C.Accent else C.Low)
                Spacer(Modifier.width(10.dp))
            }
            Box(Modifier.weight(1f)) {
                if (editing) {
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        singleLine = true,
                        textStyle = TextStyle(color = C.Hi, fontSize = 17.sp),
                        cursorBrush = SolidColor(C.Accent),
                        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType, imeAction = imeAction, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onAny = { exit(); onImeAction() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(fieldFr)
                            .onPreviewKeyEvent { e ->
                                if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionDown || e.key == Key.DirectionUp || e.key == Key.Back)) {
                                    exit(); true
                                } else false
                            },
                    )
                    if (value.isEmpty()) Text(placeholder, color = C.Low, fontSize = 17.sp)
                } else {
                    val shown = if (password && value.isNotEmpty()) "•".repeat(value.length) else value
                    Text(shown.ifEmpty { placeholder }, color = if (value.isEmpty()) C.Low else C.Hi, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    LaunchedEffect(editing) {
        if (editing) {
            delay(60)
            runCatching { fieldFr.requestFocus() }
            kb?.show()
        }
    }
}

fun stars(r: Float): String = if (r > 0f) "★ " + (if (r > 10f) r / 10f else r).let { "%.1f".format(it) } else ""

@Composable
fun MetaLine(parts: List<String>, modifier: Modifier = Modifier, rating: Float = 0f) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (rating > 0f) Text(stars(rating), color = C.Gold, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        parts.map { genreEs(it.trim()) }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.forEach { Text(it, color = C.Mid, fontSize = 14.sp, maxLines = 1) }
    }
}

val ScreenPadding = PaddingValues(start = 28.dp, end = 28.dp)

@Composable
fun Scrim(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.horizontalGradient(0f to C.Bg, 0.45f to C.Bg.copy(alpha = 0.85f), 1f to Color.Transparent)),
    )
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to C.Bg)))
}

fun Modifier.roundedClip(r: Dp = 8.dp) = this.clip(RoundedCornerShape(r))

/** Fila que se acomoda en varias líneas si no cabe (celular), igual que una fila normal en la tele. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun Wrap(modifier: Modifier = Modifier, gap: Dp = 10.dp, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier, horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

/** Dos columnas en la tele; una sola columna con scroll en el celular. */
@Composable
fun AdaptivePane(gap: Dp, content: @Composable () -> Unit) {
    if (LocalCompact.current) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) { content() }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

@Composable
fun Modifier.paneWidth(w: Dp): Modifier = if (LocalCompact.current) this.fillMaxWidth() else this.width(w)

/** Ancho de tarjetas/diálogos: fijo en la tele, casi a todo lo ancho en el celular. */
@Composable
fun Modifier.cardWidth(w: Dp): Modifier = if (LocalCompact.current) this.fillMaxWidth().padding(horizontal = 16.dp) else this.width(w)

/** Devuelve el texto en español: lo muestra tal cual y, si viene en otro idioma, lo cambia por la traducción en cuanto llega. */
@Composable
fun rememberSpanish(text: String): String {
    var out by remember(text) { mutableStateOf(com.mauricio.cinecasa.data.Translate.cached(text) ?: text) }
    LaunchedEffect(text) { if (out == text && !com.mauricio.cinecasa.data.Translate.isSpanish(text)) out = com.mauricio.cinecasa.data.Translate.toSpanish(text) }
    return out
}

private val GENRES = mapOf(
    "action & adventure" to "Acción y aventura", "sci-fi & fantasy" to "Ciencia ficción y fantasía", "science fiction" to "Ciencia ficción",
    "sci-fi" to "Ciencia ficción", "war & politics" to "Guerra y política", "tv movie" to "Película de TV",
    "action" to "Acción", "adventure" to "Aventura", "animation" to "Animación", "comedy" to "Comedia", "crime" to "Crimen",
    "documentary" to "Documental", "family" to "Familia", "fantasy" to "Fantasía", "history" to "Historia", "horror" to "Terror",
    "music" to "Música", "mystery" to "Misterio", "thriller" to "Suspenso", "war" to "Bélica", "western" to "Wéstern",
    "kids" to "Infantil", "soap" to "Telenovela", "talk" to "Entrevistas", "news" to "Noticias", "biography" to "Biografía",
    "sport" to "Deportes", "sports" to "Deportes", "musical" to "Musical", "romance" to "Romance", "drama" to "Drama", "reality" to "Reality",
)

/** Traduce géneros que vienen en inglés ("Action, Comedy" → "Acción, Comedia"). */
fun genreEs(g: String): String = g.split(',', '/').joinToString(", ") { part ->
    val t = part.trim(); GENRES[t.lowercase()] ?: t
}.trim().trimEnd(',')

/** Botón «Regresar» para celular y tableta (en la tele se usa el botón del control). */
@Composable
fun TouchBack(onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (DeviceUi.isTv) return
    Box(
        modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black.copy(alpha = 0.5f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Regresar", Modifier.size(24.dp), tint = Color.White) }
}

/** Barra superior con «‹ Regresar» para las pantallas a las que se entra desde otra. */
@Composable
fun BackBar(onClick: () -> Unit) {
    if (DeviceUi.isTv) return
    Row(
        Modifier.fillMaxWidth().height(48.dp).clickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Regresar", Modifier.size(24.dp), tint = C.Accent)
        Spacer(Modifier.width(6.dp))
        Text("Regresar", color = C.Accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}



/**
 * Logo de la plataforma cuando la categoría del proveedor se llama como una (Netflix, Prime Video…).
 * Solo en la versión directa; en Google Play no se muestran marcas de terceros.
 */
fun platformLogo(catName: String): String? {
    if (com.mauricio.cinecasa.BuildConfig.PLAY) return null
    val n = catName.lowercase()
    val path = when {
        "netflix" in n -> "/pbpMk2JmcoNnQwx5JGpXngfoWtp.jpg"
        "prime" in n || "amazon" in n -> "/emthp39XA2YScoYL1p0sdbAH2WA.jpg"
        "disney" in n -> "/7rwgEs15tFwyR9NPQ5vpzxTj19Q.jpg"
        "apple" in n -> "/6uhKBfmtzFqOcLousHwZuzcrScK.jpg"
        "paramount" in n -> "/xbhHHa1YgtpwhC8lb1NQ3ACVcLd.jpg"
        else -> null
    } ?: return null
    return "https://image.tmdb.org/t/p/w92$path"
}

@Composable
fun PlatformIcon(url: String, size: Dp = 20.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(5.dp)).background(Color(0x22888888))) {
        Img(url, Modifier.fillMaxSize())
    }
}
