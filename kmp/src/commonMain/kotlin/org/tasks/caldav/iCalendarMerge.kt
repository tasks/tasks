package org.tasks.caldav

import org.tasks.caldav.iCalendar.Companion.collapsed
import org.tasks.caldav.iCalendar.Companion.matchesDue
import org.tasks.caldav.iCalendar.Companion.matchesStart
import org.tasks.caldav.iCalendar.Companion.order
import org.tasks.caldav.iCalendar.Companion.parent
import org.tasks.caldav.iCalendar.Companion.toDueMillis
import org.tasks.caldav.iCalendar.Companion.toStartMillis
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.Task.Priority.Companion.HIGH
import org.tasks.data.entity.Task.Priority.Companion.LOW
import org.tasks.data.entity.Task.Priority.Companion.MEDIUM
import org.tasks.data.entity.Task.Priority.Companion.NONE
import org.tasks.data.entity.Task.Status
import org.tasks.data.isStartPinnedToDueAtNoon
import org.tasks.data.setRecurrence
import org.tasks.date.DateTimeUtils.newDateTime
import org.tasks.icalendar.ICalDate
import org.tasks.icalendar.TodoStatus
import org.tasks.icalendar.VTodo
import org.tasks.icalendar.localMillis
import org.tasks.icalendar.toICalDate
import org.tasks.repeats.Recur
import org.tasks.time.DateTime.Companion.UTC
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import org.tasks.time.startOfSecond

fun org.tasks.data.entity.Task.applyRemote(
    remote: VTodo,
    local: VTodo?
): org.tasks.data.entity.Task {
    val wasCompleted = isCompleted
    applyCompletedAt(remote, local)
    applyCreatedAt(remote, local)
    applyModified(remote, local)
    applyTitle(remote, local)
    applyDescription(remote, local)
    applyPriority(remote, local)
    applyRecurrence(remote, local)
    applyDates(remote, local)
    applyCollapsed(remote, local)
    applyOrder(remote, local)
    applyStatus(remote, local, wasCompleted)
    return this
}

fun CaldavTask.applyRemote(remote: VTodo, local: VTodo?): CaldavTask {
    applyParent(remote, local)
    return this
}

private fun org.tasks.data.entity.Task.applyCompletedAt(remote: VTodo, local: VTodo?) {
    if (local == null ||
        (local.completedAt?.startOfSecond() ?: 0) == completionDate.startOfSecond() &&
        (local.status == TodoStatus.COMPLETED) == isCompleted
    ) {
        val completedAt = remote.completedAt?.startOfSecond()
        if (completedAt != null) {
            completionDate = completedAt
        } else if (remote.status == TodoStatus.COMPLETED) {
            if (!isCompleted) {
                completionDate = currentTimeMillis()
            }
        } else {
            completionDate = 0L
        }
    }
}

private fun org.tasks.data.entity.Task.applyCreatedAt(remote: VTodo, local: VTodo?) {
    val localCreated = local?.createdAt?.toLocalMillis()
    if (localCreated == null || localCreated.startOfSecond() == creationDate.startOfSecond()) {
        val remoteCreated = remote.createdAt?.toLocalMillis()
        when {
            remoteCreated != null -> creationDate = remoteCreated
            local == null -> remote.dtStamp?.let { creationDate = it.toLocalMillisClamped() }
        }
    }
}

private fun org.tasks.data.entity.Task.applyModified(remote: VTodo, local: VTodo?) {
    val localModified = local?.lastModified?.toLocalMillis()
    if (localModified == null || localModified.startOfSecond() == modificationDate.startOfSecond()) {
        val remoteModified = remote.lastModified?.toLocalMillisClamped() ?: 0L
        val remoteCreated = remote.createdAt?.toLocalMillisClamped() ?: 0L
        val remoteDtStamp = remote.dtStamp?.toLocalMillisClamped() ?: 0L
        modificationDate = maxOf(remoteModified, remoteCreated).takeIf { it > 0 }
            ?: remoteDtStamp.takeIf { it > 0 }
            ?: modificationDate.takeIf { it > 0 }
            ?: currentTimeMillis()
    }
}

private fun Long.toLocalMillis(): Long = newDateTime(this, UTC).toLocal().millis

private fun Long.toLocalMillisClamped(): Long = toLocalMillis().coerceAtMost(currentTimeMillis())

private fun org.tasks.data.entity.Task.applyTitle(remote: VTodo, local: VTodo?) {
    if (local == null || local.summary == title) {
        title = remote.summary
    }
}

private fun org.tasks.data.entity.Task.applyDescription(remote: VTodo, local: VTodo?) {
    if (local == null || local.description == notes) {
        notes = remote.description
    }
}

private fun org.tasks.data.entity.Task.applyPriority(remote: VTodo, local: VTodo?) {
    if (local == null || local.tasksPriority == priority) {
        priority = remote.tasksPriority
    }
}

