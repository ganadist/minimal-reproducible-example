import com.android.build.api.dsl.AgpTestSuiteDependencies
import com.android.build.api.dsl.LibraryExtension
import com.myapplication.android.builder.Const
import com.myapplication.android.builder.componentsExtension
import com.myapplication.android.builder.getTestSuiteUnavailableReason
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.UnknownDomainObjectException
import org.gradle.api.artifacts.dsl.DependencyCollector
import org.gradle.api.artifacts.dsl.DependencyHandler
import org.gradle.kotlin.dsl.extra
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.newInstance

private const val TEST_SUITE_PROJECT_KEY = "build.testSuite.project"

/** The existing JUnit suite's implementation dependencies in an Android library. */
val DependencyHandler.junitTestImplementation: DependencyCollector
    get() = testSuiteProject.addTestSuiteDependency(Const.JUNIT_TESTSUITE_NAME) { implementation }

/** The existing JUnit suite's runtime-only dependencies in an Android library. */
val DependencyHandler.junitTestRuntimeOnly: DependencyCollector
    get() = testSuiteProject.addTestSuiteDependency(Const.JUNIT_TESTSUITE_NAME) { runtimeOnly }

/** The existing JUnit suite's compile-only dependencies in an Android library. */
val DependencyHandler.junitTestCompileOnly: DependencyCollector
    get() = testSuiteProject.addTestSuiteDependency(Const.JUNIT_TESTSUITE_NAME) { compileOnly }

/** The existing Robolectric suite's implementation dependencies in an Android library. */
val DependencyHandler.roboTestImplementation: DependencyCollector
    get() = testSuiteProject.addTestSuiteDependency(Const.ROBO_TESTSUITE_NAME) { implementation }

/** The existing Robolectric suite's runtime-only dependencies in an Android library. */
val DependencyHandler.roboTestRuntimeOnly: DependencyCollector
    get() = testSuiteProject.addTestSuiteDependency(Const.ROBO_TESTSUITE_NAME) { runtimeOnly }

/** The existing Robolectric suite's compile-only dependencies in an Android library. */
val DependencyHandler.roboTestCompileOnly: DependencyCollector
    get() = testSuiteProject.addTestSuiteDependency(Const.ROBO_TESTSUITE_NAME) { compileOnly }

internal fun Project.configureTestSuiteDependencyAccessors() {
    dependencies.extra[TEST_SUITE_PROJECT_KEY] = this
}

private val DependencyHandler.testSuiteProject: Project
    get() = if (extra.has(TEST_SUITE_PROJECT_KEY)) {
        extra[TEST_SUITE_PROJECT_KEY] as Project
    } else {
        throw GradleException(
            "Test suite dependencies require the library convention plugin."
        )
    }

private fun Project.addTestSuiteDependency(
    testsuiteName: String,
    collector: AgpTestSuiteDependencies.() -> DependencyCollector,
): DependencyCollector {
    val result = objects.newInstance<AgpTestSuiteDependencies>().collector()
    componentsExtension.finalizeDsl {
        val testSuite = try {
            extensions.getByType<LibraryExtension>().testOptions.customSuites
                .getByName(testsuiteName)
        } catch (e: UnknownDomainObjectException) {
            val reason = getTestSuiteUnavailableReason(testsuiteName)
                ?: "the test suite is not configured."
            throw GradleException(
                "Test suite '$testsuiteName' is unavailable in project '$path': $reason",
                e
            )
        }

        testSuite.hostJar {
            dependencies.collector().apply {
                bundle(result.dependencies)
                result.dependencyConstraints.get().forEach { addConstraint(it) }
            }
        }
    }
    return result
}
