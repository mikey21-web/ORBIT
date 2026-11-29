package com.orbit.assistant.cap.phone.a11y

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.SystemAction
import com.orbit.assistant.core.screen.uistate.SystemActionResult
import java.util.TimeZone

/**
 * \u7528\u5b89\u5353\u516c\u5f00\u7684 CalendarContract \u5728 App \u8fdb\u7a0b\u91cc\u5199\u65e5\u7a0b\u3002\u53ea\u9009\u7cfb\u7edf\u62a5\u544a\u7684\u53ef\u89c1\u3001\u53ef\u5199\u65e5\u5386\uff0c
 * \u4e0d\u8bfb\u5df2\u6709\u65e5\u7a0b\uff1b\u4e0d\u5f39\u6743\u9650\u6846\uff0c\u4e5f\u4e0d\u4f7f\u7528 shell \u6216\u5382\u5546\u63a5\u53e3\u3002\u6240\u6709\u64cd\u4f5c\u4e00\u6b21 applyBatch \u63d0\u4ea4\u3002
 */
internal object CalendarBulkWriter {
    fun insert(context: Context, events: List<SystemAction.AddCalendarEvent>): SystemActionResult {
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED
        ) return failed("calendar_permission_required")

        val resolver = context.contentResolver
        val calendarId = try {
            writableCalendar(context)
        } catch (_: SecurityException) {
            return failed("calendar_permission_required")
        } catch (_: RuntimeException) {
            return failed("calendar_unavailable")
        } ?: return failed("no_writable_calendar")

        val zone = TimeZone.getDefault().id
        val operations = events.map { event ->
            ContentProviderOperation.newInsert(CalendarContract.Events.CONTENT_URI)
                .withValue(CalendarContract.Events.CALENDAR_ID, calendarId)
                .withValue(CalendarContract.Events.TITLE, event.title)
                .withValue(CalendarContract.Events.DTSTART, event.beginMs)
                .withValue(
                    CalendarContract.Events.DTEND,
                    event.endMs ?: event.beginMs + if (event.allDay) DAY_MS else HOUR_MS,
                )
                .withValue(CalendarContract.Events.ALL_DAY, if (event.allDay) 1 else 0)
                .withValue(CalendarContract.Events.EVENT_TIMEZONE, if (event.allDay) UTC else zone)
                .withValue(CalendarContract.Events.EVENT_LOCATION, event.location)
                .withValue(CalendarContract.Events.DESCRIPTION, event.description)
                .build()
        }
        val uris = try {
            resolver.applyBatch(CalendarContract.AUTHORITY, ArrayList(operations)).map { it.uri?.toString() }
        } catch (_: Exception) {
            // \u63d0\u4f9b\u65b9\u53ef\u80fd\u5df2\u63d0\u4ea4\u524d\u51e0\u6761\uff1b\u8fd9\u91cc\u65e2\u4e0d\u80fd\u62a5\u96f6\u5199\u5165\uff0c\u4e5f\u4e0d\u80fd\u8ba9\u4e0a\u5c42\u81ea\u52a8\u91cd\u5199\u6574\u6279\u3002
            return failed("calendar_write_unconfirmed")
        }
        if (uris.size != events.size || uris.any { it == null || !validEventUri(it) }) {
            return failed("calendar_write_unconfirmed")
        }
        return SystemActionResult(ActionResult.Ok(), eventUris = uris.filterNotNull())
    }

    private fun writableCalendar(context: Context): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE,
        )
        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}"
        val order = "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars._ID} ASC"
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI, projection, selection, null, order,
        )?.use { cursor ->
            val id = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
            val visible = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.VISIBLE)
            while (cursor.moveToNext()) {
                if (cursor.getInt(visible) != 0) return cursor.getLong(id)
            }
        }
        return null
    }

    private fun validEventUri(uri: String): Boolean = runCatching {
        ContentUris.parseId(android.net.Uri.parse(uri)) > 0
    }.getOrDefault(false)

    private fun failed(reason: String) = SystemActionResult(ActionResult.Failed(reason))

    private const val UTC = "UTC"
    private const val HOUR_MS = 3_600_000L
    private const val DAY_MS = 24 * HOUR_MS
}
