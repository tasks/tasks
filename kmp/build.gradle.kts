@file:OptIn(ExperimentalKotlinGradlePluginApi::class)

import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose.compiler)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.redacted)
    alias(libs.plugins.koin.compiler)
}

koinCompiler {
    skipDefaultValues = false
}

redacted {
    redactedAnnotation = "org/tasks/data/Redacted"
    enabled = gradle.startParameter.taskNames.any { it.contains("Release") } ||
        providers.gradleProperty("release").isPresent
}

val appVersionCode: Int by extra
val appVersionName: String by extra

val libicalDir = layout.buildDirectory.dir("libical")

val buildLibical by tasks.registering(Exec::class) {
    inputs.file("build-libical.sh").withPathSensitivity(PathSensitivity.NONE)
    outputs.dir(libicalDir.map { it.dir("libical.xcframework") })
    outputs.dir(libicalDir.map { it.dir("src/zoneinfo") })
    outputs.cacheIf { true }
    commandLine("./build-libical.sh", libicalDir.get().asFile.relativeTo(projectDir).path)
}

fun libicalSlice(target: KotlinNativeTarget) = libicalDir.map {
    it.dir("libical.xcframework/" + if (target.name.contains("Simulator")) "ios-arm64-simulator" else "ios-arm64")
}

kotlin {
    applyDefaultHierarchyTemplate()
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
            freeCompilerArgs.addAll("-P", "plugin:org.jetbrains.kotlin.parcelize:additionalAnnotation=org.tasks.CommonParcelize")
        }
    }
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.fromTarget(libs.versions.jdk.get()))
        }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
        target.compilations.getByName("main").cinterops.create("libical") {
            definitionFile.set(file("src/nativeInterop/cinterop/libical.def"))
            includeDirs(libicalSlice(target).map { it.dir("Headers") })
            extraOpts("-libraryPath", libicalSlice(target).get().asFile.path)
            tasks.named(interopProcessingTaskName).configure { dependsOn(buildLibical) }
        }
    }
    sourceSets {
        val jvmCommonMain by creating {
            dependsOn(commonMain.get())
        }
        val nonAndroidMain by creating {
            dependsOn(commonMain.get())
        }
        iosMain.get().dependsOn(nonAndroidMain)
        androidMain {
            dependsOn(jvmCommonMain)
            dependencies {
                implementation(libs.androidx.activity.compose)
                implementation(libs.androidx.browser)
                implementation(libs.androidx.sqlite)
                implementation(libs.androidx.ui.tooling.preview.android)
                implementation(libs.androidx.ui.text.google.fonts)
                implementation(libs.bitfire.ical4android.get().toString()) {
                    exclude(group = "commons-logging")
                    exclude(group = "org.json", module = "json")
                    exclude(group = "org.codehaus.groovy", module = "groovy")
                    exclude(group = "org.codehaus.groovy", module = "groovy-dateutil")
                    exclude(group = "org.slf4j", module = "slf4j-jdk14")
                }
                implementation(libs.persistent.cookiejar)
                implementation(libs.pebblekit)
                implementation(libs.dmfs.opentasks.provider.get().toString()) {
                    exclude("com.github.tasks.opentasks", "opentasks-contract")
                }
                implementation(libs.dmfs.rfc5545.datetime)
                implementation(libs.dmfs.recur)
                implementation(libs.dmfs.jems)
                api(libs.etebase.android)
            }
        }
        jvmMain {
            dependsOn(jvmCommonMain)
            dependsOn(nonAndroidMain)
            dependencies {
                implementation(libs.xpp3)
                implementation(libs.etebase.jvm)
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        val jvmTest by getting {
            dependencies {
                implementation(libs.junit)
                implementation(libs.mockito.kotlin)
                implementation(libs.androidx.room3)
                implementation(libs.androidx.sqlite)
                implementation(libs.okhttp.mockwebserver)
            }
        }
        val androidUnitTest by getting {
            dependencies {
                implementation(libs.junit)
                implementation(libs.robolectric)
                implementation(libs.mockito.kotlin)
                implementation(libs.androidx.room3)
                implementation(libs.androidx.sqlite)
                implementation(libs.xpp3)
            }
        }
        jvmCommonMain.dependencies {
            api(libs.ical4j)
            api(libs.google.api.tasks)
            api(libs.okhttp)
            implementation(libs.ktor.client.okhttp)
            compileOnly(libs.slf4j.api)
            compileOnly(libs.xpp3)
            compileOnly(libs.etebase.jvm)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
            implementation(libs.crashkios.crashlytics)
            implementation(libs.kermit.crashlytics)
        }
        commonMain.dependencies {
            api(projects.cert4android)
            implementation(projects.data)
            implementation(libs.androidx.sqlite)
            api(libs.okio)
            api(libs.dav4kmp.get().toString()) {
                exclude(group = "org.ogce", module = "xpp3")
            }
            api(libs.ktor.client.core)
            implementation(libs.ktor.client.auth)
            implementation(libs.ktor.client.logging)
            implementation(libs.ktor.content.negotiation)
            implementation(libs.ktor.serialization)
            api(compose.components.resources)
            implementation(compose.foundation)
            implementation(libs.jetbrains.material3)
            implementation(compose.runtime)
            implementation(libs.jetbrains.compose.ui.tooling.preview)
            implementation(libs.confettikit)
            implementation(libs.androidx.datastore)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.jetbrains.adaptive)
            implementation(libs.jetbrains.adaptive.layout)
            implementation(libs.jetbrains.adaptive.navigation)
            implementation(libs.jetbrains.adaptive.navigation3)
            api(libs.jetbrains.navigation3.ui)
            implementation(libs.jetbrains.lifecycle.viewmodel.navigation3)
            implementation(libs.markdown.renderer.m3)
            implementation(libs.reorderable)
            implementation(libs.kermit)
            api(libs.kotlinx.datetime)
            implementation(libs.kotlinx.immutable)
            implementation(libs.kotlinx.serialization)
            implementation(libs.material.kolor)
            implementation(libs.qrose)
            api(libs.koin.core)
            api(libs.koin.compose)
            api(libs.koin.compose.viewmodel)
            implementation(libs.koin.annotations)
            api(libs.koin.jsr330)
        }
    }
    tasks.register("testClasses")
}

