package com.myapplication.android.builder

import java.time.Duration
import kotlin.collections.plus
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.extra
import org.gradle.kotlin.dsl.newInstance
import org.gradle.process.CommandLineArgumentProvider

private const val TEST_SUITE_UNAVAILABLE_REASON_KEY = "build.testSuite.unavailableReason"

private enum class UnitTestGc(vararg val jvmargs: String) {
    // https://developer.android.com/build/optimize-your-build#experiment-with-the-jvm-parallel-garbage-collector
    PARALLEL("-XX:+UseParallelGC"),

    // https://github.com/android/nowinandroid/pull/1492
    G1("-XX:+UseG1GC", "-XX:SoftRefLRUPolicyMSPerMB=1")
}

internal fun Project.configureTestTask(task: Test) {
    // https://docs.gradle.org/current/dsl/org.gradle.api.tasks.testing.Test.html#N281DB
    // These values can be adjusted on Jenkins job configuration
    val testMaxForks = getProperty("build.unittest.maxforks", "0").toIntOrZero()
    val testForkEvery = getProperty("build.unittest.forkevery", "8").toLong()
    val testHeapSizeMin = getProperty("build.unittest.heapsize.min", "1g")
    val testHeapSizeMax = getProperty("build.unittest.heapsize.max", "6g")
    val testEnableLogging = getProperty("build.unittest.logging", "true").toBoolean()
    val testGcPolicy = getProperty("build.unittest.gc", "parallel").uppercase()
    val testCodeCacheSize = getProperty("build.unittest.codecachesize", "480m")
    val roboDependencyUrlProp = "robolectric.dependency.repo.url"
    val mavenCentralUrl = project.extra["MAVEN_CENTRAL_URL"] as String
    val testGc = UnitTestGc.entries.firstOrNull { it.name == testGcPolicy }
        ?: throw GradleException(
            "Invalid value '$testGcPolicy' for build.unittest.gc. " +
                "Use one of: ${UnitTestGc.entries.joinToString { it.name }}\n" +
                "ex: ./gradlew :xxx:testUnitTest -Pbuild.unittest.gc=g1"
        )

    val testJvmArgs = mutableListOf(
        // https://robolectric.org/getting-started/#running-with-java-17-and-higher
        "--add-opens=java.base/java.lang=ALL-UNNAMED",
        "--add-opens=java.base/java.util=ALL-UNNAMED",
        "--add-opens=java.base/java.io=ALL-UNNAMED",
        "--add-opens=java.base/java.net=ALL-UNNAMED",
        "--add-opens=java.base/java.security=ALL-UNNAMED",
        "--add-opens=java.base/java.text=ALL-UNNAMED",
        "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
        "--add-opens=java.desktop/java.awt.font=ALL-UNNAMED",
        "--add-opens=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED",
        // https://bugs.openjdk.org/browse/JDK-830734
        "--enable-native-access=ALL-UNNAMED",
        // https://github.com/raphw/byte-buddy/issues/612#issuecomment-463618016
        "-Djdk.attach.allowAttachSelf=true",
        // https://github.com/mockito/mockito/issues/3111#issuecomment-2362647742
        "-Xshare:off",
        // https://github.com/android/nowinandroid/blob/7d45eae4f8/gradle.properties#L17
        "-XX:ReservedCodeCacheSize=$testCodeCacheSize"
    ).apply {
        val jvmArgsFromProperty = getProperty("build.unittest.jvmargs")
        if (jvmArgsFromProperty.isNotBlank()) {
            addAll(jvmArgsFromProperty.split(" "))
        }
        addAll(testGc.jvmargs)
    }

    // Host-side counterpart of android.testInstrumentationRunnerArguments.<name>:
    // -Pandroid.testHostsideRunnerArguments.<name>=<value> is forwarded to the
    // unit test JVM as the "build.unittest.test.filters.<name>" system property.
    // Blank values (the gradle.properties defaults) are not forwarded.
    val hostsideRunnerArguments: Map<String, String> = providers
        .gradlePropertiesPrefixedBy(Const.HOSTSIDE_RUNNER_ARGUMENTS_PREFIX)
        .get()
        .filterValues { it.isNotBlank() }
        .mapKeys { (name, _) -> name.removePrefix(Const.HOSTSIDE_RUNNER_ARGUMENTS_PREFIX) }

    with(task) {
        if (testMaxForks == 0) {
            maxParallelForks =
                (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
        } else {
            maxParallelForks = testMaxForks
        }
        minHeapSize = testHeapSizeMin

        // For ScreenshotTest, `android.compose.screenshot.maxHeapSize` property is used.
        if (!name.endsWith("ScreenshotTest")) {
            maxHeapSize = testHeapSizeMax
        }

        jvmArgs = jvmArgs + testJvmArgs

        setForkEvery(testForkEvery)
        // https://docs.junit.org/current/writing-tests/timeouts.html#debugging
        systemProperty("junit.jupiter.execution.timeout.threaddump.enabled", "true")
        systemProperty(roboDependencyUrlProp, mavenCentralUrl)

        if (testEnableLogging) {
            testLogging {
                events("standardOut", "started", "passed", "failed", "skipped")
                showCauses = true
                showExceptions = true
                showStackTraces = true
            }
            systemProperty("robolectric.logging", "stdout")
        }

        timeout.set(
            Duration.ofMinutes(
                getProperty("build.timeout.unittest").toLong()
            )
        )

        failOnNoDiscoveredTests.set(false)

        hostsideRunnerArguments.forEach { (name, value) ->
            systemProperty("build.unittest.test.filters.$name", value)
        }
    }
}

private fun Project.checkTestSuiteAvailability(): Boolean {
    val enableTestsuite = getProperty(
        "android.experimental.testSuiteSupport"
    ).toBoolean()

    if (!enableTestsuite) {
        return false
    }

    if (hasAppPlugin) {
        // We still don't have idea about app module migration
        return false
    }

    // https://developer.android.com/studio/preview/test-suites#requirements
    if (hasLibPlugin) {
        return true
    }

    return false
}

internal fun Project.configureTestSuite() {
    if (!checkTestSuiteAvailability()) {
        return
    }

    componentsExtension.finalizeDsl {
        if (commonExtension.productFlavors.isEmpty()) {
            configureTestSuiteOptions()
        } else {
            extra[TEST_SUITE_UNAVAILABLE_REASON_KEY] = "product flavors are configured."
        }
    }
}

internal fun Project.getTestSuiteUnavailableReason(testsuiteName: String): String? {
    for (key in listOf(
        TEST_SUITE_UNAVAILABLE_REASON_KEY,
        "$TEST_SUITE_UNAVAILABLE_REASON_KEY.$testsuiteName"
    )) {
        if (extra.has(key)) {
            return extra[key] as String
        }
    }
    return null
}

private fun Project.configureTestSuiteOptions() {
    val unitTestApiLevel = getProperty("build.unittest.unittest.sdk").toIntOrZero()
    val testSuiteVariants = getProperty("build.testsuite.variants").split(",").map {
        it.trim()
    }.filter {
        it.isNotEmpty()
    }

    // https://javadoc.io/doc/org.mockito/mockito-core/latest/org.mockito/org/mockito/Mockito.html#mockito-instrumentation
    val mockitoAgentArguments: TestSuiteMockitoAgentArgumentProvider by lazy {
        val mockitoAgent = configurations.create("testSuiteMockitoAgent") {
            isCanBeConsumed = false
        }
        dependencies {
            mockitoAgent(platform(libs.findLibrary("mockito-bom").get()))
            mockitoAgent(libs.findLibrary("mockito-core").get()) {
                isTransitive = false
            }
        }
        objects.newInstance<TestSuiteMockitoAgentArgumentProvider>().apply {
            agentJar.from(mockitoAgent)
        }
    }

    mapOf(
        Const.JUNIT_TESTSUITE_NAME to hasJunitTestKotlinSourceSet,
        Const.ROBO_TESTSUITE_NAME to hasRoboTestKotlinSourceSet,
        Const.SCREENSHOT_TESTSUITE_NAME to hasScreenshotTestKotlinSourceSet
    ).forEach { (suiteName, hasSources) ->
        if (!hasSources) {
            extra["$TEST_SUITE_UNAVAILABLE_REASON_KEY.$suiteName"] =
                "no test sources were found in 'src/$suiteName/kotlin'."
        }
    }

    android {
        @Suppress("UnstableApiUsage")
        testOptions.apply {
            if (hasJunitTestKotlinSourceSet) {
                // https://developer.android.com/studio/preview/unit-test-suites?hl=en#configure-suite
                customSuites.create(Const.JUNIT_TESTSUITE_NAME) {
                    hostJar {
                        dependencies {
                            implementation.add(
                                project.dependencies.platform(
                                    libs.findLibrary("mockito-bom").get()
                                ).get()
                            )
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
            }

            // Robolectric + Jupiter
            if (hasRoboTestKotlinSourceSet) {
                // https://developer.android.com/studio/preview/unit-test-suites?hl=en#robolectric
                customSuites.create(Const.ROBO_TESTSUITE_NAME) {
                    hostJar {
                        enableAndroidResources = true
                        dependencies {
                            implementation.add(
                                project.dependencies.platform(
                                    libs.findLibrary("mockito-bom").get()
                                ).get()
                            )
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
            }

            // Screenshot Testsuite
            if (hasScreenshotTestKotlinSourceSet) {
                val screenshotTestingDifferenceThreshold = getProperty(
                    "build.unittest.screenshot.testing.difference.threshold",
                    "0.00"
                ).toFloat()

                // https://developer.android.com/studio/preview/compose-screenshot-testing-with-testsuites?hl=en
                screenshotTests.create(Const.SCREENSHOT_TESTSUITE_NAME) {
                    engineVersion = libs.findVersion("screenshot-validation").get().requiredVersion
                    imageDifferenceThreshold = screenshotTestingDifferenceThreshold
                    dependencies {
                        implementation(androidxLibs, "compose-ui-tooling")
                        implementation(libs, "screenshot-validation-api")
                    }
                }
            }

            customSuites.forEach { suite ->
                suite.targetVariants += testSuiteVariants
                suite.targets.maybeCreate("default")
                suite.codeCoverage = true
                suite.configureTestTasks {
                    targetSdk = unitTestApiLevel
                    configureTestTask(this)
                }

                if (suite.name == Const.SCREENSHOT_TESTSUITE_NAME) {
                    // pass
                } else {
                    val agentArguments = mockitoAgentArguments
                    suite.configureTestTasks {
                        jvmArgumentProviders.add(agentArguments)
                    }
                }
            }
        }
    }
}

/** Supplies the Mockito agent argument for test suites. */
internal abstract class TestSuiteMockitoAgentArgumentProvider : CommandLineArgumentProvider {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val agentJar: ConfigurableFileCollection

    override fun asArguments(): Iterable<String> = listOf("-javaagent:${agentJar.asPath}")
}
