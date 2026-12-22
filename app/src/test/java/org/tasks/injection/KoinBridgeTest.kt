package org.tasks.injection

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.definition.Kind
import org.koin.dsl.koinApplication
import org.mockito.Mockito.mock
import org.tasks.auth.SignInHandler
import org.tasks.auth.TasksOrgAccountSignInHandler
import org.tasks.billing.StoreBillingProvider
import org.tasks.broadcast.RefreshEvents
import org.tasks.caldav.metadata.TagMetadataActivation
import org.tasks.compose.AppPlatform
import org.tasks.etebase.EtebaseClientFactory
import org.tasks.logging.LogExporter
import org.tasks.preferences.AppPreferences
import org.tasks.preferences.QueryPreferences
import org.tasks.security.Encryption
import java.lang.reflect.Method
import java.lang.reflect.Proxy

class KoinBridgeTest {
    private val answers = mutableMapOf<Method, Any>()
    private val bridge = Proxy.newProxyInstance(
        HiltBridge::class.java.classLoader,
        arrayOf(HiltBridge::class.java),
    ) { _, method, _ ->
        answers.getOrPut(method) { mock(method.returnType) }
    } as HiltBridge
    private val app = koinApplication { modules(hiltForwardsModule(bridge)) }
    private val koin = app.koin

    @After
    fun tearDown() = app.close()

    @Test
    fun everyBridgedTypeResolvesToWhatHiltProvides() {
        forwardedMethods.forEach { method ->
            val qualifier = HiltSignInHandler.takeIf { method.name == "signInHandler" }
            assertSame(method.name, method.invoke(bridge), koin.get<Any>(method.returnType.kotlin, qualifier))
        }
    }

    @Test
    fun preferenceInterfacesUseTheLegacyPreferences() {
        assertSame(bridge.preferences(), koin.get<QueryPreferences>())
        assertSame(bridge.appPreferences(), koin.get<AppPreferences>())
    }

    @Test
    fun tagMetadataActivationIsTheTagMetadataSync() {
        assertSame(bridge.tagMetadataSync(), koin.get<TagMetadataActivation>())
    }

    @Test
    fun interfacesTheAppAsksForUseTheAndroidImplementations() {
        assertSame(bridge.keyStoreEncryption(), koin.get<Encryption>())
        assertSame(bridge.etebaseClientProvider(), koin.get<EtebaseClientFactory>())
        assertSame(bridge.composeRefreshBroadcaster(), koin.get<RefreshEvents>())
        assertSame(bridge.appPlatform(), koin.get<AppPlatform>())
        assertSame(bridge.logExporter(), koin.get<LogExporter>())
    }

    @Test
    fun tasksOrgSignInStartsFromTheExistingAccount() {
        val withApp = koinApplication { modules(hiltForwardsModule(bridge), androidAppModule) }

        assertTrue(withApp.koin.get<SignInHandler>() is TasksOrgAccountSignInHandler)
        withApp.close()
    }

    @OptIn(KoinInternalApi::class)
    @Test
    fun everyDefinitionIsAFactoryOverTheBridge() {
        val bridged = forwardedMethods.map { it.returnType.kotlin }.toSet()
        val aliases = setOf(
            QueryPreferences::class,
            TagMetadataActivation::class,
            Encryption::class,
            EtebaseClientFactory::class,
            RefreshEvents::class,
            AppPlatform::class,
            LogExporter::class,
        )
        val definitions = koin.instanceRegistry.instances.values.map { it.beanDefinition }.distinct()

        definitions.forEach { assertEquals(it.primaryType.toString(), Kind.Factory, it.kind) }
        assertEquals(bridged + aliases, definitions.map { it.primaryType }.toSet())
    }

    @Test
    fun storeBillingProviderIsTheFlavorsProvider() {
        val provider = mock(StoreBillingProvider::class.java)
        val app = koinApplication { modules(storeBillingModule(provider)) }

        assertSame(provider, app.koin.get<StoreBillingProvider>())
        app.close()
    }

    @Test
    fun noStoreBillingProviderWhenTheFlavorHasNone() {
        val app = koinApplication { modules(storeBillingModule(null)) }

        assertNull(app.koin.getOrNull<StoreBillingProvider>())
        app.close()
    }

    private val forwardedMethods =
        HiltBridge::class.java.methods.filterNot { it.name == "storeBillingProvider" }
}
