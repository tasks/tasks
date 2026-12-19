package org.tasks.sync.microsoft

import co.touchlab.kermit.Logger
import org.tasks.data.createDueDate
import org.tasks.data.createHideUntil
import org.tasks.data.isStartPinnedToDueAtNoon
import org.tasks.data.setDueDateAdjustingHideUntil
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.TagData
import org.tasks.data.entity.Task
import org.tasks.date.DateTimeUtils
import org.tasks.sync.microsoft.Tasks.Task.RecurrenceDayOfWeek
import org.tasks.sync.microsoft.Tasks.Task.RecurrenceType
import org.tasks.repeats.ByDay
import org.tasks.repeats.Frequency
import org.tasks.repeats.Recur
import org.tasks.repeats.Weekday
import org.tasks.time.DateTime
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.TimeZone

object MicrosoftConverter {

    private const val TAG = "MicrosoftConverter"
    private const val TYPE_TEXT = "text"
    private const val DATE_TIME_FORMAT = "yyyy-MM-dd'T'HH:mm:ss.SSS0000"
    private const val DATE_TIME_UTC_FORMAT = "yyyy-MM-dd'T'HH:mm:ss.SSS0000'Z'"

    private val LAST_MIDNIGHT_ASSUMED_WEST_OF_UTC: LocalTime = LocalTime.of(10, 0)

    private val DATE_TIME_PARSERS = listOf<(String, ZoneId) -> Instant>(
        { value, zone -> LocalDateTime.parse(value).atZone(zone).toInstant() },
        { value, _ -> ZonedDateTime.parse(value).toInstant() },
        { value, zone -> LocalDate.parse(value).atStartOfDay(zone).toInstant() },
    )

    fun Task.applySubtask(
        parent: Long,
        parentCompletionDate: Long,
        checklistItem: Tasks.Task.ChecklistItem,
    ) {
        this.parent = parent
        title = checklistItem.displayName
        completionDate = if (checklistItem.isChecked) {
            checklistItem.checkedDateTime.parseDateTime()
        } else {
            parentCompletionDate
        }
        creationDate = checklistItem.createdDateTime.parseDateTime()
    }

    fun Task.applyRemote(
        remote: Tasks.Task,
        defaultPriority: Int,
    ) {
        title = remote.title
        notes = remote.body?.content?.takeIf { remote.body.contentType == "text" && it.isNotBlank() }
        priority = when {
            remote.importance == Tasks.Task.Importance.high -> Task.Priority.HIGH
            priority != Task.Priority.HIGH -> priority
            defaultPriority != Task.Priority.HIGH -> defaultPriority
            else -> Task.Priority.NONE
        }
        completionDate = remote.completedDateTime.toLong()
            ?: completionDate.takeIf { it > 0 }
            ?: currentTimeMillis()
        remote.dueDateTime.toDueDate()?.let {
            if (it > 0 && hasDueTime()) {
                val oldDate = DateTimeUtils.newDateTime(dueDate)
                val newDate = DateTimeUtils.newDateTime(it).withTimeOfDay(
                        oldDate.hourOfDay,
                        oldDate.minuteOfHour,
                        oldDate.secondOfMinute,
                )
                setDueDateAdjustingHideUntil(
                        createDueDate(Task.URGENCY_SPECIFIC_DAY_TIME, newDate.millis)
                )
            } else {
                val startDatePinnedToDueDate = dueDate > 0 && hideUntil == dueDate
                // A "Due time" start on an all-day due date is stored as an unmarked local-noon
                // dueDate with hideUntil == dueDate; keep that equality on the new due date
                // Reverses the noon -> midnight cleanup from 44d78d2ba7 only for canonical-noon
                // dues: a start at noon can be a "Due time" start the user chose; the legacy
                // midnight case stays floored
                val startDatePinnedToNoon = isStartPinnedToDueAtNoon(hideUntil, dueDate)
                setDueDateAdjustingHideUntil(createDueDate(Task.URGENCY_SPECIFIC_DAY, it))
                if (startDatePinnedToDueDate) {
                    hideUntil = if (startDatePinnedToNoon) {
                        dueDate
                    } else {
                        createHideUntil(Task.HIDE_UNTIL_DUE, 0)
                    }
                }
            }
        }
        creationDate = remote.createdDateTime.parseDateTime()
        modificationDate = remote.lastModifiedDateTime.parseDateTime()
        recurrence = remote.recurrence?.let { recurrence ->
            val pattern = recurrence.pattern
            val frequency = when (pattern.type) {
                RecurrenceType.daily -> Frequency.DAILY
                RecurrenceType.weekly -> Frequency.WEEKLY
                RecurrenceType.absoluteMonthly -> Frequency.MONTHLY
                RecurrenceType.absoluteYearly -> Frequency.YEARLY
                else -> return@let null
            }
            val byDay = pattern.daysOfWeek.mapNotNull {
                when (it) {
                    RecurrenceDayOfWeek.sunday -> Weekday.SU
                    RecurrenceDayOfWeek.monday -> Weekday.MO
                    RecurrenceDayOfWeek.tuesday -> Weekday.TU
                    RecurrenceDayOfWeek.wednesday -> Weekday.WE
                    RecurrenceDayOfWeek.thursday -> Weekday.TH
                    RecurrenceDayOfWeek.friday -> Weekday.FR
                    RecurrenceDayOfWeek.saturday -> Weekday.SA
                }
            }
            Recur(
                frequency = frequency,
                interval = pattern.interval.takeIf { it > 1 },
                byDay = byDay.map { ByDay(it) },
            ).toString()
        }
        // sync reminders
        // sync files
    }

