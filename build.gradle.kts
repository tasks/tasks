import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.androidx.baselineprofile) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.parcelize) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.koin.compiler) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.jetbrains.kotlin.android) apply false
    alias(libs.plugins.protobuf) apply false
    alias(libs.plugins.redacted) apply false
    alias(libs.plugins.room) apply false
}

buildscript {
    dependencies {
        classpath(libs.gradle)
        classpath(libs.google.services)
        classpath(libs.firebase.crashlytics.gradle)
        classpath(libs.kotlin.gradle)
        classpath(libs.dagger.hilt.gradle)
        classpath(libs.oss.licenses.plugin)
    }
}

tasks.getByName<Wrapper>("wrapper") {
    gradleVersion = "9.8.1"
    distributionType = Wrapper.DistributionType.ALL
}

allprojects {
    dependencies.components.withModule("io.insert-koin:koin-jsr330-jvm") {
        allVariants {
            withCapabilities {
                addCapability("jakarta.inject", "jakarta.inject-api", id.version)
            }
        }
    }
    configurations.configureEach {
        resolutionStrategy.capabilitiesResolution.withCapability("jakarta.inject:jakarta.inject-api") {
            select(candidates.first { (it.id as? ModuleComponentIdentifier)?.module == "jakarta.inject-api" })
        }
    }
    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            val composeReports = project.properties["composeMetrics"] ?: project.buildDir.absolutePath
            freeCompilerArgs.addAll(
                "-P",
                "plugin:androidx.compose.compiler.plugins.kotlin:metricsDestination=" + composeReports + "/compose-metrics",
                "-P",
                "plugin:androidx.compose.compiler.plugins.kotlin:reportsDestination=" + composeReports + "/compose-metrics",
            )
        }
    }
}
