plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.jetbrains.kotlin.android)
    alias(libs.plugins.kotlin.compose.compiler)
}

android {
    namespace = "org.tasks.googleplay"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    compileSdkMinor = libs.versions.android.compileSdkMinor.get().toInt()

    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildTypes {
        debug {
            enableUnitTestCoverage = project.hasProperty("coverage")
        }
    }

    testFixtures {
        enable = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }
}

dependencies {
    api(projects.kmp)
    implementation(projects.data)
    api(libs.play.billing.ktx)
    implementation(libs.kermit)
    implementation(libs.androidx.xr.compose)
    compileOnly(platform(libs.androidx.compose))
    compileOnly(libs.androidx.ui)
    testFixturesCompileOnly(platform(libs.androidx.compose))
    testFixturesCompileOnly(libs.androidx.compose.runtime)
    testImplementation(platform(libs.androidx.compose))
    testImplementation(libs.androidx.compose.runtime)
    api(libs.microsoft.authentication) {
        exclude("com.microsoft.device.display", "display-mask")
    }

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.mockito.kotlin)
}