    fun Task.toRemote(
        caldavTask: CaldavTask,
        tags: List<TagData>,
    ): Tasks.Task {
        return Tasks.Task(
            id = caldavTask.remoteId,
            title = title,
            body = notes?.let {
                Tasks.Task.Body(
                    content = it,
                    contentType = TYPE_TEXT,
                )
            },
            importance = when (priority) {
                Task.Priority.HIGH -> Tasks.Task.Importance.high
                Task.Priority.MEDIUM -> Tasks.Task.Importance.normal
                else -> Tasks.Task.Importance.low
            },
            status = if (isCompleted) {
                Tasks.Task.Status.completed
            } else {
                Tasks.Task.Status.notStarted
            },
            categories = tags.map { it.name!! }.takeIf { it.isNotEmpty() } ?: emptyList(),
            dueDateTime = if (hasDueDate()) {
                Tasks.Task.DateTime(
                        dateTime = DateTime(dueDate).startOfDay().toString(DATE_TIME_FORMAT),
                        timeZone = TimeZone.getDefault().id
                )
            } else if (isRecurring) { // fallback: recurring task must have due date
                Tasks.Task.DateTime(
                        dateTime = DateTime().startOfDay().toString(DATE_TIME_FORMAT),
                        timeZone = TimeZone.getDefault().id
                )
            } else {
                null
            },
            lastModifiedDateTime = DateTime(modificationDate).toUTC().toString(DATE_TIME_UTC_FORMAT),
            createdDateTime = DateTime(creationDate).toUTC().toString(DATE_TIME_UTC_FORMAT),
            completedDateTime = if (isCompleted) {
                Tasks.Task.DateTime(
                    dateTime = DateTime(completionDate).toString(DATE_TIME_FORMAT),
                    timeZone = TimeZone.getDefault().id,
                )
            } else {
                null
            },
            recurrence = if (isRecurring) {
                val recur = Recur.parse(recurrence!!)
                when (recur.frequency) {
                    Frequency.DAILY -> RecurrenceType.daily
                    Frequency.WEEKLY -> RecurrenceType.weekly
                    Frequency.MONTHLY -> RecurrenceType.absoluteMonthly
                    Frequency.YEARLY -> RecurrenceType.absoluteYearly
                    else -> null
                }?.let { frequency ->
                    val dueDateTime = if (hasDueDate()) DateTime(dueDate) else DateTime()
                    Tasks.Task.Recurrence(
                        pattern = Tasks.Task.Pattern(
                            type = frequency,
                            interval = (recur.interval ?: 1).coerceAtLeast(1),
                            daysOfWeek = recur.byDay.mapNotNull {
                                when (it.takeIf { it.offset == 0 }?.day) {
                                    Weekday.SU -> RecurrenceDayOfWeek.sunday
                                    Weekday.MO -> RecurrenceDayOfWeek.monday
                                    Weekday.TU -> RecurrenceDayOfWeek.tuesday
                                    Weekday.WE -> RecurrenceDayOfWeek.wednesday
                                    Weekday.TH -> RecurrenceDayOfWeek.thursday
                                    Weekday.FR -> RecurrenceDayOfWeek.friday
                                    Weekday.SA -> RecurrenceDayOfWeek.saturday
                                    null -> null
                                }
                            },
                            month = when (frequency) {
                                RecurrenceType.absoluteYearly -> dueDateTime.monthOfYear
                                else -> 0
                            },
                            dayOfMonth = when (frequency) {
                                RecurrenceType.absoluteYearly,
                                RecurrenceType.absoluteMonthly -> dueDateTime.dayOfMonth
                                else -> 0
                            }
                        ),
                    )
                }
            } else {
                null
            },
//            isReminderOn =
            // reminders
            // files
        )
    }

