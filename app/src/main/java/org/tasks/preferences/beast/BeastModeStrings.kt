package org.tasks.preferences.beast

import kotlinx.coroutines.runBlocking
import org.tasks.resources.getString
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.lists

fun listsLabel(): String = runBlocking { getString(Res.string.lists) }
