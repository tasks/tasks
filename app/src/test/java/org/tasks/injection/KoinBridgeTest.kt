package org.tasks.injection

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.definition.Kind
import org.koin.dsl.koinApplication
import org.mockito.Mockito.mock
import org.tasks.caldav.metadata.TagMetadataActivation
import org.tasks.preferences.AppPreferences
import org.tasks.preferences.QueryPreferences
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
        HiltBridge::class.java.methods.forEach { method ->
            assertSame(method.name, method.invoke(bridge), koin.get<Any>(method.returnType.kotlin))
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

    @OptIn(KoinInternalApi::class)
    @Test
    fun everyDefinitionIsAFactoryOverTheBridge() {
        val bridged = HiltBridge::class.java.methods.map { it.returnType.kotlin }.toSet()
        val aliases = setOf(QueryPreferences::class, TagMetadataActivation::class)
        val definitions = koin.instanceRegistry.instances.values.map { it.beanDefinition }.distinct()

        definitions.forEach { assertEquals(it.primaryType.toString(), Kind.Factory, it.kind) }
        assertEquals(bridged + aliases, definitions.map { it.primaryType }.toSet())
    }
}
