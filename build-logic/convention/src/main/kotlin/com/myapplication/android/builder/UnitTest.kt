package com.myapplication.android.builder

import com.android.build.api.dsl.ManagedVirtualDevice
import com.android.build.api.variant.DeviceTestBuilder
import com.android.build.api.variant.HasDeviceTestsBuilder
import com.android.build.api.variant.HasHostTestsBuilder
import com.android.build.api.variant.HostTestBuilder
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.develocity
import org.gradle.kotlin.dsl.extra
import org.gradle.kotlin.dsl.withType
import java.time.Duration

private val testFilterMap =
    mapOf(
        "small" to "androidx.test.filters.SmallTest",
        "medium" to "androidx.test.filters.MediumTest",
        "large" to "androidx.test.filters.LargeTest",
    )

@Suppress("UnstableApiUsage")
internal fun Project.configureTest() {
    val hasDynamicFeatureModulePlugin = pluginManager.hasPlugin("com.android.dynamic-feature")
    val hasBaselineProfilePlugin = pluginManager.hasPlugin("androidx.baselineprofile")
    val hasTestPlugin = pluginManager.hasPlugin(Const.ANDROID_TEST_PLUGIN_ID)
    val androidTestApiLevel = getProperty("build.androidtest.sdk").toIntOrZero()

    val variantFilterHostTest =
        getProperty(
            "build.variants.filter.hosttest",
        ).toBoolean()
    val variantFilterDeviceTest =
        getProperty(
            "build.variants.filter.devicetest",
        ).toBoolean()

    android {
        // https://developer.android.com/training/testing/instrumented-tests/androidx-test-libraries/runner?hl=en#enable-android
        defaultConfig {
            testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

            // The following argument makes the Android Test Orchestrator run its
            // "pm clear" command after each test invocation. This command ensures
            // that the app's state is completely cleared between tests.
            testInstrumentationRunnerArguments["clearPackageData"] = "true"
        }

        testOptions.apply {
            // https://issuetracker.google.com/issues/314821647
            if (!hasTestPlugin && !hasBaselineProfilePlugin) {
                execution = "ANDROIDX_TEST_ORCHESTRATOR"
            }

            unitTests {
                // http://robolectric.org/getting-started/#building-with-android-studiogradle
                // AGP does not support includeAndroidResources option for robolectric unittest on dynamic features, yet.
                isIncludeAndroidResources = !hasDynamicFeatureModulePlugin
            }

            if (hasAndroidTestSourceSet || hasTestPlugin) {
                // https://developer.android.com/studio/test/gradle-managed-devices
                managedDevices {
                    allDevices.register("gmd", ManagedVirtualDevice::class.java) {
                        device = "Pixel 2"

                        apiLevel = androidTestApiLevel
                        systemImageSource = "google-atd"
                    }
                }
            }
            unitTests.all {
                configureTestTask(it)
            }
        }
    }

    componentsExtension.apply {
        beforeVariants(selector().all()) { variant ->
            val allowHostTest = !variantFilterHostTest || true
            val allowDeviceTest =
                variant.name in Const.ALLOWED_DEBUG_ONLY_VARIANTS ||
                    !variantFilterDeviceTest

            (variant as? HasHostTestsBuilder)?.hostTests?.apply {
                get(HostTestBuilder.UNIT_TEST_TYPE)?.apply {
                    if (hasUnitTestSourceSet && allowHostTest) {
                        enable = true
                        enableCodeCoverage = true
                    } else {
                        enable = false
                    }
                }
            }

            (variant as? HasDeviceTestsBuilder)
                ?.deviceTests
                ?.get(
                    DeviceTestBuilder.ANDROID_TEST_TYPE,
                )?.apply {
                    if (hasTestPlugin || (hasAndroidTestSourceSet && allowDeviceTest)) {
                        enable = true
                        /**
                         * Some of 3rd party library causes the following error with JaCoCo.
                         *
                         * Caused by: java.io.IOException:
                         *   Error while instrumenting Xxx.class with JaCoCo 0.8.13.202504020838/78d5eff.
                         *   at org.jacoco.core.instr.Instrumenter.instrumentError(Instrumenter.java:161)
                         *   at com.android.build.gradle.internal.dependency.JacocoInstrumentationService$Instrumenter.instrument(JacocoInstrumentationService.kt:108)
                         */
                        enableCodeCoverage = false
                    } else {
                        enable = false
                    }
                }
        }
    }

    tasks.withType<Test>().configureEach {
        // Disable retry for screenshot tests because it is not supported.
        if (name.startsWith("validate") && name.endsWith("ScreenshotTest")) {
            return@configureEach
        }

        develocity.testRetry {
            maxRetries.set(
                getProperty("build.unittest.retry.max", "0").toIntOrZero(),
            )
            maxFailures.set(
                getProperty("build.unittest.retry.maxfailures", "0").toIntOrZero(),
            )
            failOnPassedAfterRetry.set(
                getProperty("bulid.unittest.retry.treatasfail", "false").toBoolean(),
            )
        }

        timeout.set(
            Duration.ofMinutes(
                project.getProperty("build.timeout.unittest").toLong(),
            ),
        )
    }
}

@Suppress("UnstableApiUsage")
internal fun Project.configureTestDependencies() {
    dependencies {
        testImplementation(libs, "junit4")
        testImplementation(libs, "robolectric")

        testImplementation(libs, "mockito-core")

        pluginManager.withPlugin(Const.KOTLIN_ANDROID_PLUGIN_ID) {
            testImplementation(libs, "kotlin-test-junit")
            testImplementation(libs, "kotlinx-coroutines-test")
            testImplementation(libs, "mockito-kotlin")
        }

        addBundle("testImplementation", androidxLibs, "test")

        testImplementation(googleLibs, "truth")

        addBundle("androidTestImplementation", androidxLibs, "test")

        androidTestUtil(androidxLibs, "test-orchestrator")
        addBundle("androidTestImplementation", androidxLibs, "espresso")
    }
}

@Suppress("UnstableApiUsage")
internal fun Project.configureTestProjectDependencies() {
    dependencies {
        implementation(libs, "junit4")

        addBundle("implementation", androidxLibs, "test")
        addBundle("implementation", androidxLibs, "espresso")
        androidTestUtil(androidxLibs, "test-orchestrator")
    }
}
