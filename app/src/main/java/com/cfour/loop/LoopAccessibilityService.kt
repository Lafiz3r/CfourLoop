package com.cfour.loop

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button

class LoopAccessibilityService : AccessibilityService() {

    companion object {
        var instance: LoopAccessibilityService? = null
    }

    private var windowManager: WindowManager? = null
    private var floatingBtn: Button? = null
    private var isRunning = false
    private var stepLock = false
    private val handler = Handler(Looper.getMainLooper())

    private val loopRunnable = object : Runnable {
        override fun run() {
            if (isRunning && !stepLock) {
                executeMacroStep()
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        setupFloatingButton()
        handler.post(loopRunnable)
    }

    private fun setupFloatingButton() {
        try {
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
            floatingBtn = Button(this).apply {
                text = "▶ BAŞLAT"
                textSize = 13f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#7e22ce"))
                setPadding(28, 16, 28, 16)
            }

            val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutFlag,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 40
                y = 220
            }

            var initialX = 0
            var initialY = 0
            var initialTouchX = 0f
            var initialTouchY = 0f
            var isDragging = false

            floatingBtn?.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        isDragging = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - initialTouchX).toInt()
                        val dy = (event.rawY - initialTouchY).toInt()
                        if (kotlin.math.abs(dx) > 10 || kotlin.math.abs(dy) > 10) {
                            isDragging = true
                            params.x = initialX + dx
                            params.y = initialY + dy
                            windowManager?.updateViewLayout(floatingBtn, params)
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!isDragging) {
                            toggleMacro()
                        }
                        true
                    }
                    else -> false
                }
            }

            windowManager?.addView(floatingBtn, params)
        } catch (_: Exception) {
        }
    }

    private fun toggleMacro() {
        isRunning = !isRunning
        stepLock = false
        floatingBtn?.apply {
            text = if (isRunning) "⏸ DURDUR" else "▶ BAŞLAT"
            setBackgroundColor(
                if (isRunning) Color.parseColor("#dc2626") else Color.parseColor("#7e22ce")
            )
        }
    }

    private fun executeMacroStep() {
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: ""

        // 1. Durum: Geri sayım bitti, altta "Şimdi kanala abone olabilirsiniz." yazısı göründü
        if (hasText(root, "Şimdi kanala abone olabilirsiniz")) {
            stepLock = true
            handler.postDelayed({
                if (!isRunning) {
                    stepLock = false
                    return@postDelayed
                }
                val currentRoot = rootInActiveWindow
                if (currentRoot != null) {
                    // YouTube üzerindeki "Abone ol" butonuna bas
                    clickSubscribeButton(currentRoot)
                    // 1.5 saniye sonra alttaki "Uygulamaya Geri Dön" butonuna bas
                    handler.postDelayed({
                        val afterSubRoot = rootInActiveWindow
                        if (afterSubRoot != null) {
                            clickByText(afterSubRoot, "Uygulamaya Geri Dön")
                        }
                        handler.postDelayed({ stepLock = false }, 2500)
                    }, 1500)
                } else {
                    stepLock = false
                }
            }, 2000) // Yazı çıktıktan tam 2 saniye sonra işlem başlar
            return
        }

        // 2. Durum: ytLove ana ekranındayız ve geri sayım yok (3. Görsel)
        if (!pkg.contains("youtube") && !hasText(root, "Saniye")) {
            val clicked = clickMainSubscribeButton(root)
            if (clicked) {
                stepLock = true
                handler.postDelayed({ stepLock = false }, 3500)
            }
        }
    }

    private fun hasText(node: AccessibilityNodeInfo?, query: String): Boolean {
        if (node == null) return false
        val t = node.text?.toString() ?: ""
        val d = node.contentDescription?.toString() ?: ""
        if (t.contains(query, ignoreCase = true) || d.contains(query, ignoreCase = true)) {
            return true
        }
        for (i in 0 until node.childCount) {
            if (hasText(node.getChild(i), query)) return true
        }
        return false
    }

    private fun clickByText(node: AccessibilityNodeInfo?, query: String): Boolean {
        if (node == null) return false
        val t = node.text?.toString() ?: ""
        val d = node.contentDescription?.toString() ?: ""
        if (t.contains(query, ignoreCase = true) || d.contains(query, ignoreCase = true)) {
            if (performClickOrTap(node)) return true
        }
        for (i in 0 until node.childCount) {
            if (clickByText(node.getChild(i), query)) return true
        }
        return false
    }

    // YouTube içindeki "Abone ol" butonunu bulur (ekranın üst/orta kısmındaki)
    private fun clickSubscribeButton(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        val t = node.text?.toString()?.trim() ?: ""
        val d = node.contentDescription?.toString()?.trim() ?: ""
        if (t.equals("Abone ol", ignoreCase = true) || d.startsWith("Abone ol", ignoreCase = true)) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (rect.top > 100 && rect.bottom < 1600) {
                if (performClickOrTap(node)) return true
            }
        }
        for (i in 0 until node.childCount) {
            if (clickSubscribeButton(node.getChild(i))) return true
        }
        return false
    }

    // ytLove ana arayüzündeki orta kırmızı "Abone Ol" butonunu bulur (alt sekmedeki menü ikonunu atlar)
    private fun clickMainSubscribeButton(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        val t = node.text?.toString()?.trim() ?: ""
        if (t.equals("Abone Ol", ignoreCase = true)) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            // Alt navigasyon barındaki küçük "Abone Ol" sekmesini elemek için Y konumunu kontrol ediyoruz
            if (rect.top in 400..1500) {
                if (performClickOrTap(node)) return true
            }
        }
        for (i in 0 until node.childCount) {
            if (clickMainSubscribeButton(node.getChild(i))) return true
        }
        return false
    }

    private fun performClickOrTap(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable) {
                if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            }
            current = current.parent
        }
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.isEmpty) {
            val path = Path().apply {
                moveTo(rect.centerX().toFloat(), rect.centerY().toFloat())
            }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 80))
                .build()
            return dispatchGesture(gesture, null, null)
        }
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {
        isRunning = false
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        handler.removeCallbacks(loopRunnable)
        if (floatingBtn != null) {
            try {
                windowManager?.removeView(floatingBtn)
            } catch (_: Exception) {
            }
        }
    }
}