private fun org.tasks.data.entity.Task.applyRecurrence(remote: VTodo, local: VTodo?) {
    if (local == null || local.rRule.matchesStored(recurrence)) {
        setRecurrence(remote.rRule)
    }
}

private fun Recur?.matchesStored(recurrence: String?): Boolean {
    if (this?.toString() == recurrence) return true
    if (this == null || unknownParts.isEmpty()) return false
    return copy(unknownParts = emptyList()).toString() == recurrence
}

private fun org.tasks.data.entity.Task.applyDates(remote: VTodo, local: VTodo?) {
    val oldDue = dueDate
    val oldStart = hideUntil
    // A "Due time" start on an all-day due date is stored as an unmarked local-noon
    // dueDate with hideUntil == dueDate; the DATE wire format carries neither the noon
    // nor the intent, so snapshot the pair before either field is merged
    val wasPinnedAtNoon = isStartPinnedToDueAtNoon(oldStart, oldDue)
    val dueApplied = local == null || local.due.matchesDue(this)
    if (dueApplied) {
        dueDate = remote.due.toDueMillis()
    }
    val startApplied = local == null || local.dtStart.matchesStart(this, wasPinnedAtNoon)
    if (startApplied) {
        hideUntil = remote.dtStart.toStartMillis(this)
    }
    val bothApplied = dueApplied && startApplied
    if (wasPinnedAtNoon && bothApplied && remote.hasMatchingDatePair) {
        // echo or paired move: keep the start equal to the due, at the resulting local noon
        hideUntil = dueDate
    }
    val startStayedOnPinnedDay = wasPinnedAtNoon &&
        startApplied &&
        remote.dtStart == oldStart.toICalDate()
    if (startStayedOnPinnedDay) {
        hideUntil = pinnedStartAfterMerge(remote, local, dueApplied, oldStart)
    }
}

private fun org.tasks.data.entity.Task.pinnedStartAfterMerge(
    remote: VTodo,
    local: VTodo?,
    dueApplied: Boolean,
    oldStart: Long,
): Long {
    val remoteDue = remote.due
    // The remote start stayed on the pinned day, so it carries no new start intent.
    // - rejected remote due: the local edit wins, keep the noon start pinned to it
    // - all-day due on the start's day: that is a matching DATE pair, already handled
    //   by applyDates; a timed due on that day keeps "Due time" by following it (cached
    //   merges only: a stateless merge has no cached copy to confirm the pin, so it
    //   takes the literal import and stays the same on every pull)
    // - applied due moved to another day or removed: keep the already-applied all-day
    //   start. An unmarked noon that equals no due is a state the app never produces
    //   on purpose: the picker would lose "Due time" and the cached-DATE matcher
    //   would normally never match the noon again, ignoring later remote start edits
    return when {
        !dueApplied -> oldStart
        local != null && remoteDue is ICalDate.DateTime &&
            remoteDue.localMillis().toICalDate() == oldStart.toICalDate() -> dueDate
        else -> hideUntil
    }
}

private val VTodo.hasMatchingDatePair: Boolean
    get() = due is ICalDate.Date && dtStart == due

private fun org.tasks.data.entity.Task.applyStatus(remote: VTodo, local: VTodo?, wasCompleted: Boolean) {
    val remoteStatus = remote.taskStatus ?: return
    val unchanged = when {
        local == null -> true
        local.taskStatus == null -> wasCompleted
        else -> local.taskStatus == status
    }
    if (unchanged) {
        status = remoteStatus
    }
}

internal fun String.isKnownOtherThanNeedsAction() =
    equals(TodoStatus.COMPLETED, ignoreCase = true) ||
        equals(TodoStatus.IN_PROCESS, ignoreCase = true) ||
        equals(TodoStatus.CANCELLED, ignoreCase = true)

internal val VTodo.taskStatus: Int?
    get() = when {
        completedAt != null -> null
        status.equals(TodoStatus.COMPLETED, ignoreCase = true) -> null
        status.equals(TodoStatus.IN_PROCESS, ignoreCase = true) -> Status.IN_PROCESS
        status.equals(TodoStatus.CANCELLED, ignoreCase = true) -> Status.CANCELLED
        else -> Status.NEEDS_ACTION
    }

private fun org.tasks.data.entity.Task.applyCollapsed(remote: VTodo, local: VTodo?) {
    if (local == null || isCollapsed == local.collapsed) {
        isCollapsed = remote.collapsed
    }
}

private fun org.tasks.data.entity.Task.applyOrder(remote: VTodo, local: VTodo?) {
    if (local == null || local.order == order) {
        order = remote.order
    }
}

private fun CaldavTask.applyParent(remote: VTodo, local: VTodo?) {
    if (local == null || local.parent == remoteParent) {
        remoteParent = remote.parent
    }
}

private val VTodo.tasksPriority: Int
    get() = when (this.priority) {
        // https://tools.ietf.org/html/rfc5545#section-3.8.1.9
        in 1..4 -> HIGH
        5 -> MEDIUM
        in 6..9 -> LOW
        else -> NONE
    }