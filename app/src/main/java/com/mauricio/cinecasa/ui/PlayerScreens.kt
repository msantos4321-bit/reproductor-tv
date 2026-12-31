package com.mauricio.cinecasa.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.KeyEvent as AKeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C as MC
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import androidx.compose.material.icons.filled.FiberManualRecord
import com.mauricio.cinecasa.data.Channel
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.Net
import com.mauricio.cinecasa.data.PlayItem
import com.mauricio.cinecasa.data.PlayerPrefs
import com.mauricio.cinecasa.data.SubPrefs
import com.mauricio.cinecasa.data.canSkipIntro
import com.mauricio.cinecasa.data.nextCountdown
import com.mauricio.cinecasa.data.seekStep
import com.mauricio.cinecasa.data.Prefs
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.TextUtil
import com.mauricio.cinecasa.data.nowPlaying
import com.mauricio.cinecasa.data.upNext
import kotlinx.coroutines.delay

/** Cuánta memoria de video se aparta, según el aparato: en un Fire Stick de 1 GB, apartar por segundos la agotaba. */
fun bufferBytes(lowMemory: Boolean, small: Boolean): Int =
    (if (small) (if (lowMemory) 12 else 20) else (if (lowMemory) 32 else 64)) * 1024 * 1024

private fun lowMemory(ctx: Context): Boolean {
    val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
    return am.isLowRamDevice || am.memoryClass <= 192
}

/**
 * [main] = el video principal de la pantalla: pide el sonido del aparato (calla a otras apps y se calla con una llamada)
 * y se pausa al quitar los audífonos. En vistas previas y pantalla múltiple no, porque se quitarían el sonido entre sí.
 */
@OptIn(UnstableApi::class)
fun buildPlayer(ctx: Context, live: Boolean, main: Boolean = false): ExoPlayer {
    val http = DefaultHttpDataSource.Factory()
        .setUserAgent(Net.UA)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(30_000)
    val extractors = DefaultExtractorsFactory()
        .setConstantBitrateSeekingEnabled(true)
        .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS)
    val msf = DefaultMediaSourceFactory(com.mauricio.cinecasa.data.RecordingAwareDataSource.Factory(DefaultDataSource.Factory(ctx, http)), extractors)
    val renderers = DefaultRenderersFactory(ctx)
        .setEnableDecoderFallback(true)
        .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
    val low = lowMemory(ctx)
    val load = DefaultLoadControl.Builder()
        .setBufferDurationsMs(if (live) 8_000 else 20_000, if (live || low) 30_000 else 60_000, 1_500, 3_000)
        .setTargetBufferBytes(bufferBytes(low, small = !main))
        .setPrioritizeTimeOverSizeThresholds(false)
        .build()
    val p = ExoPlayer.Builder(ctx, renderers)
        .setMediaSourceFactory(msf)
        .setLoadControl(load)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(MC.USAGE_MEDIA).setContentType(MC.AUDIO_CONTENT_TYPE_MOVIE).build(), main)
        .setHandleAudioBecomingNoisy(main)
        .setSeekBackIncrementMs(10_000)
        .setSeekForwardIncrementMs(10_000)
        .build()
    // Preferir audio en español y sin subtítulos forzados salvo que se elijan
    p.trackSelectionParameters = TrackSelectionParameters.Builder(ctx)
        .setPreferredAudioLanguages("es", "spa", "es-419", "es-MX", "lat")
        .setPreferredTextLanguage("es")
        .setSelectUndeterminedTextLanguage(false)
        .build()
    return p
}

