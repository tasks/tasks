package org.tasks.auth

import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.tasks.kmp.DEV_URL
import org.tasks.preferences.TasksPreferences
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

@Singleton
class TasksServerEnvironment @Inject constructor(
    private val tasksPreferences: TasksPreferences,
) {
    private val devUrl = DEV_URL

    val caldavUrl: String
        get() = when (currentEnvironment) {
            ENV_STAGING -> STAGING_URL
            ENV_DEV -> devUrl
            else -> PRODUCTION_CALDAV_URL
        }

    val nominatimUrl: String
        get() = when (currentEnvironment) {
            ENV_STAGING -> STAGING_URL
            ENV_DEV -> devUrl
            else -> PRODUCTION_NOMINATIM_URL
        }

    val placesUrl: String
        get() = when (currentEnvironment) {
            ENV_STAGING -> STAGING_URL
            ENV_DEV -> devUrl
            else -> PRODUCTION_PLACES_URL
        }

    var currentEnvironment: String = runBlocking {
        tasksPreferences.get(TasksPreferences.serverEnvironment, ENV_PRODUCTION)
    }
        private set

    val environments: List<Environment>
        get() = buildList {
            add(Environment(ENV_PRODUCTION, "Production", PRODUCTION_CALDAV_URL))
            add(Environment(ENV_STAGING, "Staging", STAGING_URL))
            if (devUrl.isNotBlank()) {
                add(Environment(ENV_DEV, "Development", devUrl))
            }
        }

    suspend fun getEnvironment(): String {
        currentEnvironment = tasksPreferences.get(
            TasksPreferences.serverEnvironment,
            ENV_PRODUCTION
        )
        return currentEnvironment
    }

    suspend fun setEnvironment(env: String): Unit = withContext(NonCancellable) {
        currentEnvironment = env
        tasksPreferences.set(TasksPreferences.serverEnvironment, env)
    }

    data class Environment(val key: String, val label: String, val caldavUrl: String)

    companion object {
        const val ENV_PRODUCTION = "production"
        const val ENV_STAGING = "staging"
        const val ENV_DEV = "local"

        private const val PRODUCTION_CALDAV_URL = "https://caldav.tasks.org"
        private const val PRODUCTION_NOMINATIM_URL = "https://nominatim.tasks.org"
        private const val PRODUCTION_PLACES_URL = "https://places.tasks.org"
        private const val STAGING_URL = "https://staging.tasks.org"
    }
}
