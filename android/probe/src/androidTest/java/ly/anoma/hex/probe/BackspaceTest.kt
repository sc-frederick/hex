package ly.anoma.hex.probe

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.os.Bundle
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

/** Run against the selected Hex keyboard in character or whole-word mode. */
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

    @Test fun tapDeletesOneEmojiSequence() = withEditor {
        val family = "👨‍👩‍👧‍👦"
        prepare("one $family", 4 + family.length, 4 + family.length)
        press { }
        await("Delete split an emoji sequence") { length() == 4 }
    }

    @Test fun deleteSelectionThenOneCharacter() = withEditor {
        prepare("one two three", 4, 7)
        press { }
        await("selection not deleted") { length() == 10 && selected() == 0 }
        press { }
        await("second tap after selection failed") { length() == 9 }
    }

    @Test fun steadyHold() = checkHold(0f)
    @Test fun smallDriftAfterRepeatStarts() = checkHold(-0.5f * slop)
    @Test fun justPastTouchSlopAfterRepeatStarts() = checkHold(-slop - 1f)
    @Test fun driftLeftAfterRepeatStarts() = checkHold(-1.5f * slop, observeMs = 5500)
    @Test fun driftRightAfterRepeatStarts() = checkHold(1.5f * slop)
    @Test fun crossingSlideThresholdAfterRepeatStarts() = checkHold(-65f * density)

    private fun checkHold(dx: Float, observeMs: Long = 1400) = withEditor {
        press { move ->
            val start = SystemClock.uptimeMillis()
            val initial = length()
            await("repeat never started") { length() < initial }
            // The fixture ends in "four ". A word repeat removes all five at once and
            // the first gap can be as long as 1000 ms, well beyond a character interval.
            val words = initial - length() >= "four ".length
            val gap = if (words) 1350L else 350L
            val mode = if (words) "word" else "character"
            val samples = mutableListOf<String>()
            fun sample() {
                samples += "${SystemClock.uptimeMillis() - start}ms/-${initial - length()}"
            }
            fun progress(phase: String) {
                val before = length()
                await("$mode deletion stalled $phase at ${dx / density} dp", gap) { length() < before }
                sample()
            }
            try {
                sample()
                repeat(2) { progress("before movement") }
                if (dx != 0f) move(dx)
                val movedAt = SystemClock.uptimeMillis()
                // Check several repeats and keep observing for at least 1.4 seconds.
                var advances = 0
                do {
                    progress("during hold")
                    advances++
                } while (advances < 3 || SystemClock.uptimeMillis() - movedAt < observeMs)
            } finally {
                val trace = "$mode ${dx / density}dp " + samples.joinToString(" ")
                InstrumentationRegistry.getInstrumentation().sendStatus(2, Bundle().apply { putString("hold", trace) })
            }
        }
        assertStopped()
    }

    @Test fun earlySlideDeletesOneWordOnLift() = withEditor {
        val before = length()
        press { move ->
            for (step in 1..5) {
                SystemClock.sleep(20)
                move(-13f * density * step)
            }
            SystemClock.sleep(650)
            assertEquals(before, length())
            check(selected() == "four ".length) { "Expected one word selected, got ${selected()} characters" }
        }
        await("slide did not delete the selected word") { length() == before - "four ".length }
        assertStopped()
    }

    @Test fun cancellationStopsAnActiveRepeat() = withEditor {
        val before = length()
        press(cancel = true) {
            await("repeat never started") { before - length() >= 3 }
        }
        // A first whole-word repeat can be scheduled up to a second after the first deletion.
        assertStopped(1100)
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
                // Accessibility exposes the key while Android is still animating the IME.
                var last: Rect? = null
                var since = SystemClock.uptimeMillis()
                await("Open $keyboard on the test field", 6000) {
                    val bounds = if (editor.focused()) deleteBounds() else null
                    if (bounds != last) {
                        last = bounds
                        since = SystemClock.uptimeMillis()
                    }
                    bounds != null && SystemClock.uptimeMillis() - since >= 350
                }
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

        fun prepare(text: String, start: Int, end: Int) {
            scenario.onActivity {
                it.editor.setText(text)
                it.editor.setSelection(start, end)
            }
            automation.waitForIdle(100, 2000)
        }

        fun selected(): Int {
            var count = 0
            scenario.onActivity { count = kotlin.math.abs(it.editor.selectionEnd - it.editor.selectionStart) }
            return count
        }

        fun assertStopped(quietMs: Long = 300) {
            SystemClock.sleep(100) // Let the last edit already in flight reach the field.
            val stopped = length()
            SystemClock.sleep(quietMs)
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
