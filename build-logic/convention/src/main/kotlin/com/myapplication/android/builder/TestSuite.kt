package com.myapplication.android.builder

import org.gradle.api.Project

internal fun Project.configureTestSuite() {
    val hasLibraryPlugin = pluginManager.hasPlugin(Const.ANDROID_LIB_PLUGIN_ID)
    val hasAppPlugin = pluginManager.hasPlugin(Const.ANDROID_APP_PLUGIN_ID)

    // https://developer.android.com/studio/preview/test-suites#requirements
    if (!(hasAppPlugin || hasLibraryPlugin)) {
        return
    }

    android {
        @Suppress("UnstableApiUsage")
        testOptions.apply {
            // https://developer.android.com/studio/preview/unit-test-suites?hl=en#configure-suite
            customSuites.register("junitTest") {
                hostJar {
                    dependencies {
                        implementation.bundle(libs.findBundle("junit").get())
                    }
                }
                useJunitEngine {
                    includeEngines += setOf("junit-jupiter")
                    enginesDependencies.apply {
                        bundle(libs.findBundle("jupiter-engine").get())
                    }
                }
            }

            // https://developer.android.com/studio/preview/unit-test-suites?hl=en#configure-suite
            customSuites.register("junit4Test") {
                hostJar {
                    dependencies {
                        implementation.bundle(libs.findBundle("junit4").get())
                    }
                }
                useJunitEngine {
                    includeEngines += setOf("junit-vintage")
                    enginesDependencies.apply {
                        bundle(libs.findBundle("vintage-engine").get())
                    }
                }
            }

            // https://developer.android.com/studio/preview/unit-test-suites?hl=en#robolectric
            customSuites.register("roboTest") {
                hostJar {
                    enableAndroidResources = true
                    dependencies {
                        implementation.bundle(libs.findBundle("robolectric").get())
                        implementation.bundle(androidxLibs.findBundle("test").get())
                    }
                }
                useJunitEngine {
                    includeEngines += setOf("robolectric")
                    enginesDependencies.apply {
                        bundle(libs.findBundle("robolectric-engine").get())
                    }
                }
            }

            customSuites.forEach { suite ->
                suite.targetVariants += setOf("release")
                suite.targets.register("default")
                suite.configureTestTasks {
                    failOnNoDiscoveredTests.set(false)
                    // https://docs.junit.org/current/writing-tests/timeouts.html#debugging
                    systemProperty("junit.jupiter.execution.timeout.threaddump.enabled", "true")
                }
            }
        }
    }
}
