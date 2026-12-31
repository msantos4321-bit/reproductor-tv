package com.mauricio.cinecasa.ui

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.mauricio.cinecasa.data.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Por qué se detuvo un canal en vivo: de eso depende cuánto esperar antes de volver a intentar. */
enum class LiveCut {
    /** Se cortó la red o el servidor cerró la conexión. */
    SIGNAL,
    /** El proveedor dice que no hay lugar: a veces todavía no suelta la conexión anterior de este mismo aparato. */
    BUSY,
    /** Lo demás (formato, video que no existe): solo vale la pena probar el otro formato. */
    OTHER,
}

/** Reglas de reintento de TODOS los canales en vivo (pantalla completa, múltiple y vistas previas). */
class LiveRetry {
    /** Intentos seguidos sin haberse visto bien. */
    var tries = 0
        private set
    /** Qué formato toca probar (ver [liveFormats]). */
    var format = 0
        private set
    private var played = false
    private var steady = 0

    /** Canal nuevo: todo desde cero. */
    fun reset() { tries = 0; format = 0; played = false; steady = 0 }

    fun onReady() { played = true }

    /** Se llama cada segundo. Los intentos vuelven a cero solo tras 10 s viéndose bien, para no caer en un ciclo. */
    fun tick(playing: Boolean) {
        steady = if (playing) steady + 1 else 0
        if (steady >= 10) tries = 0
    }

    /** Cuánto esperar (ms) antes del siguiente intento; null = ya no insistir. */
    fun next(cut: LiveCut): Long? {
        steady = 0
        val max = when (cut) { LiveCut.SIGNAL -> 6; LiveCut.BUSY -> 4; LiveCut.OTHER -> 2 }
        if (tries >= max) return null
        tries++
        // Si este formato ya se estaba viendo, el corte no es culpa del formato
        if (!(played && cut == LiveCut.SIGNAL)) format++
        played = false
        return when (cut) {
            LiveCut.SIGNAL -> if (tries == 1) 300L else 1500L * (tries - 1)
            LiveCut.BUSY -> 1000L * tries
            LiveCut.OTHER -> 0L
        }
    }
}

fun liveCut(e: PlaybackException): LiveCut = when {
    httpCode(e) in setOf(401, 403, 458, 509) -> LiveCut.BUSY
    retryable(e) -> LiveCut.SIGNAL
    else -> LiveCut.OTHER
}

/**
 * Un canal en vivo dentro de un reproductor: lo abre, lo reconecta si se corta y avisa cuando ya no se pudo.
 * Lo usan la pantalla completa, la pantalla múltiple y las vistas previas.
 */
@OptIn(UnstableApi::class)
class LiveSession(val player: ExoPlayer, private val scope: CoroutineScope) : Player.Listener {
    var channel by mutableStateOf<Channel?>(null)
        private set
    /** Ya hay imagen (false mientras abre o reconecta). */
    var ready by mutableStateOf(false)
        private set
    var buffering by mutableStateOf(false)
        private set
    /** Ya no se pudo. [error] trae el motivo; es null si solo se cortó la señal. */
    var failed by mutableStateOf(false)
        private set
    var error: PlaybackException? = null
        private set
    /** Otra app tomó el sonido o se quitaron los audífonos. */
    var paused by mutableStateOf(false)
        private set

    private val retry = LiveRetry()
    private var job: Job? = null
    private var asleep = false

    init {
        player.addListener(this)
        scope.launch { while (isActive) { delay(1000); retry.tick(player.isPlaying) } }
    }

    fun play(ch: Channel) {
        channel = ch
        retry.reset()
        open()
    }

    /** Vuelve a intentar desde cero (o sigue después de una pausa). */
    fun restart() { channel?.let { play(it) } }

    fun stop() {
        job?.cancel()
        channel = null; ready = false; failed = false; error = null; paused = false
        player.stop()
        player.clearMediaItems()
    }

    /** La app se fue al fondo: suelta la conexión para no gastar una pantalla de la cuenta ni seguir sonando. */
    fun sleep() { asleep = true; job?.cancel(); player.stop() }
    fun wake() { asleep = false; restart() }

    fun release() { job?.cancel(); player.removeListener(this); player.release() }

    private fun open() {
        job?.cancel()
        ready = false; failed = false; error = null; paused = false
        if (asleep) return
        val mi = channel?.let { liveMediaItem(it, retry.format) } ?: return
        buffering = true
        player.setMediaItem(mi)
        player.prepare()
        player.playWhenReady = true
    }

    private fun again(cut: LiveCut, e: PlaybackException?) {
        if (channel == null || asleep) return
        ready = false
        val wait = retry.next(cut)
        if (wait == null) { error = e; failed = true; return }
        job?.cancel()
        job = scope.launch { delay(wait); open() }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        buffering = playbackState == Player.STATE_BUFFERING
        when (playbackState) {
            Player.STATE_READY -> { ready = true; failed = false; error = null; retry.onReady() }
            // Un canal en vivo no «termina»: el servidor cerró la conexión sin avisar error
            Player.STATE_ENDED -> again(LiveCut.SIGNAL, null)
            else -> {}
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        if (channel == null || asleep) return
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && retry.next(LiveCut.SIGNAL) != null) {
            // Se quedó atrás de la transmisión: regresa al directo sin volver a abrir todo
            player.seekToDefaultPosition()
            player.prepare()
            return
        }
        again(liveCut(error), error)
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        paused = !playWhenReady && !asleep &&
            (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS || reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
    }
}

/** Crea la sesión, la suelta al salir y la detiene mientras la app no está a la vista. */
@Composable
fun rememberLiveSession(main: Boolean = false, muted: Boolean = false): LiveSession {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = remember { LiveSession(buildPlayer(ctx, live = true, main = main).apply { if (muted) volume = 0f }, scope) }
    DisposableEffect(Unit) { onDispose { s.release() } }
    PauseInBackground(onStop = { s.sleep() }, onStart = { s.wake() })
    return s
}

/** Avisa cuando la app deja de verse (botón Inicio, otra app, pantalla apagada) y cuando regresa. */
@Composable
fun PauseInBackground(onStop: () -> Unit, onStart: () -> Unit) {
    @Suppress("DEPRECATION")
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    val stop by rememberUpdatedState(onStop)
    val start by rememberUpdatedState(onStart)
    DisposableEffect(owner) {
        var hidden = false
        val o = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) { hidden = true; stop() }
            else if (e == Lifecycle.Event.ON_START && hidden) { hidden = false; start() }
        }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
}