    fun Task.toChecklistItem(id: String?) =
        Tasks.Task.ChecklistItem(
            id = id,
            displayName = title ?: "",
            createdDateTime = DateTime(creationDate).toUTC().toString(DATE_TIME_UTC_FORMAT),
            isChecked = isCompleted,
            checkedDateTime = if (isCompleted) {
                DateTime(completionDate).toUTC().toString(DATE_TIME_UTC_FORMAT)
            } else {
                null
            },
        )

    private fun String?.parseDateTime(): Long =
        this?.toInstantOrNull(ZoneOffset.UTC)?.toEpochMilli() ?: currentTimeMillis()

    private fun Tasks.Task.DateTime?.toLong(): Long? {
        val remote = this ?: return 0L
        val instant = remote.dateTime.toInstantOrNull(
            TimeZone.getTimeZone(remote.timeZone).toZoneId()
        )
        if (instant == null) {
            Logger.e(TAG) { "Failed to parse ${remote.dateTime} (${remote.timeZone})" }
            return null
        }
        return instant.toEpochMilli()
    }

    private fun String.normalizeDateTime(): String = trim().replace(',', '.')

    private fun String.toInstantOrNull(zone: ZoneId): Instant? {
        val value = normalizeDateTime()
        DATE_TIME_PARSERS.forEach { parse ->
            try {
                return parse(value, zone)
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun Tasks.Task.DateTime?.toDueDate(): Long? {
        val remote = this ?: return 0L
        val millis = (toLong() ?: return null).takeIf { it > 0 } ?: return 0L
        val instant = Instant.ofEpochMilli(millis)
        val remoteZone = TimeZone.getTimeZone(remote.timeZone).toZoneId()
        val date = instant.dateIfStartOfDay(remoteZone)
            ?: remote.dateInStatedZone()
            ?: remote.dateTime.dateAtStatedOffset()
            ?: instant.dateIfStartOfDay(TimeZone.getDefault().toZoneId())
            ?: instant.inferredDate(ZoneOffset.UTC)
        return DateTime(date.year, date.monthValue, date.dayOfMonth).millis
    }

    private fun Tasks.Task.DateTime.dateInStatedZone(): LocalDate? {
        val zone = try {
            ZoneId.of(timeZone)
        } catch (_: Exception) {
            return null
        }
        if (zone.normalized() == ZoneOffset.UTC) {
            return null
        }
        return try {
            LocalDateTime.parse(dateTime.normalizeDateTime()).toLocalDate()
        } catch (_: Exception) {
            null
        }
    }

    private fun String.dateAtStatedOffset(): LocalDate? =
        try {
            OffsetDateTime.parse(normalizeDateTime())
                .takeIf { it.toLocalTime().toSecondOfDay() == 0 }
                ?.toLocalDate()
        } catch (_: Exception) {
            null
        }

    private fun Instant.dateIfStartOfDay(zone: ZoneId): LocalDate? =
        atZone(zone).takeIf { it.toLocalTime().toSecondOfDay() == 0 }?.toLocalDate()

    private fun Instant.inferredDate(zone: ZoneId): LocalDate =
        atZone(zone)
            .let {
                if (it.toLocalTime().toSecondOfDay() > LAST_MIDNIGHT_ASSUMED_WEST_OF_UTC.toSecondOfDay()) {
                    it.plusDays(1)
                } else {
                    it
                }
            }
            .toLocalDate()
}
