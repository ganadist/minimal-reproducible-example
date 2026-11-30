import DummyRepository.DummyResult
import android.app.Activity
import android.os.Bundle
import android.os.Looper
import android.widget.TextView
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mockito.mock
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension
import kotlin.test.Test
import kotlin.test.assertSame
import kotlin.test.assertTrue

@ExtendWith(RobolectricExtension::class)
class DummyTest {
    @Test
    fun activityGoesThroughLifecycle() {
        Robolectric.buildActivity(TestActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            assertSame(activity.textView.getText().toString(), "Hello")

            controller.pause().stop().destroy()
            assertTrue(activity.isDestroyed())
        }
    }

    @Test
    fun runsOnMainThread() {
        assertTrue(Looper.getMainLooper().isCurrentThread())
    }

    /** An activity with a programmatic layout. */
    companion object {
        class TestActivity : Activity() {
            lateinit var textView: TextView

            protected override fun onCreate(savedInstanceState: Bundle?) {
                super.onCreate(savedInstanceState)
                textView = TextView(this)
                textView.setText("Hello")
                setContentView(textView)
            }
        }
    }
}
