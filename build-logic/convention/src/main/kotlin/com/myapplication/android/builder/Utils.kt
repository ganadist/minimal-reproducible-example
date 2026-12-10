package com.myapplication.android.builder

import com.android.build.api.dsl.AgpTestSuiteDependencies
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.CommonExtension
import com.android.build.api.dsl.DefaultConfig
import com.android.build.api.dsl.DynamicFeatureExtension
import com.android.build.api.dsl.LibraryDefaultConfig
import com.android.build.api.dsl.LibraryExtension
import com.android.build.api.dsl.TestExtension
import com.android.build.api.variant.AndroidComponentsExtension
import org.gradle.api.Project
import org.gradle.api.artifacts.Dependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.DependencyHandlerScope
import org.gradle.kotlin.dsl.getByType
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date

private typealias AndroidExtension = CommonExtension

@Suppress("DEPRECATION")
internal typealias DeprecatedManagedDeviceInstrumentationTestTask =
    com.android.build.gradle.internal.tasks.ManagedDeviceInstrumentationTestTask

@Suppress("DEPRECATION")
typealias DeprecatedDeviceProviderInstrumentTestTask =
    com.android.build.gradle.internal.tasks.DeviceProviderInstrumentTestTask


internal class ProjectFacts(private val project: Project) {
    val hasUnitTestSourceSet: Boolean by lazy {
        project.computeHasSourceSet("test")
    }
    val hasAndroidTestSourceSet: Boolean by lazy {
        project.computeHasSourceSet("androidTest")
    }
    val hasScreenshotTestSourceSet: Boolean by lazy {
        project.computeHasSourceSet("screenshotTest")
    }

    val hasScreenshotTestKotlinSourceSet: Boolean by lazy {
        project.computeHasKotlinSourceSet(Const.SCREENSHOT_TESTSUITE_NAME)
    }
    val hasJunitTestKotlinSourceSet: Boolean by lazy {
        project.computeHasKotlinSourceSet(Const.JUNIT_TESTSUITE_NAME)
    }
    val hasRoboTestKotlinSourceSet: Boolean by lazy {
        project.computeHasKotlinSourceSet(Const.ROBO_TESTSUITE_NAME)
    }
}

private fun Project.computeHasSourceSet(sourceSet: String): Boolean =
    providers.of(HasSourceFiles::class.java) {
        parameters.sourceDirectories.from(
            Const.SRC_DIRS.map {
                layout.projectDirectory.dir("src/$sourceSet/$it")
            }
        )
    }.get()

private fun Project.computeHasKotlinSourceSet(sourceSet: String): Boolean =
    providers.of(HasSourceFiles::class.java) {
        parameters.sourceDirectories.from(
            layout.projectDirectory.dir("src/$sourceSet/kotlin")
        )
    }.get()

private const val PROJECT_FACTS_EXTENSION_NAME = "lineProjectFacts"

private val Project.facts: ProjectFacts
    get() = extensions.findByName(PROJECT_FACTS_EXTENSION_NAME) as? ProjectFacts
        ?: ProjectFacts(this).also { extensions.add(PROJECT_FACTS_EXTENSION_NAME, it) }

internal fun AndroidExtension.defaultConfig(action: DefaultConfig.() -> Unit) {
    when (this) {
        is LibraryExtension -> {
            defaultConfig(action)
        }

        is ApplicationExtension -> {
            defaultConfig(action)
        }

        is DynamicFeatureExtension -> {
            defaultConfig(action)
        }

        is TestExtension -> {
            defaultConfig(action)
        }

        else -> { }
    }
}

internal fun Project.getProperty(
    propertyName: String,
    defValue: String = "",
): String = providers.gradleProperty(propertyName).getOrElse(defValue)

internal val Project.hasLibPlugin: Boolean
    get() = pluginManager.hasPlugin(Const.ANDROID_LIB_PLUGIN_ID)
internal val Project.hasAppPlugin: Boolean
    get() = pluginManager.hasPlugin(Const.ANDROID_APP_PLUGIN_ID)
internal val Project.hasTestPlugin: Boolean
    get() = pluginManager.hasPlugin(Const.ANDROID_TEST_PLUGIN_ID)

internal val Project.commonExtension: AndroidExtension
    get() = extensions.getByType(CommonExtension::class.java)

internal val Project.componentsExtension: AndroidComponentsExtension<*, *, *>
    get() = extensions.getByType(AndroidComponentsExtension::class.java)

internal fun Project.android(block: AndroidExtension.() -> Unit) {
    commonExtension.block()
}

internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal val Project.androidxLibs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("androidxLibs")

internal val Project.googleLibs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("googleLibs")

internal fun String?.toIntOrZero(): Int = (this ?: "").toIntOrNull() ?: 0

internal fun String.toCamelCase(): String =
    if (isEmpty()) {
        ""
    } else {
        substring(0..0).uppercase() + substring(1)
    }

internal fun getBuildDateTime(): Date {
    val timestamp = System.getenv("BUILD_TIMESTAMP") ?: return Date(0)
    val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z").parse(timestamp, ParsePosition(0))
    if (date == null) {
        System.err.println("Warn: Invalid BUILD_TIMESTAMP \"${timestamp}\": use current Date()")
        return Date()
    }

    return date
}

