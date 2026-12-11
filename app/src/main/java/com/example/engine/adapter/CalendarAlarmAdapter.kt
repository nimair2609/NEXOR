package com.example.engine.adapter

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.example.data.repository.NoteRepository
import com.example.engine.control.PhoneControlEngine
import com.example.engine.task.AdapterExecutionOutput
import com.example.engine.task.ExecutionAdapter
import com.example.engine.task.TaskExecutionContext
import com.example.engine.task.TaskVerificationStatus
import com.example.engine.task.VerificationOutcome
import java.util.Calendar
import java.util.TimeZone

class CalendarAlarmAdapter(
    private val context: Context,
    private val phoneControl: PhoneControlEngine,
    private val noteRepository: NoteRepository
) : ExecutionAdapter {

    override val adapterName: String = "CalendarAlarmAdapter"

    override suspend fun execute(
        capabilityId: String,
        params: Map<String, String>,
        context: TaskExecutionContext
    ): AdapterExecutionOutput {
        return when (capabilityId) {
            "calendar.get_agenda" -> {
                val dayHint = (params["dayHint"] ?: params["day_hint"] ?: "TODAY").uppercase()
                val items = noteRepository.getNotesSnapshot()
                val (ok, msg) = phoneControl.getAgendaSummary(dayHint, items)
                AdapterExecutionOutput(
                    dispatched = ok,
                    message = msg,
                    outputData = mapOf("dayHint" to dayHint, "agenda" to msg),
                    alreadyVerifiedStatus = if (ok) TaskVerificationStatus.VERIFIED_SUCCESS else TaskVerificationStatus.BLOCKED_PERMISSION
                )
            }

            "calendar.open" -> {
                val (ok, msg) = phoneControl.openCalendarApp()
                AdapterExecutionOutput(
                    dispatched = ok,
                    isManualHandoff = ok,
                    message = msg
                )
            }

            "calendar.create_event", "calendar.create_reminder" -> executeCreateCalendarOrReminder(params)

            "alarm.set" -> {
                val hour = params["hour"]?.toIntOrNull()
                val minute = params["minute"]?.toIntOrNull() ?: 0
                val label = params["label"]?.takeIf { it.isNotBlank() } ?: "NEXOR Alarm"
                if (hour == null || hour !in 0..23 || minute !in 0..59) {
                    return AdapterExecutionOutput(
                        dispatched = false,
                        message = "Please provide a valid time (hour and minute) for the alarm, Boss."
                    )
                }
                val (ok, msg) = phoneControl.setAlarm(hour, minute, label)
                AdapterExecutionOutput(
                    dispatched = ok,
                    isManualHandoff = ok,
                    message = if (ok) "Opened your Clock app to set an alarm for %02d:%02d ($label), Boss.".format(hour, minute) else msg,
                    outputData = mapOf("hour" to hour.toString(), "minute" to minute.toString())
                )
            }

            "alarm.show" -> {
                val (ok, msg) = phoneControl.showAlarms()
                AdapterExecutionOutput(dispatched = ok, isManualHandoff = ok, message = msg)
            }

            "alarm.set_timer" -> {
                val seconds = params["seconds"]?.toIntOrNull()
                val label = params["label"]?.takeIf { it.isNotBlank() } ?: "NEXOR Timer"
                if (seconds == null || seconds <= 0) {
                    return AdapterExecutionOutput(dispatched = false, message = "Please tell me how long to set the timer for, Boss.")
                }
                val (ok, msg) = phoneControl.setTimer(seconds, label)
                AdapterExecutionOutput(
                    dispatched = ok,
                    isManualHandoff = ok,
                    message = msg,
                    outputData = mapOf("seconds" to seconds.toString())
                )
            }

            else -> AdapterExecutionOutput(dispatched = false, message = "Unsupported calendar/alarm capability: $capabilityId")
        }
    }

    override suspend fun verify(
        capabilityId: String,
        params: Map<String, String>,
        output: AdapterExecutionOutput,
        context: TaskExecutionContext
    ): VerificationOutcome {
        if (!output.dispatched) {
            return VerificationOutcome(
                status = if (output.missingPermission != null) TaskVerificationStatus.BLOCKED_PERMISSION else TaskVerificationStatus.VERIFIED_FAILED,
                evidence = output.message
            )
        }

        return when (capabilityId) {
            "calendar.create_event", "calendar.create_reminder" -> {
                val eventId = output.outputData["calendarEventId"]?.toLongOrNull()
                if (eventId != null && hasWriteCalendarPermission()) {
                    val existsInCalendar = queryEventExists(eventId)
                    VerificationOutcome(
                        status = if (existsInCalendar) TaskVerificationStatus.VERIFIED_SUCCESS else TaskVerificationStatus.UNVERIFIED,
                        evidence = if (existsInCalendar) {
                            "Verified event ID $eventId exists in Android CalendarContract."
                        } else {
                            "Saved locally in NEXOR planner; Calendar provider verification pending."
                        }
                    )
                } else {
                    VerificationOutcome(
                        status = TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF,
                        evidence = "Saved reminder in NEXOR planner and handed off Android Calendar insert UI (confirm save on screen if needed)."
                    )
                }
            }

            "alarm.set", "alarm.show", "alarm.set_timer", "calendar.open" -> VerificationOutcome(
                status = TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF,
                evidence = "Opened Android Clock/Calendar screen."
            )

            else -> VerificationOutcome(
                status = output.alreadyVerifiedStatus ?: TaskVerificationStatus.VERIFIED_SUCCESS,
                evidence = output.message
            )
        }
    }

    @SuppressLint("Range")
    private suspend fun executeCreateCalendarOrReminder(params: Map<String, String>): AdapterExecutionOutput {
        val title = (params["title"] ?: params["content"]).orEmpty().trim()
        if (title.isBlank()) {
            return AdapterExecutionOutput(dispatched = false, message = "Reminder or event title cannot be empty.")
        }
        val timeHint = (params["timeHint"] ?: params["time_hint"] ?: params["description"]).orEmpty().trim()
        val noteId = noteRepository.saveNote(
            title = title.take(50),
            content = if (timeHint.isNotBlank()) "$title ($timeHint)" else title,
            tag = "REMINDER"
        )

        val startMillis = params["startTimeMs"]?.toLongOrNull() ?: parseApproximateStartMillis(timeHint)
        if (hasWriteCalendarPermission() && startMillis != null) {
            val calendarId = findPrimaryWritableCalendarId()
            if (calendarId != null) {
                return try {
                    val endMillis = startMillis + 60 * 60 * 1000L
                    val values = ContentValues().apply {
                        put(CalendarContract.Events.DTSTART, startMillis)
                        put(CalendarContract.Events.DTEND, endMillis)
                        put(CalendarContract.Events.TITLE, title)
                        put(CalendarContract.Events.DESCRIPTION, timeHint.ifBlank { "Scheduled by NEXOR" })
                        put(CalendarContract.Events.CALENDAR_ID, calendarId)
                        put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                    }
                    val insertedUri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                    val eventId = insertedUri?.lastPathSegment?.toLongOrNull()
                    if (eventId != null) {
                        return AdapterExecutionOutput(
                            dispatched = true,
                            message = "Saved \"$title\" to your NEXOR planner and Android Calendar, Boss.",
                            outputData = mapOf(
                                "noteId" to noteId.toString(),
                                "calendarEventId" to eventId.toString()
                            )
                        )
                    }
                    AdapterExecutionOutput(
                        dispatched = true,
                        isManualHandoff = true,
                        message = "Saved \"$title\" to NEXOR planner, opening Calendar UI.",
                        outputData = mapOf("noteId" to noteId.toString())
                    )
                } catch (_: Exception) {
                    val (_, msg) = phoneControl.createCalendarReminder(title, timeHint)
                    AdapterExecutionOutput(
                        dispatched = true,
                        isManualHandoff = true,
                        message = msg,
                        outputData = mapOf("noteId" to noteId.toString())
                    )
                }
            }
        }

        val (ok, msg) = phoneControl.createCalendarReminder(title, timeHint)
        return AdapterExecutionOutput(
            dispatched = ok,
            isManualHandoff = true,
            message = msg,
            outputData = mapOf("noteId" to noteId.toString())
        )
    }

    private fun hasWriteCalendarPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("Range")
    private fun findPrimaryWritableCalendarId(): Long? {
        return try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY),
                "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
                arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
                null
            )?.use { cursor ->
                var fallbackId: Long? = null
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(cursor.getColumnIndex(CalendarContract.Calendars._ID))
                    val primary = cursor.getInt(cursor.getColumnIndex(CalendarContract.Calendars.IS_PRIMARY)) == 1
                    if (primary) return id
                    if (fallbackId == null) fallbackId = id
                }
                fallbackId
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryEventExists(eventId: Long): Boolean {
        return try {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.query(uri, arrayOf(CalendarContract.Events._ID), null, null, null)?.use {
                it.moveToFirst()
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun parseApproximateStartMillis(hint: String): Long? {
        val lower = hint.lowercase()
        val timeMatch = Regex("\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b").find(lower) ?: return null
        var hour = timeMatch.groupValues[1].toIntOrNull() ?: return null
        val minute = timeMatch.groupValues[2].toIntOrNull() ?: 0
        val mer = timeMatch.groupValues[3]
        if (mer == "pm" && hour in 1..11) hour += 12
        if (mer == "am" && hour == 12) hour = 0
        if (hour !in 0..23 || minute !in 0..59) return null

        val cal = Calendar.getInstance()
        if (lower.contains("tomorrow") || lower.contains("kal")) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
