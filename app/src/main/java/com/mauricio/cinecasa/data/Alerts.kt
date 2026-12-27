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
/** [at] = cuándo avisar; [event] = cuándo empieza; sin hora confirmada, [timed] es falso. */
data class Alert(val id: String, val title: String, val at: Long, val event: Long, val timed: Boolean, val shown: Boolean = false)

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
                Alert(it.optString("id"), it.optString("t"), it.optLong("at"), it.optLong("ev"), it.optBoolean("timed"), it.optBoolean("shown"))
            }
        } catch (_: Exception) { emptyList() }
        // Lo que ya pasó no estorba
        val now = System.currentTimeMillis()
        save(_list.value.filter { it.event > now - 6 * 3600_000L })
        _list.value.filter { !it.shown && it.event > now }.forEach { schedule(it) }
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

    fun text(a: Alert): String = if (!a.timed) "Es hoy (hora por confirmar)" else "Empieza a las ${TextUtil.hhmm(a.event)}"

    private fun sp(c: Context) = c.getSharedPreferences("avisos_app", Context.MODE_PRIVATE)

    private fun save(l: List<Alert>) {
        _list.value = l
        val c = app ?: return
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("id", it.id).put("t", it.title).put("at", it.at).put("ev", it.event).put("timed", it.timed).put("shown", it.shown)) }
        sp(c).edit().putString("list", a.toString()).apply()
    }

    private fun pending(c: Context, id: String): PendingIntent = PendingIntent.getBroadcast(
        c, id.hashCode(), Intent(c, AlertReceiver::class.java).setAction(ACTION).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun schedule(a: Alert) {
        val c = app ?: return
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.at, pending(c, a.id))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.at, pending(c, a.id))
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.at, pending(c, a.id))
        }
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
        b.setSmallIcon(com.mauricio.cinecasa.R.mipmap.ic_launcher).setContentTitle(a.title).setContentText(text(a)).setAutoCancel(true)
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
        val a = Alerts.list.value.firstOrNull { it.id == intent.getStringExtra("id") } ?: return
        Alerts.post(ctx, a)
    }
}