internal fun Project.execAndStdout(vararg args: String): String {
    val stdout = java.io.ByteArrayOutputStream()
    providers.exec {
        workingDir = rootDir
        commandLine(*args)
        isIgnoreExitValue = true
        standardOutput = stdout
        errorOutput = java.io.OutputStream.nullOutputStream()
    }
    return stdout.toString().trim()
}

internal fun AgpTestSuiteDependencies.implementation(
    catalog: VersionCatalog,
    name: String,
) = implementation.add(catalog.findLibrary(name).get())

internal fun AgpTestSuiteDependencies.runtimeOnly(
    catalog: VersionCatalog,
    name: String,
) = runtimeOnly.add(catalog.findLibrary(name).get())

private fun DependencyHandlerScope.addLibrary(
    configuration: String,
    obj: Any,
    buildFlavor: String = "",
    buildType: String = "",
): Dependency? {
    var tmpConfiguration = ""
    for (c: String in sequenceOf(buildFlavor, buildType, configuration)) {
        if (tmpConfiguration.isEmpty()) {
            tmpConfiguration = c
        } else {
            tmpConfiguration += c.toCamelCase()
        }
    }
    return add(tmpConfiguration, obj)
}

private fun DependencyHandlerScope.addLibrary(
    configuration: String,
    catalog: VersionCatalog,
    name: String,
    buildFlavor: String = "",
    buildType: String = "",
): Dependency? = addLibrary(configuration, catalog.findLibrary(name).get(), buildFlavor, buildType)

internal fun DependencyHandlerScope.addBundle(
    configuration: String,
    catalog: VersionCatalog,
    name: String,
    buildFlavor: String = "",
    buildType: String = "",
): Dependency? = addLibrary(configuration, catalog.findBundle(name).get(), buildFlavor, buildType)

internal fun DependencyHandlerScope.compileOnly(
    catalog: VersionCatalog,
    name: String,
    buildFlavor: String = "",
    buildType: String = "",
) = addLibrary("compileOnly", catalog, name, buildFlavor, buildType)

internal fun DependencyHandlerScope.runtimeOnly(
    catalog: VersionCatalog,
    name: String,
    buildFlavor: String = "",
    buildType: String = "",
) = addLibrary("runtimeOnly", catalog, name, buildFlavor, buildType)

internal fun DependencyHandlerScope.api(
    catalog: VersionCatalog,
    name: String,
    buildFlavor: String = "",
    buildType: String = "",
) = addLibrary("api", catalog, name, buildFlavor, buildType)

internal fun DependencyHandlerScope.implementation(
    catalog: VersionCatalog,
    name: String,
    buildFlavor: String = "",
    buildType: String = "",
) = addLibrary("implementation", catalog, name, buildFlavor, buildType)

internal fun DependencyHandlerScope.testImplementation(
    catalog: VersionCatalog,
    name: String,
    buildFlavor: String = "",
    buildType: String = "",
) = addLibrary("testImplementation", catalog, name, buildFlavor, buildType)

internal fun DependencyHandlerScope.androidTestImplementation(
    catalog: VersionCatalog,
    name: String,
    buildFlavor: String = "",
    buildType: String = "",
) = addLibrary("androidTestImplementation", catalog, name, buildFlavor, buildType)

internal fun DependencyHandlerScope.androidTestUtil(
    catalog: VersionCatalog,
    name: String,
    buildFlavor: String = "",
    buildType: String = "",
) = addLibrary("androidTestUtil", catalog, name, buildFlavor, buildType)

internal fun DependencyHandlerScope.screenshotTestImplementation(
    obj: Any,
    buildFlavor: String = "",
    buildType: String = "",
) = addLibrary("screenshotTestImplementation", obj, buildFlavor, buildType)

internal fun DependencyHandlerScope.screenshotTestImplementation(
    catalog: VersionCatalog,
    name: String,
    buildFlavor: String = "",
    buildType: String = "",
) = screenshotTestImplementation(catalog.findLibrary(name).get(), buildFlavor, buildType)

internal fun String.slice(
    prefix: String,
    suffix: String,
): String {
    assert(startsWith(prefix))
    assert(endsWith(suffix))
    val start = prefix.length
    val end = length - suffix.length
    return substring(start, end)
}

fun isAllowed(
    flavorName: String?,
    buildType: String?,
    isLibrary: Boolean,
) = when (flavorName) {
    "develop" -> {
        buildType == "debug"
    }

    "beta", "staging" -> {
        if (isLibrary) {
            true
        } else {
            buildType != "debug"
        }
    }

    "production", in Const.DOGFOOD_FLAVORS -> {
        buildType == "release"
    }

    else -> {
        true
    }
}

internal val Project.hasUnitTestSourceSet: Boolean
    get() = facts.hasUnitTestSourceSet
internal val Project.hasAndroidTestSourceSet: Boolean
    get() = facts.hasAndroidTestSourceSet
internal val Project.hasScreenshotTestSourceSet: Boolean
    get() = facts.hasScreenshotTestSourceSet

internal val Project.hasScreenshotTestKotlinSourceSet: Boolean
    get() = facts.hasScreenshotTestKotlinSourceSet
internal val Project.hasJunitTestKotlinSourceSet: Boolean
    get() = facts.hasJunitTestKotlinSourceSet
internal val Project.hasRoboTestKotlinSourceSet: Boolean
    get() = facts.hasRoboTestKotlinSourceSet
