package com.couchframe.tv

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout

/**
 * TV input adapter for an ordinary provider WebView or its fullscreen custom view.
 * No DOM clicks, private media endpoints, accessibility service or injected credentials.
 * A real OK release sends a single paired touchscreen gesture at the visible cursor.
 */
internal class ProviderRemote(private val host: FrameLayout, initialTarget: View, initialPointerMode: Boolean = true) {
    private val state = RemotePointerState()
    private var target = initialTarget
    private var pointerMode = initialPointerMode
    private val overlay = object : View(host.context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val x = state.x * width
            val y = state.y * height
            val r = 12f * resources.displayMetrics.density
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r * .35f
            paint.color = Color.BLACK
            canvas.drawCircle(x, y, r, paint)
            paint.strokeWidth = r * .18f
            paint.color = Color.WHITE
            canvas.drawCircle(x, y, r, paint)
            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            canvas.drawCircle(x, y, r * .16f, paint)
        }
    }.apply {
        isFocusable = false
        isClickable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = View.INVISIBLE
    }
    private val hide = Runnable { overlay.visibility = View.INVISIBLE }

    init {
        host.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        focusTarget()
        if (pointerMode) show()
    }

    fun focusTarget() {
        target.isFocusable = true
        target.isFocusableInTouchMode = true
        target.requestFocus()
    }

    fun changeTarget(view: View) {
        target = view
        state.reset()
        host.bringChildToFront(overlay)
        focusTarget()
        if (pointerMode) show()
    }

    fun cancelPress() = state.cancel()

    private fun show() {
        overlay.removeCallbacks(hide)
        overlay.visibility = View.VISIBLE
        overlay.invalidate()
        overlay.postDelayed(hide, 3500)
    }

    fun key(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_MENU) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                pointerMode = !pointerMode
                state.cancel()
                if (pointerMode) show() else {
                    overlay.removeCallbacks(hide)
                    overlay.visibility = View.INVISIBLE
                    // Leave pointer mode without forcing the page back into touch navigation.
                    target.requestFocus()
                }
            }
            return true
        }
        if (!pointerMode) return false
        val direction = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> RemotePointerState.Direction.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> RemotePointerState.Direction.RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> RemotePointerState.Direction.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> RemotePointerState.Direction.DOWN
            else -> null
        }
        if (direction != null) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                state.move(direction, event.repeatCount)
                show()
            }
            return true
        }
        val activate = event.keyCode in setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_SELECT,
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        if (!activate) return false
        if (event.action == KeyEvent.ACTION_DOWN) {
            state.down(event.keyCode, event.repeatCount)
            show()
        } else if (event.action == KeyEvent.ACTION_UP && state.up(event.keyCode, event.isCanceled)) {
            show()
            tap()
        }
        return true
    }

    private fun tap() {
        val view = target
        if (!view.isShown || view.width <= 1 || view.height <= 1) return
        val x = state.x * (view.width - 1)
        val y = state.y * (view.height - 1)
        val time = SystemClock.uptimeMillis()
        // Use the target view's normal touch path, including cross-origin iframe input.
        val down = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(time, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0)
        try {
            down.source = InputDevice.SOURCE_TOUCHSCREEN
            up.source = InputDevice.SOURCE_TOUCHSCREEN
            view.dispatchTouchEvent(down)
            if (view.isAttachedToWindow) view.dispatchTouchEvent(up)
        } finally {
            down.recycle()
            up.recycle()
        }
    }

    fun close() {
        state.cancel()
        overlay.removeCallbacks(hide)
        host.removeView(overlay)
    }
}