internal fun httpCode(e: PlaybackException): Int? {
    var c: Throwable? = e
    while (c != null) {
        (c as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.let { return it.responseCode }
        c = c.cause
    }
    return null
}

/** Cortes de red o del servidor que suelen arreglarse solos reintentando. */
internal fun retryable(e: PlaybackException): Boolean {
    val code = httpCode(e)
    return when (e.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED, PlaybackException.ERROR_CODE_TIMEOUT, PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> true
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> code != null && code >= 500 && code != 509
        else -> false
    }
}

private val reported = java.util.concurrent.ConcurrentHashMap<String, Long>()

private fun errorText(e: PlaybackException, live: Boolean = false): String {
    val code = httpCode(e)
    val extra = code?.let { " (código $it)" } ?: ""
    // Se avisa a la nube una vez cada 10 min por tipo de error (sin liga ni datos de la cuenta)
    val k = e.errorCodeName + extra
    val now = System.currentTimeMillis()
    if (now - (reported[k] ?: 0L) > 10 * 60_000) {
        reported[k] = now
        Thread { com.mauricio.cinecasa.data.Cloud.reportCrash("PLAY ${e.errorCodeName}$extra") }.start()
    }
    return when (code) {
        401, 403 -> "Tu proveedor no dejó abrir este video (código $code). Puede que tu cuenta tenga todas sus pantallas ocupadas o que haya vencido."
        404 -> "Tu proveedor ya no tiene este video (código 404). Prueba otra versión o avísale a tu proveedor."
        458, 509 -> "Tu cuenta ya tiene todas sus pantallas en uso (código $code). Cierra CineCasa en otro aparato e intenta de nuevo."
        else -> baseErrorText(e, live) + extra
    }
}

private fun baseErrorText(e: PlaybackException, live: Boolean): String = when (e.errorCode) {
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "El servidor rechazó la conexión. Puede que ya haya otras pantallas viendo al mismo tiempo; cierra alguna y vuelve a intentar."
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "No hay conexión con el servidor."
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> "Formato de video no compatible."
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "Esta tele no puede decodificar este video (códec no compatible)."
    else -> if (live) "No se pudo abrir este canal." else "No se pudo reproducir este video. Prueba otra versión."
}

private val PMid = Color(0xFFD1D1D6)
private val PLow = Color(0xFFA1A1A6)

// ======================================================================
// Películas y series
// ======================================================================
@SuppressLint("UnsafeOptInUsageError")
@Composable
fun PlayerScreen(items: List<PlayItem>, start: Int, startPos: Long) {
    // Para el panel: «en uso ahora» (no se manda qué se ve)
    DisposableEffect(Unit) { com.mauricio.cinecasa.data.License.playing = true; onDispose { com.mauricio.cinecasa.data.License.playing = false } }

    LandscapeWhilePlaying()
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val player = remember { buildPlayer(ctx, live = false, main = true) }
    var current by remember { mutableIntStateOf(start) }
    var ctrlVisible by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var remaining by remember { mutableLongStateOf(Long.MAX_VALUE) }
    var viewRef by remember { mutableStateOf<PlayerView?>(null) }
    var seekHint by remember { mutableStateOf("") }
    var seekTick by remember { mutableIntStateOf(0) }
    var retries by remember { mutableIntStateOf(0) }
    var reconnecting by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    // Audio y subtítulos: lo recordado para esta serie (las películas comparten uno)
    val series = items.getOrNull(start)?.seriesId ?: 0
    var subs by remember { mutableStateOf(PlayerPrefs.load(ctx, series)) }
    var tracksOpen by remember { mutableStateOf(false) }
    var tracksTick by remember { mutableIntStateOf(0) }
    var nextHidden by remember { mutableIntStateOf(-1) }
    var introDone by remember { mutableIntStateOf(-1) }
    var introPeek by remember { mutableStateOf(false) }
    val nextFr = remember { FocusRequester() }
    // Mientras está el aviso, el video no le quita el foco a sus botones
    val cardShown = remember { java.util.concurrent.atomic.AtomicBoolean(false) }

    fun keepSubs(p: SubPrefs) { subs = p; PlayerPrefs.save(ctx, series, p) }

    fun save() {
        val it = items.getOrNull(player.currentMediaItemIndex) ?: return
        val d = player.duration
        if (d != MC.TIME_UNSET && d > 0) Library.saveProgress(it, player.currentPosition, d, items.getOrNull(player.currentMediaItemIndex + 1))
    }

    fun retryNow() { error = null; retries = 0; player.prepare(); player.play() }

    // Con el botón Inicio la película se queda en pausa donde iba, sin seguir sonando
    PauseInBackground(onStop = { save(); player.pause() }, onStart = { viewRef?.showController() })

    DisposableEffect(Unit) {
        // Si está descargado, se reproduce del aparato (sin internet)
        val mediaItems = items.map { MediaItem.Builder().setUri(com.mauricio.cinecasa.data.Downloads.localUri(it.key) ?: it.url).setMediaId(it.key).build() }
        applySubPrefs(player, subs)
        player.setMediaItems(mediaItems, start, startPos.coerceAtLeast(0))
        player.prepare()
        player.playWhenReady = true
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                // el episodio anterior terminó: marcarlo como visto
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    items.getOrNull(current)?.let { prev -> Library.saveProgress(prev, 1, 1, items.getOrNull(current + 1)) }
                }
                current = player.currentMediaItemIndex
                error = null
                // La pista elegida a mano era de ese video: en el siguiente manda el idioma recordado
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverrides().build()
            }
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) { tracksTick++ }
            override fun onPlayerError(e: PlaybackException) {
                // Un corte de internet o del servidor: reintenta solo, en el mismo punto
                if (retries < 4 && retryable(e)) { retries++; reconnecting = true }
                else { reconnecting = false; error = errorText(e) }
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) { retries = 0; reconnecting = false; error = null }
                if (state == Player.STATE_ENDED) {
                    items.getOrNull(player.currentMediaItemIndex)?.let { Library.saveProgress(it, 1, 1) }
                    nav.back()
                }
            }
        }
        player.addListener(listener)
        onDispose {
            save()
            player.removeListener(listener)
            player.release()
        }
    }

    // Guardar avance cada 10 s y calcular cuánto falta (para avisar del siguiente episodio)
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            val d = player.duration
            position = player.currentPosition
            duration = if (d != MC.TIME_UNSET && d > 0) d else 0L
            remaining = if (d != MC.TIME_UNSET && d > 0) d - player.currentPosition else Long.MAX_VALUE
            if ((System.currentTimeMillis() / 500) % 20 == 0L && player.isPlaying) save()
        }
    }

    val item = items.getOrNull(current)
    val next = items.getOrNull(current + 1)
    val countdown = if (error == null && nextHidden != current) nextCountdown(item?.kind.orEmpty(), next != null, remaining) else null
    // En la tele solo aparece con los controles ocultos (se usa con ▲); al tacto, también con los controles
    val showSkip = error == null && countdown == null && introDone != current && canSkipIntro(item?.kind.orEmpty(), position, duration) &&
        (if (DeviceUi.realTv) !ctrlVisible && introPeek else ctrlVisible || introPeek)

    fun skipIntro() { player.seekTo(player.currentPosition + 85_000L); introDone = current }
    fun goNext() {
        val done = items.getOrNull(player.currentMediaItemIndex) ?: return
        Library.saveProgress(done, 1, 1, items.getOrNull(player.currentMediaItemIndex + 1))
        player.seekToNextMediaItem()
        player.play()
    }
    fun openTracks() { viewRef?.hideController(); tracksOpen = true }

    // El botón de saltar se asoma unos segundos cada vez que se ocultan los controles
    LaunchedEffect(current, ctrlVisible) {
        if (!ctrlVisible) { introPeek = true; delay(10_000); introPeek = false } else introPeek = false
    }
    // El aviso del siguiente episodio toma el foco; al irse, lo regresa al video
    LaunchedEffect(countdown != null) {
        cardShown.set(countdown != null)
        if (countdown != null) {
            viewRef?.hideController()
            delay(150)
            runCatching { nextFr.requestFocus() }
        } else viewRef?.requestFocus()
    }
    LaunchedEffect(tracksOpen) { if (!tracksOpen) { delay(150); viewRef?.requestFocus() } }

    BackHandler {
        val v = viewRef
        when {
            countdown != null -> nextHidden = current
            v != null && ctrlVisible && error == null -> v.hideController()
            else -> nav.back()
        }
    }

    LaunchedEffect(seekTick) { if (seekTick > 0) { delay(900); seekHint = "" } }
    LaunchedEffect(reconnecting, retries) {
        if (reconnecting) { delay(1500L * retries); player.prepare(); player.play() }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { e ->
                // Con un error en pantalla, OK reintenta sin importar qué botón tenga el foco
                if (error != null) {
                    val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.MediaPlayPause || e.key == Key.MediaPlay
                    if (ok && e.type == KeyEventType.KeyDown) retryNow()
                    return@onPreviewKeyEvent ok
                }
                if (e.type == KeyEventType.KeyDown && e.key == Key.Captions) { openTracks(); return@onPreviewKeyEvent true }
                // Con el aviso de siguiente episodio, las flechas y OK son de sus botones
                if (countdown != null && e.key != Key.MediaPlayPause && e.key != Key.MediaPlay && e.key != Key.MediaPause) return@onPreviewKeyEvent false
                if (e.type != KeyEventType.KeyDown || ctrlVisible) return@onPreviewKeyEvent false
                // Con los controles ocultos: ◀ ▶ regresan/adelantan; si se dejan presionadas, de 30 y 60 s
                fun jump(sign: Int) {
                    val step = seekStep(e.nativeKeyEvent.repeatCount)
                    if (step == 0L) return
                    val to = (player.currentPosition + sign * step).coerceAtLeast(0L)
                    player.seekTo(if (player.duration > 0) to.coerceAtMost(player.duration) else to)
                    seekHint = (if (sign > 0) "+" else "−") + "${step / 1000} s  ·  " + TextUtil.clock(to); seekTick++
                }
                when (e.key) {
                    Key.DirectionLeft -> { jump(-1); true }
                    Key.DirectionRight -> { jump(1); true }
                    Key.DirectionUp -> {
                        if (showSkip) { if (e.nativeKeyEvent.repeatCount == 0) skipIntro() } else viewRef?.let { v -> v.requestFocus(); v.showController() }
                        true
                    }
                    // OK, arriba o abajo: vuelven a mostrar los controles (pausa, avance, barra)
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.DirectionDown, Key.Menu, Key.Info -> {
                        viewRef?.let { v -> v.requestFocus(); v.showController() }; true
                    }
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                        if (player.isPlaying) player.pause() else player.play()
                        viewRef?.let { v -> v.requestFocus(); v.showController() }; true
                    }
                    else -> false
                }
            },
    ) {
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    this.player = player
                    useController = true
                    controllerShowTimeoutMs = 4500
                    controllerAutoShow = true
                    setShowSubtitleButton(true)
                    // El engrane y el botón de subtítulos abren el menú propio, en español y con tamaño de letra
                    findViewById<View>(androidx.media3.ui.R.id.exo_subtitle)?.setOnClickListener { openTracks() }
                    findViewById<View>(androidx.media3.ui.R.id.exo_settings)?.setOnClickListener { openTracks() }
                    subtitleView?.setFractionalTextSize(subs.size.fraction)
                    setShowNextButton(items.size > 1)
                    setShowPreviousButton(items.size > 1)
                    setShowFastForwardButton(true)
                    setShowRewindButton(true)
                    keepScreenOn = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { vis ->
                        ctrlVisible = vis == View.VISIBLE
                        // Al ocultarse, el foco se quedaba en los botones invisibles y el control remoto ya no los volvía a mostrar
                        if (vis != View.VISIBLE && !cardShown.get()) post { requestFocus() }
                    })
                    isFocusable = true
                    isFocusableInTouchMode = true
                    viewRef = this
                    post { requestFocus(); showController() }
                }
            },
            update = { it.subtitleView?.setFractionalTextSize(subs.size.fraction) },
            modifier = Modifier.fillMaxSize(),
        )
        // Título arriba cuando se ven los controles
        AnimatedVisibility(ctrlVisible && item != null, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent))).padding(start = if (DeviceUi.isTv) 40.dp else 70.dp, end = 40.dp, top = 26.dp, bottom = 40.dp)) {
                Column {
                    Text(item?.title.orEmpty(), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    if (!item?.subtitle.isNullOrBlank()) Text(item?.subtitle.orEmpty(), color = PMid, fontSize = 15.sp, maxLines = 1)
                }
            }
        }
        // Celular/tableta: botón para regresar (visible con los controles o si hay error)
        AnimatedVisibility(ctrlVisible || error != null, Modifier.align(Alignment.TopStart), enter = fadeIn(), exit = fadeOut()) {
            TouchBack({ nav.back() }, Modifier.padding(start = 14.dp, top = 22.dp))
        }
        if (reconnecting && error == null) {
            Row(Modifier.align(Alignment.Center).background(Color(0xAA000000), RoundedCornerShape(10.dp)).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Spinner(size = 26.dp); Text("  Reconectando…", color = Color.White, fontSize = 16.sp)
            }
        }
        if (seekHint.isNotEmpty()) {
            Text(seekHint, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center).background(Color(0xAA000000), RoundedCornerShape(10.dp)).padding(horizontal = 20.dp, vertical = 10.dp))
        }
        // Aviso de siguiente episodio (últimos 10 s)
        if (countdown != null && next != null) NextEpisodeCard(
            next.subtitle, countdown, onNext = { goNext() }, onHide = { nextHidden = current },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = if (DeviceUi.isTv) 40.dp else 24.dp, bottom = 40.dp), focus = nextFr,
        )
        if (showSkip) {
            val m = Modifier.align(Alignment.BottomEnd).padding(end = 40.dp, bottom = 110.dp)
            if (DeviceUi.realTv) Text("▲  Saltar 85 s", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = m.background(Color(0xB3000000), RoundedCornerShape(8.dp)).padding(horizontal = 14.dp, vertical = 8.dp))
            else ActionButton("Saltar 85 s", { skipIntro() }, m)
        }
        if (tracksOpen) {
            val audio = remember(tracksTick) { trackOptions(player, MC.TRACK_TYPE_AUDIO) }
            val text = remember(tracksTick) { trackOptions(player, MC.TRACK_TYPE_TEXT) }
            var speed by remember { mutableStateOf(player.playbackParameters.speed) }
            TracksDialog(
                audio, text, textOff = subs.text == "off", size = subs.size, speed = speed,
                onAudio = { chooseTrack(player, MC.TRACK_TYPE_AUDIO, it); keepSubs(subs.copy(audio = it.lang)); tracksTick++ },
                onText = {
                    if (it == null) { subtitlesOff(player); keepSubs(subs.copy(text = "off")) }
                    else { chooseTrack(player, MC.TRACK_TYPE_TEXT, it); keepSubs(subs.copy(text = it.lang)) }
                    tracksTick++
                },
                onSize = { keepSubs(subs.copy(size = it)) },
                onSpeed = { speed = it; player.setPlaybackSpeed(it) },
                onClose = { tracksOpen = false },
            )
        }
        error?.let { msg ->
            Box(Modifier.align(Alignment.Center).background(Color(0xE6101010), RoundedCornerShape(12.dp)).padding(24.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(msg, color = Color.White, fontSize = 16.sp)
                    if (DeviceUi.realTv) Text("Presiona OK para reintentar o Atrás para salir.", color = PMid, fontSize = 13.sp)
                    else ActionButton("Reintentar", { retryNow() }, primary = true)
                }
            }
        }
    }
}

