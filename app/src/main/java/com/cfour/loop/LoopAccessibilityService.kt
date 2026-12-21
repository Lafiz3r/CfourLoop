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

    private fun getAllRoots(): List<AccessibilityNodeInfo> {
        val list = mutableListOf<AccessibilityNodeInfo>()
        try {
            windows?.forEach { win ->
                win.root?.let { list.add(it) }
            }
        } catch (_: Exception) {
        }
        rootInActiveWindow?.let {
            if (list.isEmpty()) list.add(it)
        }
        return list
    }

    private fun executeMacroStep() {
        val roots = getAllRoots()
        if (roots.isEmpty()) return

        // 1. AŞAMA: Geri sayım bitti, altta "Şimdi kanala abone olabilirsiniz" yazısı çıktı
        val readyToSub = roots.any { hasText(it, "Şimdi kanala abone olabilirsiniz") }
        if (readyToSub) {
            stepLock = true
            handler.postDelayed({
                if (!isRunning) {
                    stepLock = false
                    return@postDelayed
                }

                // YouTube'daki "Abone ol" butonuna bas
                var subClicked = false
                for (r in getAllRoots()) {
                    if (clickYoutubeSubscribe(r)) {
                        subClicked = true
                        break
                    }
                }
                // Metinle bulunamazsa YouTube abone ol butonunun standart sağ-orta bölgesine dokun
                if (!subClicked) {
                    val w = resources.displayMetrics.widthPixels.toFloat()
                    val h = resources.displayMetrics.heightPixels.toFloat()
                    tapPoint(w * 0.82f, h * 0.42f)
                }

                // 2.5 saniye sonra ytLove'a kesin geri dönüş yap
                handler.postDelayed({
                    returnToYtLove()
                }, 2500)
            }, 2000)
            return
        }

        // 2. AŞAMA: YouTube açık ve geri sayım hala devam ediyorsa bekle
        val inYoutube = roots.any { it.packageName?.toString()?.contains("youtube") == true }
        val returnBarVisible = roots.any { hasText(it, "Uygulamaya Geri Dön") }
        if (inYoutube || returnBarVisible) return

        // 3. AŞAMA: ytLove ana ekranındayız ("Değiştir" butonu referans alınır, basılmaz)
        val onYtLoveMain = roots.any { hasText(it, "Değiştir") }
        if (onYtLoveMain) {
            var clicked = false
            for (r in roots) {
                if (clickMainSubscribeButton(r)) {
                    clicked = true
                    break
                }
            }
            // Buton metni okunamazsa doğrudan kırmızı "Abone Ol" butonunun merkezine dokun
            if (!clicked) {
                val w = resources.displayMetrics.widthPixels.toFloat()
                val h = resources.displayMetrics.heightPixels.toFloat()
                tapPoint(w * 0.32f, h * 0.53f)
            }
            stepLock = true
            handler.postDelayed({ stepLock = false }, 4000)
        }
    }

    private fun returnToYtLove() {
        var clicked = false
        for (r in getAllRoots()) {
            if (clickByText(r, "Uygulamaya Geri Dön")) {
                clicked = true
                break
            }
        }
        if (!clicked) {
            val w = resources.displayMetrics.widthPixels.toFloat()
            val h = resources.displayMetrics.heightPixels.toFloat()
            tapPoint(w * 0.50f, h * 0.90f)
        }

        // Hala YouTube'daysa sistem GERİ tuşuyla ytLove'a dön
        handler.postDelayed({
            val stillInYoutube = getAllRoots().any {
                it.packageName?.toString()?.contains("youtube") == true
            }
            if (stillInYoutube) {
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
            handler.postDelayed({ stepLock = false }, 2500)
        }, 1200)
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

    private fun clickYoutubeSubscribe(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        val pkg = node.packageName?.toString() ?: ""
        if (pkg.contains("youtube")) {
            val t = node.text?.toString()?.trim() ?: ""
            val d = node.contentDescription?.toString()?.trim() ?: ""
            val isSubText = t.equals("Abone ol", ignoreCase = true) ||
                    t.equals("Subscribe", ignoreCase = true) ||
                    d.startsWith("Abone ol", ignoreCase = true) ||
                    d.startsWith("Subscribe", ignoreCase = true)

            if (isSubText) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.top > 80 && rect.bottom > rect.top) {
                    if (performClickOrTap(node)) return true
                }
            }
        }
        for (i in 0 until node.childCount) {
            if (clickYoutubeSubscribe(node.getChild(i))) return true
        }
        return false
    }

    private fun clickMainSubscribeButton(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        val screenHeight = resources.displayMetrics.heightPixels
        val t = node.text?.toString()?.trim() ?: ""
        val d = node.contentDescription?.toString()?.trim() ?: ""

        if (t.equals("Abone Ol", ignoreCase = true) || d.equals("Abone Ol", ignoreCase = true)) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val minTop = (screenHeight * 0.35).toInt()
            val maxBottom = (screenHeight * 0.70).toInt()
            if (rect.top > minTop && rect.bottom < maxBottom && rect.width() > 0 && rect.height() > 0) {
                if (tapPoint(rect.centerX().toFloat(), rect.centerY().toFloat())) return true
                if (performClickOrTap(node)) return true
            }
        }
        for (i in 0 until node.childCount) {
            if (clickMainSubscribeButton(node.getChild(i))) return true
        }
        return false
    }

    private fun tapPoint(x: Float, y: Float): Boolean {
        val path = Path().apply {
            moveTo(x, y)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 120))
            .build()
        return dispatchGesture(gesture, null, null)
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
            return tapPoint(rect.centerX().toFloat(), rect.centerY().toFloat())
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
