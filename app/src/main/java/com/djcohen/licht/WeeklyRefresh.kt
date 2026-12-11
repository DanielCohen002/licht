package com.djcohen.licht

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.quicksettings.TileService
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Once a week, Friday 00:01 (phone time): re-read the location and refresh the Quick Settings tiles. */
object WeeklyRefresh {
    private fun pending(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 0, Intent(ctx, Receiver::class.java).setAction("com.djcohen.licht.WEEKLY"),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Sets the next Friday 00:01 alarm, replacing any earlier one. */
    fun schedule(ctx: Context) {
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        var next = now.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)).withHour(0).withMinute(1).withSecond(0).withNano(0)
        if (!next.isAfter(now)) next = next.plusWeeks(1)
        val at = next.atZone(zone).toInstant().toEpochMilli()
        ctx.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(ctx))
    }

    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val app = context.applicationContext
            schedule(app)   // next week's alarm first, so a failure below never stops the cycle
            if (intent.action != "com.djcohen.licht.WEEKLY") return
            val result = goAsync()
            Thread {
                try {
                    Loc.refresh(app)
                    Weeks.load(app, Weeks.targetFriday(app), true)
                } catch (e: Exception) { /* tiles still refresh from cache below */ }
                for (c in listOf(LichtTileService::class.java, LichtMiniTileService::class.java)) {
                    try { TileService.requestListeningState(app, ComponentName(app, c)) } catch (e: Exception) { }
                }
                result.finish()
            }.start()
        }
    }
}
