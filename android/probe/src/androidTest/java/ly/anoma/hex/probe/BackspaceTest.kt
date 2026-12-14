package ly.anoma.hex.probe

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Run against the selected Hex keyboard, with "Delete words when held" off. */
@RunWith(AndroidJUnit4::class)
class BackspaceTest {
    private val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val density = context.resources.displayMetrics.density
    private val keyboard = InstrumentationRegistry.getArguments().getString("keyboard", "ly.anoma.hex.qa")

    @Test fun tapDeletesOneCharacter() = withEditor {
        val before = length()
        press { }
        await("tap failed") { length() == before - 1 }
        assertStopped()
    }

    @Test fun steadyHold() = checkHold(0f)
    @Test fun driftLeftAfterRepeatStarts() = checkHold(-1.5f * slop)
    @Test fun driftRightAfterRepeatStarts() = checkHold(1.5f * slop)
    @Test fun crossingSlideThresholdAfterRepeatStarts() = checkHold(-65f * density)

    private fun checkHold(dx: Float) = withEditor {
        val before = length()
        press { move ->
            await("repeat never started") { before - length() >= 3 }
            if (dx != 0f) move(dx)
            // Require continued progress in every interval, even after an initial burst.
            repeat(4) { interval ->
                val start = length()
                SystemClock.sleep(350)
                val removed = start - length()
                check(removed >= 2) { "Held Delete stalled in interval $interval after moving ${dx / density} dp ($removed removed)" }
            }
        }
        assertStopped()
    }

    @Test fun earlySlideDeletesOneWordOnLift() = withEditor {
        val before = length()
        press { move ->
            move(-65f * density)
            SystemClock.sleep(650)
            assertEquals(before, length())
        }
        await("slide did not delete the selected word") { length() == before - "four ".length }
        assertStopped()
    }

    @Test fun cancellationStopsAnActiveRepeat() = withEditor {
        val before = length()
        press(cancel = true) {
            await("repeat never started") { before - length() >= 3 }
        }
        assertStopped()
    }

    private fun withEditor(run: Editor.() -> Unit) {
        require(keyboard in setOf("ly.anoma.hex", "ly.anoma.hex.preview", "ly.anoma.hex.qa"))
        val info = automation.serviceInfo
        val original = info.flags
        info.flags = original or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        automation.serviceInfo = info
        try {
            ActivityScenario.launch(EditorActivity::class.java).use { scenario ->
                val editor = Editor(scenario)
                await("Open $keyboard on the test field", 6000) { editor.focused() && deleteBounds() != null }
                editor.run()
            }
        } finally {
            info.flags = original
            automation.serviceInfo = info
        }
    }

    private fun deleteBounds(): Rect? {
        val root = automation.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.root
            ?: return null
        if (root.packageName?.toString() != keyboard) return null
        for (label in listOf("Delete", "删除", "Sil", "Удалить")) {
            val key = root.findAccessibilityNodeInfosByText(label).firstOrNull {
                it.isVisibleToUser && it.contentDescription?.toString() == label
            } ?: continue
            return Rect().also(key::getBoundsInScreen).takeUnless { it.isEmpty }
        }
        return null
    }

    private inner class Editor(private val scenario: ActivityScenario<EditorActivity>) {
        fun focused(): Boolean {
            var active = false
            scenario.onActivity { active = it.editor.hasFocus() && it.editor.hasWindowFocus() }
            return active
        }

        fun length(): Int {
            var count = 0
            scenario.onActivity { count = it.editor.length() }
            return count
        }

        fun assertStopped() {
            SystemClock.sleep(100) // Let the last edit already in flight reach the field.
            val stopped = length()
            SystemClock.sleep(300)
            assertEquals("Deletion continued after the gesture ended", stopped, length())
        }

        fun press(cancel: Boolean = false, hold: ((Float) -> Unit) -> Unit) {
            val key = checkNotNull(deleteBounds())
            check(focused())
            val down = SystemClock.uptimeMillis()
            var x = key.exactCenterX()
            fun send(action: Int) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, key.exactCenterY(), 0)
                try {
                    event.source = InputDevice.SOURCE_TOUCHSCREEN
                    check(automation.injectInputEvent(event, true)) { "Touch injection failed ($action)" }
                } finally {
                    event.recycle()
                }
            }
            send(MotionEvent.ACTION_DOWN)
            var completed = false
            try {
                hold { dx ->
                    x = key.exactCenterX() + dx
                    send(MotionEvent.ACTION_MOVE)
                }
                completed = true
            } finally {
                send(if (completed && !cancel) MotionEvent.ACTION_UP else MotionEvent.ACTION_CANCEL)
            }
        }
    }

    private fun await(message: String, timeout: Long = 2000, ready: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeout
        while (!ready()) {
            check(SystemClock.uptimeMillis() < deadline) { message }
            SystemClock.sleep(25)
        }
    }
}