// ======================================================================
// TV en vivo
// ======================================================================
@SuppressLint("UnsafeOptInUsageError")
@Composable
fun LivePlayerScreen(channels: List<Channel>, startIndex: Int) {
    // Para el panel: «en uso ahora» (no se manda qué se ve)
    DisposableEffect(Unit) { com.mauricio.cinecasa.data.License.playing = true; onDispose { com.mauricio.cinecasa.data.License.playing = false } }

    LandscapeWhilePlaying()
    val nav = LocalNav.current
    val c by Repo.catalog.collectAsState()
    val favs by Library.favChannels.collectAsState()
    val live = rememberLiveSession(main = true)
    var index by remember { mutableIntStateOf(startIndex.coerceIn(0, (channels.size - 1).coerceAtLeast(0))) }
    var showInfo by remember { mutableStateOf(true) }
    var infoTick by remember { mutableIntStateOf(0) }
    var showList by remember { mutableStateOf(false) }
    var digits by remember { mutableStateOf("") }
    var started by remember { mutableStateOf(false) }
    val rootFr = remember { FocusRequester() }
    val listFr = remember { FocusRequester() }
    val ch = channels.getOrNull(index)

    val error = if (live.failed) live.error?.let { e -> remember(e) { errorText(e, live = true) } } ?: "Se cortó la señal del canal." else null

    LaunchedEffect(index) {
        val chan = channels.getOrNull(index) ?: return@LaunchedEffect
        showInfo = true
        infoTick++
        // Al dejar presionado ▲ o ▼ solo se abre el canal donde te detienes, no todos los que pasan
        if (started) delay(300)
        started = true
        live.play(chan)
        Library.lastChannel = chan.id
        // «Vistos recientemente»: solo los que de verdad viste unos segundos
        var seen = 0
        while (seen < 5) { delay(1000); if (live.player.isPlaying) seen++ }
        Library.touchChannel(chan.id)
    }
    LaunchedEffect(infoTick, showInfo) {
        if (showInfo) { delay(5000); showInfo = false }
    }
    LaunchedEffect(digits) {
        if (digits.isNotEmpty()) {
            delay(1600)
            val n = digits.toIntOrNull()
            val target = channels.indexOfFirst { it.num == n }.takeIf { it >= 0 }
                ?: c.visChannels.indexOfFirst { it.num == n }.takeIf { it >= 0 }?.let { gi -> channels.indexOfFirst { it.id == c.visChannels[gi].id }.takeIf { it >= 0 } }
            if (target != null) index = target
            digits = ""
        }
    }
    LaunchedEffect(showList) {
        if (showList) { delay(80); runCatching { listFr.requestFocus() } } else { delay(30); runCatching { rootFr.requestFocus() } }
    }

    var recDlg by remember { mutableStateOf(false) }
    if (recDlg && ch != null) RecordChannelDialog(ch) { recDlg = false }
    BackHandler {
        when {
            showList -> showList = false
            showInfo -> showInfo = false
            else -> nav.back()
        }
    }

    fun move(d: Int) {
        if (channels.isEmpty()) return
        index = (index + d + channels.size) % channels.size
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFr)
            // Celular/tableta: tocar abre la lista; deslizar arriba/abajo cambia de canal
            .pointerInput(Unit) { detectTapGestures(onTap = { if (live.paused) live.restart() else if (!showList) showList = true }) }
            .pointerInput(Unit) {
                var acc = 0f
                detectVerticalDragGestures(
                    onDragEnd = { if (acc < -90f) move(1) else if (acc > 90f) move(-1); acc = 0f },
                ) { _, d -> acc += d }
            }
            .onKeyEvent { e ->
                if (showList || e.type != KeyEventType.KeyDown) return@onKeyEvent false
                if (live.paused && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.MediaPlayPause || e.key == Key.MediaPlay)) {
                    live.restart(); return@onKeyEvent true
                }
                when (e.key) {
                    Key.DirectionUp, Key.ChannelUp -> { move(if (e.key == Key.ChannelUp) 1 else -1); true }
                    Key.DirectionDown, Key.ChannelDown -> { move(if (e.key == Key.ChannelDown) -1 else 1); true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.DirectionLeft -> { showList = true; true }
                    Key.DirectionRight, Key.Info, Key.Menu -> { showInfo = !showInfo; infoTick++; true }
                    else -> {
                        val code = e.key.nativeKeyCode
                        if (code in AKeyEvent.KEYCODE_0..AKeyEvent.KEYCODE_9) {
                            digits = (digits + (code - AKeyEvent.KEYCODE_0)).takeLast(4); true
                        } else false
                    }
                }
            }
            .focusable(),
    ) {
        AndroidView(
            factory = { cx ->
                PlayerView(cx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    this.player = live.player
                    useController = false
                    keepScreenOn = true
                    isFocusable = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if ((!live.ready || live.buffering) && error == null && !live.paused) Spinner(Modifier.align(Alignment.Center), 48.dp)
        if (live.paused && error == null) {
            Text(if (DeviceUi.isTv) "En pausa. Presiona OK para seguir viendo." else "En pausa. Toca la pantalla para seguir viendo.", color = Color.White, fontSize = 16.sp,
                modifier = Modifier.align(Alignment.Center).background(Color(0xE6101010), RoundedCornerShape(12.dp)).padding(24.dp))
        }

        if (digits.isNotEmpty()) {
            Text(digits, color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).padding(32.dp).background(Color(0xAA000000), RoundedCornerShape(10.dp)).padding(horizontal = 18.dp, vertical = 6.dp))
        }

        // Banner con el canal y la guía
        AnimatedVisibility(showInfo && ch != null && !showList, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            if (ch != null) LiveBanner(ch, c.liveCatName[ch.cat].orEmpty(), ch.id in favs)
        }

        // Lista de canales lateral
        AnimatedVisibility(showList, Modifier.align(Alignment.CenterStart), enter = slideInHorizontally { -it } + fadeIn(), exit = slideOutHorizontally { -it } + fadeOut()) {
            val listState = rememberLazyListState(initialFirstVisibleItemIndex = (index - 3).coerceAtLeast(0))
            Column(Modifier.width(430.dp).fillMaxHeight().background(Brush.horizontalGradient(listOf(Color(0xF2050608), Color(0xCC050608))))) {
                if (ch != null) ActionButton("Grabar este canal", { recDlg = true }, Modifier.padding(start = 16.dp, top = 16.dp), icon = androidx.compose.material.icons.Icons.Filled.FiberManualRecord)
                Text("Canales · Mantén OK para favorito", color = PLow, fontSize = 12.sp, modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 6.dp))
                LazyColumn(state = listState, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(channels, key = { _, k -> k.id }) { i, k ->
                        ChannelRow(
                            k, k.id in favs,
                            if (i == index) Modifier.focusRequester(listFr) else Modifier,
                            selected = i == index,
                            onLongClick = { Library.toggleFavChannel(k.id) },
                        ) {
                            // El mismo canal, si estaba caído: vuelve a intentarlo
                            if (i == index && live.failed) live.restart()
                            index = i; showList = false
                        }
                    }
                }
            }
        }

        // Celular/tableta: botón para regresar (aparece al tocar la pantalla)
        AnimatedVisibility(showList || showInfo || error != null, Modifier.align(Alignment.TopEnd), enter = fadeIn(), exit = fadeOut()) {
            TouchBack({ nav.back() }, Modifier.padding(16.dp))
        }

        error?.let { msg ->
            Column(Modifier.align(Alignment.Center).background(Color(0xE6101010), RoundedCornerShape(12.dp)).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(ch?.name.orEmpty(), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(msg, color = PMid, fontSize = 14.sp)
                Text("Cambia de canal con ▲ ▼ o abre la lista con OK.", color = PLow, fontSize = 12.sp)
            }
        }
    }
    LaunchedEffect(Unit) { delay(50); runCatching { rootFr.requestFocus() } }
}

@Composable
private fun LiveBanner(ch: Channel, catName: String, fav: Boolean) {
    val epg = rememberEpg(ch, 0)
    Box(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF0000000)))).padding(start = 40.dp, end = 40.dp, top = 60.dp, bottom = 28.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 120.dp, height = 68.dp).background(Color(0x22FFFFFF), RoundedCornerShape(8.dp)).padding(6.dp), contentAlignment = Alignment.Center) {
                Img(ch.icon, Modifier.fillMaxSize(), ContentScale.Fit)
            }
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ch.num > 0) Text("${ch.num}  ", color = C.Accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(ch.name + if (fav) "  ★" else "", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (catName.isNotBlank()) Text("   $catName", color = PLow, fontSize = 13.sp, maxLines = 1)
                }
                val now = epg.nowPlaying()
                val nxt = epg.upNext()
                if (now != null) {
                    Spacer(Modifier.height(6.dp))
                    Text("Ahora: ${now.title}", color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        ProgressBar(now.progress(), Modifier.width(260.dp), 3.dp)
                        Text("  ${TextUtil.hhmm(now.start)}–${TextUtil.hhmm(now.end)}", color = PLow, fontSize = 12.sp)
                    }
                } else if (nxt == null) {
                    Text("Sin guía de programación", color = PLow, fontSize = 13.sp)
                }
                if (nxt != null) Text("Después (${TextUtil.hhmm(nxt.start)}): ${nxt.title}", color = PMid, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("▲▼ cambiar · OK lista · ▶ info", color = PLow, fontSize = 12.sp)
                Text("Números: ir a canal", color = PLow, fontSize = 12.sp)
            }
        }
    }
}

