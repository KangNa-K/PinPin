package com.pinpin.app.ball

import android.app.UiAutomation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.SystemClock
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class BallWindowGestureTest {
    @Test fun minimizedPinCanContinueDraggingAfterPauseAndRestoreOnTap() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val automation = instrumentation.uiAutomation
        automation.executeShellCommand("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow").use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
        }
        val manager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val restored = CountDownLatch(1)
        val laidOut = CountDownLatch(1)
        lateinit var ball: BallView
        lateinit var params: WindowManager.LayoutParams
        val bounds = manager.maximumWindowMetrics.bounds
        instrumentation.runOnMainSync {
            ball = BallView(context).apply {
                setBallImageBitmap(Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888))
                onTap = { restored.countDown() }
                onSwipeDown = { false }
                attachedDisplayWidth = bounds.width()
                attachedDisplayHeight = bounds.height()
            }
            params = WindowManager.LayoutParams(
                ball.minimumWidth, ball.minimumHeight,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = bounds.width() / 4
                y = bounds.height() / 3
            }
            ball.attachedParams = params
            ball.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> laidOut.countDown() }
            manager.addView(ball, params)
        }
        try {
            assertTrue("Thumbnail window was not laid out", laidOut.await(3, TimeUnit.SECONDS))
            val location = IntArray(2)
            instrumentation.runOnMainSync { ball.getLocationOnScreen(location) }
            val x = location[0] + ball.width / 2f
            val y = location[1] + ball.height / 2f
            val initialX = params.x
            val step = ball.width
            val downTime = SystemClock.uptimeMillis()
            inject(automation, downTime, MotionEvent.ACTION_DOWN, x, y)
            SystemClock.sleep(ViewConfiguration.getLongPressTimeout().toLong() + 100)
            inject(automation, downTime, MotionEvent.ACTION_MOVE, x + step, y)
            SystemClock.sleep(650)
            instrumentation.waitForIdleSync()
            assertEquals("Thumbnail must follow the first drag", initialX + step, params.x)
            assertTrue("Pausing a drag disabled the thumbnail", ball.isEnabled)

            inject(automation, downTime, MotionEvent.ACTION_MOVE, x + 2 * step, y)
            instrumentation.waitForIdleSync()
            assertEquals("Thumbnail must follow the rest of the drag", initialX + 2 * step, params.x)
            inject(automation, downTime, MotionEvent.ACTION_UP, x + 2 * step, y)
            SystemClock.sleep(350) // Let the snap-to-edge animation finish before tapping.

            instrumentation.runOnMainSync { ball.getLocationOnScreen(location) }
            val tapX = location[0] + ball.width / 2f
            val tapY = location[1] + ball.height / 2f
            val tapTime = SystemClock.uptimeMillis()
            inject(automation, tapTime, MotionEvent.ACTION_DOWN, tapX, tapY)
            inject(automation, tapTime, MotionEvent.ACTION_UP, tapX, tapY)
            assertTrue("Tapping the thumbnail did not restore the pin", restored.await(3, TimeUnit.SECONDS))
        } finally {
            instrumentation.runOnMainSync { manager.removeViewImmediate(ball) }
        }
    }

    @Test fun earlyDragCanPauseAndContinueSelectionAfterOverlayIsAdded() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val automation = instrumentation.uiAutomation
        automation.executeShellCommand("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow").use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
        }
        val manager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val armed = CountDownLatch(1)
        val confirmed = CountDownLatch(1)
        var result: Rect? = null
        var cancelled = false
        lateinit var ball: BallView
        lateinit var overlay: SelectionOverlayView
        var overlayAdded = false
        var ballAdded = false
        val location = IntArray(2)
        try {
            instrumentation.runOnMainSync {
                ball = BallView(context)
                overlay = SelectionOverlayView(context)
                overlay.listener = object : SelectionOverlayView.Listener {
                    override fun onConfirm(rect: Rect) { result = rect; confirmed.countDown() }
                    override fun onCancel() { cancelled = true; confirmed.countDown() }
                }
                ball.setHost(object : BallView.Host {
                    override fun onArm(originX: Int, originY: Int) {
                        val bounds = manager.maximumWindowMetrics.bounds
                        manager.addView(overlay, overlay.layoutParamsForScreen(bounds.width(), bounds.height()))
                        overlayAdded = true
                        overlay.forceArm(originX.toFloat(), originY.toFloat(), ball.selectionTouchX, ball.selectionTouchY)
                        ball.enterSelecting()
                        ball.alpha = 0f
                        armed.countDown()
                    }
                    override fun onSelectDone(rectInScreen: Rect) = Unit
                    override fun onCancel() { cancelled = true; confirmed.countDown() }
                })
                ball.setArmRedirect { overlay.onTouchEvent(it) }
                val params = WindowManager.LayoutParams(ball.minimumWidth, ball.minimumHeight,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = 200
                    y = 400
                }
                ball.attachedParams = params
                manager.addView(ball, params)
                ballAdded = true
            }
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync { ball.getLocationOnScreen(location) }
            val x = location[0] + ball.width / 2f
            val y = location[1] + ball.height / 2f
            val downTime = SystemClock.uptimeMillis()
            inject(automation, downTime, MotionEvent.ACTION_DOWN, x, y)
            inject(automation, downTime, MotionEvent.ACTION_MOVE, x - 100f, y + 100f)
            SystemClock.sleep(600)
            assertTrue("Ball did not arm", armed.await(3, TimeUnit.SECONDS))
            inject(automation, downTime, MotionEvent.ACTION_MOVE, x + 200f, y + 300f)
            inject(automation, downTime, MotionEvent.ACTION_UP, x + 220f, y + 320f)
            instrumentation.runOnMainSync {
                var pin: android.view.View? = null
                fun find(view: android.view.View) {
                    if (view.contentDescription == "钉图") pin = view
                    if (view is android.view.ViewGroup) {
                        for (i in 0 until view.childCount) find(view.getChildAt(i))
                    }
                }
                find(overlay)
                pin?.performClick()
            }
            assertTrue("Selection did not receive release", confirmed.await(3, TimeUnit.SECONDS))
            assertFalse("Adding overlay cancelled the original input stream", cancelled)
            val actual = requireNotNull(result)
            val expected = Rect((x - 100).toInt(), (y + 100).toInt(), (x + 220).toInt(), (y + 320).toInt())
            assertTrue("Expected $expected but was $actual", listOf(
                actual.left - expected.left, actual.top - expected.top,
                actual.right - expected.right, actual.bottom - expected.bottom
            ).all { kotlin.math.abs(it) <= 2 })
        } finally {
            instrumentation.runOnMainSync {
                if (overlayAdded) manager.removeViewImmediate(overlay)
                if (ballAdded) manager.removeViewImmediate(ball)
            }
        }
    }

    private fun inject(automation: UiAutomation, downTime: Long, action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        try {
            assertTrue(automation.injectInputEvent(event, true))
        } finally {
            event.recycle()
        }
    }
}
