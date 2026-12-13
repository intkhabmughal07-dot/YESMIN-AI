package com.yesmin.ai.device

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.accessibilityservice.GestureDescription
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import com.yesmin.ai.YesminApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * Acts only on explicit user commands. Shows a persistent notification while enabled.
 * Password fields are never read. No event content is stored or transmitted passively.
 */
class YesminAccessibilityService : AccessibilityService() {
    companion object { @Volatile var instance: YesminAccessibilityService? = null }
    private var bubble: View? = null

    override fun onServiceConnected() {
        instance = this
        val n = Notification.Builder(this, "status").setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("YESMIN screen access is ON")
            .setContentText("Turn it off anytime in Settings → Accessibility.").setOngoing(true).build()
        getSystemService(NotificationManager::class.java).notify(1001, n)
        val app = YesminApp.instance
        app.appScope.launch { if (app.settingsRepo.flow.first().bubble) showBubble() }
    }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean {
        instance = null; hideBubble()
        getSystemService(NotificationManager::class.java).cancel(1001)
        return super.onUnbind(intent)
    }

    fun back() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun home() = performGlobalAction(GLOBAL_ACTION_HOME)
    fun recents() = performGlobalAction(GLOBAL_ACTION_RECENTS)

    private fun findScrollable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isScrollable) return n
        for (i in 0 until n.childCount) findScrollable(n.getChild(i))?.let { return it }
        return null
    }
    fun scroll(forward: Boolean): Boolean {
        val node = findScrollable(rootInActiveWindow) ?: return false
        return node.performAction(if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
    }
    fun clickText(text: String): Boolean {
        val nodes = rootInActiveWindow?.findAccessibilityNodeInfosByText(text) ?: return false
        for (n in nodes) {
            var c: AccessibilityNodeInfo? = n
            while (c != null && !c.isClickable) c = c.parent
            if (c?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        }
        return false
    }
    fun tap(x: Float, y: Float): Boolean {
        val p = Path().apply { moveTo(x, y) }
        return dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 60)).build(), null, null)
    }

    fun selectedText(): String? {
        fun walk(n: AccessibilityNodeInfo?): String? {
            if (n == null) return null
            val t = n.text?.toString()
            if (t != null && n.textSelectionStart >= 0 && n.textSelectionEnd > n.textSelectionStart && n.textSelectionEnd <= t.length)
                return t.substring(n.textSelectionStart, n.textSelectionEnd)
            for (i in 0 until n.childCount) walk(n.getChild(i))?.let { return it }
            return null
        }
        return walk(rootInActiveWindow)
    }

    /** Text + button/element list of the current screen (passwords are skipped). */
    fun screenText(): String {
        val root = rootInActiveWindow ?: return "(no accessible content)"
        val sb = StringBuilder(); var count = 0
        fun walk(nd: AccessibilityNodeInfo?) {
            if (nd == null || count > 350) return
            if (nd.isPassword) { sb.append("- [password field hidden]\n") } else {
                val label = (nd.text ?: nd.contentDescription)?.toString()?.take(200)
                val kind = nd.className?.toString()?.substringAfterLast('.') ?: ""
                if (!label.isNullOrBlank() || nd.isClickable) {
                    count++
                    sb.append("- ").append(kind)
                    if (nd.isClickable) sb.append(" [clickable]")
                    if (nd.isScrollable) sb.append(" [scrollable]")
                    if (!label.isNullOrBlank()) sb.append(": ").append(label)
                    sb.append('\n')
                }
            }
            for (i in 0 until nd.childCount) walk(nd.getChild(i))
        }
        walk(root)
        return sb.toString().ifBlank { "(empty screen)" }
    }

    suspend fun screenshot(): Bitmap? = suspendCancellableCoroutine { c ->
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(r: ScreenshotResult) {
                val hw = r.hardwareBuffer
                val b = Bitmap.wrapHardwareBuffer(hw, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                hw.close(); c.resume(b)
            }
            override fun onFailure(code: Int) { c.resume(null) }
        })
    }
    /** Hides our floating button so it is not in the screenshot. */
    suspend fun captureClean(): Bitmap? {
        bubble?.visibility = View.INVISIBLE; delay(250)
        val b = screenshot(); bubble?.visibility = View.VISIBLE; return b
    }

    fun showBubble() {
        if (bubble != null) return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val d = resources.displayMetrics.density; val size = (56 * d).toInt()
        val lp = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL; x = (8 * d).toInt() }
        val tv = TextView(this).apply {
            text = "Y"; setTextColor(Color.WHITE); textSize = 22f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF8B5CF6.toInt(), 0xFF3B82F6.toInt())).apply { shape = GradientDrawable.OVAL }
            alpha = 0.92f; contentDescription = "YESMIN screen assistant"
        }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        tv.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - sx; val dy = e.rawY - sy
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    if (moved) { lp.x = ox - dx.toInt(); lp.y = oy + dy.toInt(); wm.updateViewLayout(v, lp) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) YesminApp.instance.appScope.launch { YesminApp.instance.screenAssist.run() }
                    true
                }
                else -> false
            }
        }
        try { wm.addView(tv, lp); bubble = tv } catch (_: Exception) {}
    }
    fun hideBubble() {
        bubble?.let { try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) } catch (_: Exception) {} }
        bubble = null
    }
}
