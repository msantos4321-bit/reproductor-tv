package com.mauricio.cinecasa.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

// ======================================================================
// «Avisarme»: avisos de este aparato (peleas y programas de la guía)
// ======================================================================
/** [at] = cuándo avisar; [event] = cuándo empieza; sin hora confirmada, [timed] es falso.
 *  [posted] = ya salió la notificación (no se vuelve a programar); [shown] = ya se vio dentro de la app. */
data class Alert(
    val id: String, val title: String, val at: Long, val event: Long, val timed: Boolean,
    val shown: Boolean = false, val posted: Boolean = false,
)

object Alerts {
    private const val CHANNEL = "avisos"
    const val ACTION = "com.mauricio.cinecasa.AVISAR"
    private var app: Context? = null
    private val _list = MutableStateFlow<List<Alert>>(emptyList())
    val list: StateFlow<List<Alert>> get() = _list

    /** 30 minutos antes; si no hay hora, ese día a las 5 de la tarde. */
    fun alertTime(event: Long, timed: Boolean): Long = if (timed) event - 30 * 60_000L else Calendar.getInstance().apply {
        timeInMillis = event
        set(Calendar.HOUR_OF_DAY, 17); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Synchronized
    fun init(ctx: Context) {
        val c = ctx.applicationContext
        app = c
        _list.value = try {
            val a = JSONArray(sp(c).getString("list", "[]"))
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                Alert(it.optString("id"), it.optString("t"), it.optLong("at"), it.optLong("ev"), it.optBoolean("timed"), it.optBoolean("shown"), it.optBoolean("posted"))
            }
        } catch (_: Exception) { emptyList() }
        // Lo que ya pasó no estorba
        val now = System.currentTimeMillis()
        save(_list.value.filter { it.event > now - 6 * 3600_000L })
        _list.value.filter { !it.shown && !it.posted && it.event > now }.forEach { a ->
            // Si la hora ya pasó (aparato apagado), se avisa una sola vez; volver a programarla sonaría en ciclo
            if (a.at > now) schedule(a) else claim(a.id)?.let { post(c, it) }
        }
    }

    /** Aparta el aviso para enseñarlo: quien lo recibe es el único que lo notifica. Null si ya salió o ya se vio. */
    @Synchronized
    internal fun claim(id: String): Alert? {
        val a = _list.value.firstOrNull { it.id == id && !it.posted && !it.shown } ?: return null
        cancel(id)
        // Se guarda antes de avisar y en el momento: el sistema puede cerrar la app en cuanto termine
        save(_list.value.map { if (it.id == id) it.copy(posted = true) else it }, now = true)
        return a
    }

    fun has(id: String) = _list.value.any { it.id == id }

    /** Falso si ya no hay tiempo de avisar (el evento ya empezó o el aviso ya habría salido). */
    @Synchronized
    fun add(id: String, title: String, event: Long, timed: Boolean, now: Long = System.currentTimeMillis()): Boolean {
        val at = alertTime(event, timed)
        if (event <= now || (!timed && at <= now)) return false
        val a = Alert(id, title, maxOf(at, now + 5_000), event, timed)
        save(_list.value.filterNot { it.id == id } + a)
        schedule(a)
        return true
    }

    @Synchronized
    fun remove(id: String) {
        save(_list.value.filterNot { it.id == id })
        cancel(id)
    }

    /** La fuente movió la fecha: el aviso se mueve con ella. */
    @Synchronized
    fun move(id: String, event: Long, timed: Boolean) {
        val a = _list.value.firstOrNull { it.id == id } ?: return
        if (a.event != event || a.timed != timed) add(id, a.title, event, timed)
    }

    /** Los que ya tocan y no se han enseñado. */
    fun due(now: Long = System.currentTimeMillis()): List<Alert> = _list.value.filter { !it.shown && it.at <= now && it.event > now - 3 * 3600_000L }

    @Synchronized
    fun markShown(id: String) = save(_list.value.map { if (it.id == id) it.copy(shown = true) else it })

    fun text(a: Alert, now: Long = System.currentTimeMillis()): String =
        if (!a.timed) "Es hoy (hora por confirmar)" else "${if (a.event <= now) "Empezó" else "Empieza"} a las ${TextUtil.hhmm(a.event)}"

    private fun sp(c: Context) = c.getSharedPreferences("avisos_app", Context.MODE_PRIVATE)

    private fun save(l: List<Alert>, now: Boolean = false) {
        _list.value = l
        val c = app ?: return
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("id", it.id).put("t", it.title).put("at", it.at).put("ev", it.event).put("timed", it.timed).put("shown", it.shown).put("posted", it.posted)) }
        sp(c).edit().putString("list", a.toString()).let { if (now) it.commit() else it.apply() }
    }

    private fun pending(c: Context, id: String): PendingIntent = PendingIntent.getBroadcast(
        c, id.hashCode(), Intent(c, AlertReceiver::class.java).setAction(ACTION).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Android 14 no deja alarmas exactas si no se dan en los ajustes del celular. */
    fun exact(): Boolean = Build.VERSION.SDK_INT < 31 ||
        runCatching { (app?.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.canScheduleExactAlarms() == true }.getOrDefault(false)

    /** Sin alarmas exactas Android puede tardarse hasta una hora: se pide media hora antes para que nunca llegue con la pelea empezada. */
    internal fun ringAt(a: Alert, exact: Boolean, now: Long): Long =
        if (exact || !a.timed) a.at else maxOf(a.at - 30 * 60_000L, now + 5_000)

    private fun schedule(a: Alert) {
        val c = app ?: return
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        fun loose() = am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ringAt(a, false, System.currentTimeMillis()), pending(c, a.id))
        try {
            if (exact()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.at, pending(c, a.id)) else loose()
        } catch (_: SecurityException) { loose() }
    }

    private fun cancel(id: String) {
        val c = app ?: return
        runCatching { (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(c, id)) }
    }

    /** Notificación del sistema (las teles no las enseñan: ahí el aviso sale dentro de la app). */
    internal fun post(c: Context, a: Alert) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Avisos", NotificationManager.IMPORTANCE_HIGH))
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName)
            ?: c.packageManager.getLeanbackLaunchIntentForPackage(c.packageName)
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(c, CHANNEL) else android.app.Notification.Builder(c)
        b.setSmallIcon(com.mauricio.cinecasa.R.drawable.ic_aviso).setContentTitle(a.title).setContentText(text(a)).setAutoCancel(true).setOnlyAlertOnce(true)
        if (open != null) b.setContentIntent(PendingIntent.getActivity(c, a.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE))
        // Sin permiso de notificaciones no pasa nada: queda el aviso dentro de la app
        runCatching { nm.notify(a.id.hashCode(), b.build()) }
    }
}

/** Recibe la alarma del aviso; al prender el aparato los vuelve a programar. */
class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Alerts.init(ctx)
        if (intent.action != Alerts.ACTION) return
        Alerts.claim(intent.getStringExtra("id") ?: return)?.let { Alerts.post(ctx, it) }
    }
}
