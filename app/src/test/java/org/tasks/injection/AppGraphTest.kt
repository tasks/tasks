package org.tasks.injection

import com.todoroo.astrid.alarms.AlarmService
import org.junit.Assert.assertEquals
import org.junit.Test
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.definition.BeanDefinition
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.tasks.PlatformConfiguration
import org.tasks.TaskRequests
import org.tasks.analytics.Reporting
import org.tasks.auth.SignInHandler
import org.tasks.auth.TasksServerEnvironment
import org.tasks.billing.DesktopLinkClient
import org.tasks.billing.DesktopLinkService
import org.tasks.billing.GitHubSponsorClient
import org.tasks.billing.PurchaseState
import org.tasks.billing.QrScanner
import org.tasks.billing.StripePurchases
import org.tasks.billing.SubscriptionProvider
import org.tasks.broadcast.RefreshEvents
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.compose.AppPlatform
import org.tasks.compose.chips.ChipDataProvider
import org.tasks.data.NewListAccounts
import org.tasks.data.SubtaskTreeRegistry
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.TagDataDao
import org.tasks.di.appModule
import org.tasks.filters.FilterPreferenceCodec
import org.tasks.filters.FilterSearch
import org.tasks.logging.LogExporter
import org.tasks.mcp.McpServerController
import org.tasks.notifications.Notifier
import org.tasks.preferences.AppPreferences
import org.tasks.preferences.TasksPreferences
import org.tasks.repeats.RepeatRuleToString
import org.tasks.service.UpgradeState
import org.tasks.sync.SyncAdapters
import org.tasks.tasklist.HeaderFormatter
import org.tasks.viewmodel.GoogleTaskListSettingsViewModel
import org.tasks.viewmodel.PendingTaskSaves
import java.lang.reflect.Proxy
import kotlin.reflect.KClass
import kotlin.reflect.full.primaryConstructor

class AppGraphTest {
    private val bridge = Proxy.newProxyInstance(
        HiltBridge::class.java.classLoader,
        arrayOf(HiltBridge::class.java),
    ) { _, method, _ -> error("${method.name} called during verification") } as HiltBridge

    private val appDefinitions = definitions(appModule) + definitions(androidAppModule)
    private val provided: Set<KClass<*>> = (definitions(hiltForwardsModule(bridge)) + appDefinitions)
        .flatMap { listOf(it.primaryType) + it.secondaryTypes }
        .toSet()

    @Test
    fun everyAppConstructorDependencyIsProvided() {
        val missing = appDefinitions.flatMap { definition ->
            val type = definition.primaryType
            type.primaryConstructor!!.parameters
                .filterNot { it.isOptional }
                .map { it.type.classifier as KClass<*> }
                .filterNot { it in provided || it.java.isSuppliedByTheDefinition() }
                .map { "${type.simpleName} needs ${it.qualifiedName}" }
        }

        assertEquals("", missing.sorted().joinToString("\n"))
    }

    @Test
    fun everyTypeTheAppLooksUpIsProvided() {
        assertEquals(
            notOnAndroidYet,
            (resolvedInDefinitions + injectedByComposables).filterNot { it in provided }.toSet(),
        )
    }

    @OptIn(KoinInternalApi::class)
    private fun definitions(module: Module): List<BeanDefinition<*>> =
        koinApplication { modules(module) }.koin.instanceRegistry.instances.values
            .map { it.beanDefinition }
            .distinct()

    private fun Class<*>.isSuppliedByTheDefinition() =
        isPrimitive || name.startsWith("kotlin.jvm.functions.") || name in suppliedByTheDefinition

    companion object {
        private val suppliedByTheDefinition = setOf(
            "java.lang.String",
            "java.lang.Boolean",
            "kotlin.Lazy",
            "kotlinx.coroutines.flow.Flow",
            "org.tasks.data.entity.CaldavAccount",
            "org.tasks.data.entity.CaldavCalendar",
            "org.tasks.data.entity.TagData",
            "org.tasks.filters.Filter",
        )

        private val resolvedInDefinitions = listOf(
            FilterSearch::class,
            HeaderFormatter::class,
            Notifier::class,
            RefreshEvents::class,
            SignInHandler::class,
            TasksServerEnvironment::class,
        )

        private val injectedByComposables = listOf(
            AlarmService::class,
            AppPreferences::class,
            CaldavDao::class,
            ChipDataProvider::class,
            kotlinx.coroutines.CoroutineScope::class,
            DesktopLinkClient::class,
            DesktopLinkService::class,
            FilterPreferenceCodec::class,
            GitHubSponsorClient::class,
            GoogleTaskListSettingsViewModel::class,
            LogExporter::class,
            McpServerController::class,
            NewListAccounts::class,
            PendingTaskSaves::class,
            PlatformConfiguration::class,
            PurchaseState::class,
            QrScanner::class,
            RefreshEvents::class,
            RepeatRuleToString::class,
            Reporting::class,
            AppPlatform::class,
            StripePurchases::class,
            SubscriptionProvider::class,
            SubtaskTreeRegistry::class,
            SyncAdapters::class,
            TagDataDao::class,
            TaskRequests::class,
            TasksAccountDataRepository::class,
            TasksPreferences::class,
            UpgradeState::class,
        )

        private val notOnAndroidYet = setOf(
            DesktopLinkClient::class,
            LogExporter::class,
            McpServerController::class,
        )
    }
}
