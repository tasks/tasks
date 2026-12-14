package org.tasks.data.dao

import org.tasks.data.CaldavTaskContainer

internal fun List<CaldavTaskContainer>.insertionIndex(after: Long?, before: Long?): Int = when {
    after != null -> indexOfFirst { it.id == after }.let { if (it < 0) size else it + 1 }
    before != null -> indexOfFirst { it.id == before }.coerceAtLeast(0)
    else -> 0
}

internal fun List<Long>.strictlyIncreasing(): List<Long> {
    val keys = toMutableList()
    for (i in 1 until keys.size) {
        keys[i] = maxOf(keys[i], keys[i - 1] + 1)
    }
    return keys
}

internal fun slot(current: Long, previous: Long?, next: Long?): Long? = when {
    previous == null && next == null -> null
    (previous == null || current > previous) && (next == null || current < next) -> current
    previous == null -> next!! - 1
    next == null || next - previous < 2 -> previous + 1
    else -> previous + (next - previous) / 2
}