/** Formatos a probar para canales en vivo, en orden. */
fun liveFormats(): List<String> = when (Prefs.liveFormat) {
    "ts" -> listOf("ts", "m3u8")
    "m3u8" -> listOf("m3u8", "ts")
    else -> {
        val allowed = Prefs.serverFormats
        if (allowed.isNotEmpty() && "ts" !in allowed && "m3u8" in allowed) listOf("m3u8", "ts") else listOf("ts", "m3u8")
    }
}

fun liveMediaItem(ch: Channel, tryN: Int = 0): MediaItem? {
    val x = Repo.xtream() ?: return null
    val fmts = liveFormats()
    val fmt = fmts[tryN % fmts.size]
    return MediaItem.Builder().setUri(x.liveUrl(ch.id, fmt)).apply { if (fmt == "m3u8") setMimeType(MimeTypes.APPLICATION_M3U8) }.build()
}

/** Video pequeño (vista previa o cuadro de pantalla múltiple). */
@Composable
fun MiniVideo(player: ExoPlayer, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { cx ->
            (android.view.LayoutInflater.from(cx).inflate(com.mauricio.cinecasa.R.layout.texture_player, null) as PlayerView).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                this.player = player
            }
        },
        update = { it.player = player },
        modifier = modifier,
    )
}
