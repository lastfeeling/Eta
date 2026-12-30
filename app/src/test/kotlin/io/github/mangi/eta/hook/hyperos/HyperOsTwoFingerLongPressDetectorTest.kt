package io.github.mangi.eta.hook.hyperos

import android.app.Application
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class HyperOsTwoFingerLongPressDetectorTest {

    private class Harness(var enabled: Boolean = true, val moveSlopPx: Float = 60f) {
        var triggerCount = 0
        var scheduledRunnable: Runnable? = null
        var scheduledDelayMs: Long? = null

        val detector = HyperOsTwoFingerLongPressDetector(
            enabled = { enabled },
            moveSlopPx = { moveSlopPx },
            scheduleDelayed = { runnable, delayMs ->
                scheduledRunnable = runnable
                scheduledDelayMs = delayMs
                true
            },
            cancelScheduled = { runnable ->
                if (scheduledRunnable === runnable) {
                    scheduledRunnable = null
                    scheduledDelayMs = null
                }
            },
            onLongPress = { triggerCount++ },
            holdDurationMs = 500L,
            maxSecondFingerDelayMs = 300L,
        )

        fun fireTimer() {
            val runnable = scheduledRunnable ?: return
            scheduledRunnable = null
            scheduledDelayMs = null
            runnable.run()
        }
    }

    @Test
    fun `双指近乎同时按下并静止满阈值后触发一次`() {
        val harness = Harness()
        dispatch(harness, multiTouch(MotionEvent.ACTION_DOWN, 100L, 100L, p(0, 300f, 800f)))
        dispatch(
            harness,
            multiTouch(
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                100L,
                160L,
                p(0, 305f, 805f),
                p(1, 700f, 820f),
            ),
        )

        assertEquals(500L, harness.scheduledDelayMs)
        assertTrue(harness.detector.isActive)

        // 阈值内轻微抖动仍允许触发。
        dispatch(
            harness,
            multiTouch(
                MotionEvent.ACTION_MOVE,
                100L,
                400L,
                p(0, 320f, 815f),
                p(1, 715f, 830f),
            ),
        )
        assertTrue(harness.scheduledRunnable != null)

        harness.fireTimer()
        assertEquals(1, harness.triggerCount)
        assertFalse(harness.detector.isActive)

        // 触发后继续按住不会重复触发。
        dispatch(
            harness,
            multiTouch(
                MotionEvent.ACTION_MOVE,
                100L,
                900L,
                p(0, 320f, 815f),
                p(1, 715f, 830f),
            ),
        )
        assertEquals(1, harness.triggerCount)
    }

    @Test
    fun `三指手势立即取消双指计时`() {
        val harness = Harness()
        dispatch(harness, multiTouch(MotionEvent.ACTION_DOWN, 100L, 100L, p(0, 200f, 800f)))
        dispatch(
            harness,
            multiTouch(
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                100L,
                130L,
                p(0, 200f, 800f),
                p(1, 500f, 800f),
            ),
        )
        assertTrue(harness.scheduledRunnable != null)

        dispatch(
            harness,
            multiTouch(
                MotionEvent.ACTION_POINTER_DOWN or (2 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                100L,
                160L,
                p(0, 200f, 800f),
                p(1, 500f, 800f),
                p(2, 800f, 800f),
            ),
        )
        assertTrue(harness.scheduledRunnable == null)
        assertEquals(0, harness.triggerCount)
    }

    @Test
    fun `双指缩放滑动超过阈值立即取消`() {
        val harness = Harness(moveSlopPx = 50f)
        dispatch(harness, multiTouch(MotionEvent.ACTION_DOWN, 100L, 100L, p(0, 300f, 800f)))
        dispatch(
            harness,
            multiTouch(
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                100L,
                120L,
                p(0, 300f, 800f),
                p(1, 700f, 800f),
            ),
        )
        assertTrue(harness.scheduledRunnable != null)

        dispatch(
            harness,
            multiTouch(
                MotionEvent.ACTION_MOVE,
                100L,
                260L,
                p(0, 230f, 800f),
                p(1, 770f, 800f),
            ),
        )
        assertTrue(harness.scheduledRunnable == null)
        assertEquals(0, harness.triggerCount)
    }

    @Test
    fun `单指长按或第二指落指过慢不触发`() {
        val harness = Harness()
        dispatch(harness, multiTouch(MotionEvent.ACTION_DOWN, 100L, 100L, p(0, 300f, 800f)))
        assertTrue(harness.scheduledRunnable == null)

        // 超过 300ms 才落下第二指，避免游戏/单指拖拽误触。
        dispatch(
            harness,
            multiTouch(
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                100L,
                500L,
                p(0, 300f, 800f),
                p(1, 700f, 800f),
            ),
        )
        assertTrue(harness.scheduledRunnable == null)
        assertEquals(0, harness.triggerCount)
    }

    @Test
    fun `抬起一指后再补指不重新武装且开关关闭不触发`() {
        val harness = Harness()
        dispatch(harness, multiTouch(MotionEvent.ACTION_DOWN, 100L, 100L, p(0, 300f, 800f)))
        dispatch(
            harness,
            multiTouch(
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                100L,
                130L,
                p(0, 300f, 800f),
                p(1, 700f, 800f),
            ),
        )
        dispatch(
            harness,
            multiTouch(
                MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                100L,
                200L,
                p(0, 300f, 800f),
                p(1, 700f, 800f),
            ),
        )
        assertTrue(harness.scheduledRunnable == null)

        dispatch(
            harness,
            multiTouch(
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                100L,
                240L,
                p(0, 300f, 800f),
                p(1, 700f, 800f),
            ),
        )
        assertTrue(harness.scheduledRunnable == null)

        // 关闭开关后即使双指静止按下也不会武装。
        harness.enabled = false
        dispatch(harness, multiTouch(MotionEvent.ACTION_UP, 100L, 260L, p(0, 300f, 800f)))
        dispatch(harness, multiTouch(MotionEvent.ACTION_DOWN, 400L, 400L, p(0, 300f, 800f)))
        dispatch(
            harness,
            multiTouch(
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                400L,
                430L,
                p(0, 300f, 800f),
                p(1, 700f, 800f),
            ),
        )
        assertTrue(harness.scheduledRunnable == null)
        assertEquals(0, harness.triggerCount)
    }

    private data class PointerSpec(val id: Int, val x: Float, val y: Float)

    private fun p(id: Int, x: Float, y: Float) = PointerSpec(id, x, y)

    private fun multiTouch(
        action: Int,
        downTime: Long,
        eventTime: Long,
        vararg pointers: PointerSpec,
    ): MotionEvent {
        val properties = Array(pointers.size) { index ->
            MotionEvent.PointerProperties().apply {
                id = pointers[index].id
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        }
        val coords = Array(pointers.size) { index ->
            MotionEvent.PointerCoords().apply {
                x = pointers[index].x
                y = pointers[index].y
                pressure = 1f
                size = 1f
            }
        }
        return MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            pointers.size,
            properties,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            android.view.InputDevice.SOURCE_TOUCHSCREEN,
            0,
        )
    }

    private fun dispatch(harness: Harness, event: MotionEvent) {
        try {
            harness.detector.onMotionEvent(event)
        } finally {
            event.recycle()
        }
    }
}
