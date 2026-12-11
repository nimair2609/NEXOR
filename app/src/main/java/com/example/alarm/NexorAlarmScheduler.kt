package com.example.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.MainActivity
import com.example.data.local.entity.ScheduledReminderEntity
import com.example.data.repository.AlarmReminderRepository
import com.example.receiver.NexorAlarmReceiver

data class AlarmScheduleResult(
    val scheduled: Boolean,
    val exactAlarmUsed: Boolean,
    val exactPermissionGranted: Boolean,
    val message: String
)

/**
 * Schedules, cancels, and re-registers Room-persisted [ScheduledReminderEntity] items with Android
 * [AlarmManager], honestly checking `canScheduleExactAlarms()` on Android 12+ and falling back
 * to `setAndAllowWhileIdle` if exact-alarm special access hasn't been granted yet.
 */
class NexorAlarmScheduler(private val context: Context) {

    companion object {
        private const val TAG = "NexorAlarmScheduler"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_REMINDER_TITLE = "extra_reminder_title"
        const val EXTRA_REMINDER_KIND = "extra_reminder_kind"
    }

    fun canScheduleExactAlarms(): Boolean {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                am.canScheduleExactAlarms()
            } catch (_: Exception) {
                false
            }
        } else {
            true
        }
    }

    fun schedule(entity: ScheduledReminderEntity): AlarmScheduleResult {
        if (!entity.isEnabled) {
            cancel(entity)
            return AlarmScheduleResult(
                scheduled = false,
                exactAlarmUsed = false,
                exactPermissionGranted = canScheduleExactAlarms(),
                message = "Reminder is disabled."
            )
        }
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return AlarmScheduleResult(false, false, false, "AlarmManager service unavailable.")

        val fireIntent = Intent(context, NexorAlarmReceiver::class.java).apply {
            action = NexorAlarmReceiver.ACTION_FIRE_ALARM_REMINDER
            putExtra(EXTRA_REMINDER_ID, entity.id)
            putExtra(EXTRA_REMINDER_TITLE, entity.title)
            putExtra(EXTRA_REMINDER_KIND, entity.kind)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            entity.requestCode,
            fireIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val exactGranted = canScheduleExactAlarms()
        val triggerAt = entity.triggerAtMillis.coerceAtLeast(System.currentTimeMillis() + 1_000L)

        return try {
            if (exactGranted) {
                if (entity.kind == "ALARM") {
                    val showIntent = PendingIntent.getActivity(
                        context,
                        entity.requestCode + 100_000,
                        Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    am.setAlarmClock(
                        AlarmManager.AlarmClockInfo(triggerAt, showIntent),
                        pendingIntent
                    )
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                } else {
                    am.setExact(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                }
                AlarmScheduleResult(
                    scheduled = true,
                    exactAlarmUsed = true,
                    exactPermissionGranted = true,
                    message = "Scheduled exact ${entity.kind.lowercase()} \"${entity.title}\" for ${NaturalTimeParser.formatTimestamp(triggerAt)}, Boss."
                )
            } else {
                // Honest fallback when Android 12+ Exact Alarm permission is not yet granted
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                } else {
                    am.set(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                }
                AlarmScheduleResult(
                    scheduled = true,
                    exactAlarmUsed = false,
                    exactPermissionGranted = false,
                    message = "Saved ${entity.kind.lowercase()} \"${entity.title}\" for ${NaturalTimeParser.formatTimestamp(triggerAt)} (inexact timing because Exact Alarms permission is off — allow it in Permission & Privacy Center for minute-exact delivery)."
                )
            }
        } catch (se: SecurityException) {
            Log.w(TAG, "Exact alarm blocked, using setAndAllowWhileIdle: ${se.message}")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
            AlarmScheduleResult(
                scheduled = true,
                exactAlarmUsed = false,
                exactPermissionGranted = false,
                message = "Saved ${entity.kind.lowercase()} \"${entity.title}\" using standard scheduling (grant Exact Alarms in Permission & Privacy Center for exact timing)."
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule alarm/reminder: ${e.message}", e)
            AlarmScheduleResult(
                scheduled = false,
                exactAlarmUsed = false,
                exactPermissionGranted = exactGranted,
                message = "Saved in database, but Android AlarmManager threw an error: ${e.message}"
            )
        }
    }

    fun cancel(entity: ScheduledReminderEntity) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val fireIntent = Intent(context, NexorAlarmReceiver::class.java).apply {
            action = NexorAlarmReceiver.ACTION_FIRE_ALARM_REMINDER
        }
        val pi = PendingIntent.getBroadcast(
            context,
            entity.requestCode,
            fireIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        am.cancel(pi)
        pi.cancel()
    }

    suspend fun rescheduleAllEnabled(repository: AlarmReminderRepository): Int {
        val upcoming = repository.getEnabledUpcoming(System.currentTimeMillis() - 60_000L)
        var count = 0
        upcoming.forEach { entity ->
            if (schedule(entity).scheduled) count++
        }
        return count
    }
}