val jvmTestJar by tasks.registering(Jar::class) {
    archiveClassifier.set("jvm-test")
    from(kotlin.jvm().compilations.getByName("test").output.allOutputs)
}

val jvmTestOutput: Configuration by configurations.creating {
    isCanBeResolved = false
    isCanBeConsumed = true
    extendsFrom(configurations.getByName("jvmTestImplementation"))
}

artifacts {
    add(jvmTestOutput.name, jvmTestJar)
}

fun registerBuildConfig(objectName: String, hiddenFromObjC: Boolean = false) = tasks.register("generate${objectName}") {
    val outputDir = layout.buildDirectory.dir("generated/${objectName}")
    val versionCode = appVersionCode
    val versionName = appVersionName
    val applicationId = libs.versions.applicationId.get()
    val tasks_dev_url: String? by project
    val devUrl = tasks_dev_url ?: ""
    val posthogKey = providers.environmentVariable("POSTHOG_KEY")
        .orElse(providers.gradleProperty("posthogKey"))
        .orElse("")
    val debug = providers.gradleProperty("release")
        .map { it.isNotEmpty() && !it.toBoolean() }
        .orElse(true)
    inputs.property("versionCode", versionCode)
    inputs.property("versionName", versionName)
    inputs.property("applicationId", applicationId)
    inputs.property("devUrl", devUrl)
    inputs.property("posthogKey", posthogKey)
    inputs.property("debug", debug)
    inputs.property("hiddenFromObjC", hiddenFromObjC)
    outputs.dir(outputDir)
    doLast {
        outputDir.get().asFile.resolve("${objectName}.kt").apply {
            parentFile.mkdirs()
            writeText("""
                |package org.tasks.kmp
                |
                |${if (hiddenFromObjC) "@OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)\n|@kotlin.native.HiddenFromObjC\n|" else ""}object $objectName {
                |    const val VERSION_CODE = $versionCode
                |    const val VERSION_NAME = "$versionName"
                |    const val APPLICATION_ID = "$applicationId"
                |    const val DEV_URL = "$devUrl"
                |    const val POSTHOG_KEY = "${posthogKey.get()}"
                |    const val DEBUG = ${debug.get()}
                |}
            """.trimMargin())
        }
    }
}

val generateJvmBuildConfig = registerBuildConfig("JvmBuildConfig")
val generateIosBuildConfig = registerBuildConfig("IosBuildConfig", hiddenFromObjC = true)

kotlin.sourceSets.named("jvmMain") {
    kotlin.srcDir(generateJvmBuildConfig)
}

kotlin.sourceSets.named("iosMain") {
    kotlin.srcDir(generateIosBuildConfig)
}

val libicalZoneinfo by tasks.registering(Sync::class) {
    dependsOn(buildLibical)
    from(libicalDir.map { it.dir("src/zoneinfo") }) {
        include("**/*.ics")
        into("files/zoneinfo")
    }
    into(layout.buildDirectory.dir("generated/zoneinfo"))
}

compose.resources {
    publicResClass = true
    generateResClass = always
    customDirectory(
        sourceSetName = "iosMain",
        directoryProvider = libicalZoneinfo.map { layout.buildDirectory.dir("generated/zoneinfo").get() },
    )
}

android {
    namespace = "org.tasks.kmp"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    compileSdkMinor = libs.versions.android.compileSdkMinor.get().toInt()

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
        buildConfigField("int", "VERSION_CODE", "$appVersionCode")
        buildConfigField("String", "VERSION_NAME", "\"$appVersionName\"")
        buildConfigField("String", "APPLICATION_ID", "\"${libs.versions.applicationId.get()}\"")
        val tasks_dev_url: String? by project
        buildConfigField("String", "DEV_URL", "\"${tasks_dev_url ?: ""}\"")
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/*.kotlin_module",
                "META-INF/INDEX.LIST",
                "META-INF/DEPENDENCIES",
            )
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    dependencies {
        coreLibraryDesugaring(libs.desugar.jdk.libs)
        debugImplementation(compose.uiTooling)
    }
}

configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    resolutionStrategy.dependencySubstitution {
        substitute(module("androidx.sqlite:sqlite-bundled"))
            .using(module("androidx.sqlite:sqlite-bundled-jvm:${libs.androidx.sqlite.get().version}"))
    }
}
