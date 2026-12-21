package com.cfour.loop

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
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
import android.widget.LinearLayout
import android.widget.TextView

class LoopAccessibilityService : AccessibilityService() {

    companion object {
        var instance: LoopAccessibilityService? = null
    }

    private enum class MacroState {
        IDLE,
        WAITING_COUNTDOWN,
        EXECUTING_ACTION_AND_RETURN
    }

    private var windowManager: WindowManager? = null
    private var controlPanel: LinearLayout? = null
    private var startBtn: Button? = null
    private var modeBtn: Button? = null
    private var infoText: TextView? = null

    private val targetViews = mutableListOf<TargetMarkerView>()
    private var isRunning = false
    private var isLikeMode = false
    private var currentState = MacroState.IDLE
    private var lastMainClickTime = 0L
    private val handler = Handler(Looper.getMainLooper())

    private val prefs by lazy {
        getSharedPreferences("cfour_targets", Context.MODE_PRIVATE)
    }

    private val loopRunnable = object : Runnable {
        override fun run() {
            if (isRunning) {
                executeStateMachine()
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        isLikeMode = prefs.getBoolean("is_like_mode", false)
        setupControlPanel()
        restoreSavedTargets()
        handler.post(loopRunnable)
    }

    private fun overlayLayoutFlag(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun setupControlPanel() {
        try {
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

            controlPanel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#E6131620"))
                setPadding(18, 14, 18, 14)
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            startBtn = Button(this).apply {
                text = "▶ BAŞLAT"
                textSize = 11f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#7e22ce"))
                setPadding(18, 10, 18, 10)
                setOnClickListener { toggleMacro() }
            }

            modeBtn = Button(this).apply {
                text = if (isLikeMode) "👍 LIKE" else "🔔 ABONE"
                textSize = 11f
                setTextColor(Color.WHITE)
                setBackgroundColor(
                    if (isLikeMode) Color.parseColor("#2563eb") else Color.parseColor("#ea580c")
                )
                setPadding(18, 10, 18, 10)
                setOnClickListener { toggleMode() }
            }

            val plusBtn = Button(this).apply {
                text = "+"
                textSize = 14f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#16a34a"))
                setPadding(22, 8, 22, 8)
                setOnClickListener { addNextTarget() }
            }

            val minusBtn = Button(this).apply {
                text = "-"
                textSize = 14f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#dc2626"))
                setPadding(24, 8, 24, 8)
                setOnClickListener { removeLastTarget() }
            }

            val btnParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(6, 0, 0, 0)
            }

            row.addView(startBtn)
            row.addView(modeBtn, btnParams)
            row.addView(plusBtn, btnParams)
            row.addView(minusBtn, btnParams)

            infoText = TextView(this).apply {
                textSize = 10f
                setTextColor(Color.parseColor("#d1d5db"))
                setPadding(4, 8, 4, 0)
            }

            controlPanel?.addView(row)
            controlPanel?.addView(infoText)

            val panelParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayLayoutFlag(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 24
                y = 130
            }

            var initialX = 0
            var initialY = 0
            var initialTouchX = 0f
            var initialTouchY = 0f

            controlPanel?.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = panelParams.x
                        initialY = panelParams.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        panelParams.x = initialX + (event.rawX - initialTouchX).toInt()
                        panelParams.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager?.updateViewLayout(controlPanel, panelParams)
                        true
                    }
                    else -> false
                }
            }

            windowManager?.addView(controlPanel, panelParams)
            updateInfoLabel()
        } catch (_: Exception) {
        }
    }

    private fun toggleMode() {
        isLikeMode = !isLikeMode
        prefs.edit().putBoolean("is_like_mode", isLikeMode).apply()
        modeBtn?.apply {
            text = if (isLikeMode) "👍 LIKE" else "🔔 ABONE"
            setBackgroundColor(
                if (isLikeMode) Color.parseColor("#2563eb") else Color.parseColor("#ea580c")
            )
        }
        updateInfoLabel()
    }

    private fun restoreSavedTargets() {
        val count = prefs.getInt("target_count", 0)
        for (i in 0 until count) {
            val savedX = prefs.getInt("target_${i}_x", 200 + i * 70)
            val savedY = prefs.getInt("target_${i}_y", 500 + i * 70)
            spawnTargetView(i, savedX, savedY)
        }
        updateInfoLabel()
    }

    private fun addNextTarget() {
        val idx = targetViews.size
        if (idx >= 3) return
        val w = resources.displayMetrics.widthPixels
        val h = resources.displayMetrics.heightPixels

        val defaultX = when (idx) {
            0 -> (w * 0.28).toInt()
            1 -> if (isLikeMode) (w * 0.48).toInt() else (w * 0.30).toInt()
            else -> (w * 0.46).toInt()
        }
        val defaultY = when (idx) {
            0 -> (h * 0.51).toInt()
            1 -> (h * 0.44).toInt()
            else -> (h * 0.88).toInt()
        }

        spawnTargetView(idx, defaultX, defaultY)
        saveTargets()
        updateInfoLabel()
    }

    private fun removeLastTarget() {
        if (targetViews.isEmpty()) return
        val last = targetViews.removeAt(targetViews.size - 1)
        try {
            windowManager?.removeView(last)
        } catch (_: Exception) {
        }
        saveTargets()
        updateInfoLabel()
    }

    private fun spawnTargetView(index: Int, startX: Int, startY: Int) {
        val marker = TargetMarkerView(this, index)
        val sizePx = (44 * resources.displayMetrics.density).toInt()

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayLayoutFlag(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
        }

        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f

        marker.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (event.rawX - touchX).toInt()
                    params.y = initY + (event.rawY - touchY).toInt()
                    windowManager?.updateViewLayout(marker, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    saveTargets()
                    true
                }
                else -> false
            }
        }

        marker.layoutParamsRef = params
        targetViews.add(marker)
        windowManager?.addView(marker, params)
    }

    private fun saveTargets() {
        val editor = prefs.edit()
        editor.putInt("target_count", targetViews.size)
        targetViews.forEachIndexed { idx, view ->
            val p = view.layoutParamsRef
            if (p != null) {
                editor.putInt("target_${idx}_x", p.x)
                editor.putInt("target_${idx}_y", p.y)
            }
        }
        editor.apply()
    }

    private fun updateInfoLabel() {
        val actionLabel = if (isLikeMode) "YT Like (👍)" else "YT Abone"
        val status = when (targetViews.size) {
            0 -> "▲1:Arayüz | ●2:$actionLabel | ■3:Geri Dön (+ Bas)"
            1 -> "▲1 Hazır | ●2:$actionLabel için + bas"
            2 -> "▲1 & ●2 Hazır | ■3:Geri Dön için + bas"
            else -> "▲1:Arayüz | ●2:$actionLabel | ■3:Geri Dön (HAZIR)"
        }
        infoText?.text = status
    }

    private fun setMarkersTouchable(touchable: Boolean) {
        val flag = if (touchable) {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        targetViews.forEach { view ->
            val p = view.layoutParamsRef
            if (p != null) {
                p.flags = flag
                try {
                    windowManager?.updateViewLayout(view, p)
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun toggleMacro() {
        isRunning = !isRunning
        currentState = MacroState.IDLE
        lastMainClickTime = 0L
        setMarkersTouchable(!isRunning)
        startBtn?.apply {
            text = if (isRunning) "⏸ DURDUR" else "▶ BAŞLAT"
            setBackgroundColor(
                if (isRunning) Color.parseColor("#dc2626") else Color.parseColor("#7e22ce")
            )
        }
        if (isRunning) {
            val modeText = if (isLikeMode) "LIKE" else "ABONE"
            infoText?.text = "DURUM: $modeText Modu Başlatıldı..."
        } else {
            updateInfoLabel()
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

    private fun getTargetCenter(index: Int): Pair<Float, Float>? {
        if (index !in targetViews.indices) return null
        val view = targetViews[index]
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val cx = loc[0] + (view.width / 2f)
        val cy = loc[1] + (view.height / 2f)
        return Pair(cx, cy)
    }

    private fun executeStateMachine() {
        if (currentState == MacroState.EXECUTING_ACTION_AND_RETURN) return

        val roots = getAllRoots()
        val inYoutube = roots.any { it.packageName?.toString()?.contains("youtube") == true }

        // Süre bittiğinde çıkan uyarı (Hem Abone hem Like modu için)
        val readyToAct = roots.any {
            hasText(it, "Şimdi kanala abone olabilirsiniz") ||
                    hasText(it, "videoyu beğenebilirsiniz") ||
                    hasText(it, "beğenebilirsiniz")
        }

        val hasReturnBar = roots.any {
            hasText(it, "Uygulamaya Geri Dön") ||
                    hasText(it, "abone olabilirsiniz") ||
                    hasText(it, "beğenebilirsiniz")
        }

        val onYtLoveMain = !inYoutube && !hasReturnBar && roots.any { hasText(it, "Değiştir") }

        // 1. DURUM: Geri sayım bitti -> Seçili moda göre 2 numaralı hedefe (●2) bas
        if (readyToAct) {
            currentState = MacroState.EXECUTING_ACTION_AND_RETURN
            infoText?.text = if (isLikeMode) {
                "DURUM: Süre bitti -> ●2 Like Basılıyor"
            } else {
                "DURUM: Süre bitti -> ●2 Abone Olunuyor"
            }

            handler.postDelayed({
                if (!isRunning) return@postDelayed
                val ytTarget = getTargetCenter(1)
                if (ytTarget != null) {
                    tapPoint(ytTarget.first, ytTarget.second)
                }

                // 2.5 saniye sonra 3 numaralı hedefe (■3 Geri Dön) bas
                handler.postDelayed({
                    if (!isRunning) return@postDelayed
                    infoText?.text = "DURUM: ■3 Uygulamaya Dönülüyor"
                    val backTarget = getTargetCenter(2)
                    if (backTarget != null) {
                        tapPoint(backTarget.first, backTarget.second)
                    }

                    // 1.5 saniye sonra hala YouTube'daysak sistem GERİ tuşunu kullan
                    handler.postDelayed({
                        if (!isRunning) return@postDelayed
                        val stillYt = getAllRoots().any {
                            it.packageName?.toString()?.contains("youtube") == true
                        }
                        if (stillYt) {
                            performGlobalAction(GLOBAL_ACTION_BACK)
                        }
                        lastMainClickTime = System.currentTimeMillis()
                        currentState = MacroState.IDLE
                    }, 1500)
                }, 2500)
            }, 2000)
            return
        }

        // 2. DURUM: YouTube açık veya geri sayım devam ediyor -> Bekle
        if (inYoutube || hasReturnBar) {
            currentState = MacroState.WAITING_COUNTDOWN
            infoText?.text = "DURUM: Geri sayım bekleniyor..."
            return
        }

        // 3. DURUM: ytLove ana ekranındayız -> ▲1 hedefine SADECE 1 KEZ bas
        if (onYtLoveMain) {
            val now = System.currentTimeMillis()
            if (now - lastMainClickTime < 5000) return

            val mainTarget = getTargetCenter(0)
            if (mainTarget != null) {
                lastMainClickTime = now
                currentState = MacroState.WAITING_COUNTDOWN
                infoText?.text = if (isLikeMode) {
                    "DURUM: ▲1 Arayüz Beğen basıldı"
                } else {
                    "DURUM: ▲1 Arayüz Abone Ol basıldı"
                }
                tapPoint(mainTarget.first, mainTarget.second)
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

    private fun tapPoint(x: Float, y: Float): Boolean {
        val path = Path().apply {
            moveTo(x, y)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 150))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {
        isRunning = false
        currentState = MacroState.IDLE
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        handler.removeCallbacks(loopRunnable)
        try {
            if (controlPanel != null) windowManager?.removeView(controlPanel)
            targetViews.forEach { windowManager?.removeView(it) }
        } catch (_: Exception) {
        }
        targetViews.clear()
    }

    inner class TargetMarkerView(context: Context, private val index: Int) : View(context) {
        var layoutParamsRef: WindowManager.LayoutParams? = null
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.WHITE
            strokeWidth = 5f
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 26f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val pad = 8f

            when (index) {
                0 -> {
                    fillPaint.color = Color.parseColor("#f97316")
                    val path = Path().apply {
                        moveTo(w / 2f, pad)
                        lineTo(w - pad, h - pad)
                        lineTo(pad, h - pad)
                        close()
                    }
                    canvas.drawPath(path, fillPaint)
                    canvas.drawPath(path, strokePaint)
                    canvas.drawText("1", w / 2f, h * 0.76f, textPaint)
                }
                1 -> {
                    fillPaint.color = Color.parseColor("#22c55e")
                    val r = (w / 2f) - pad
                    canvas.drawCircle(w / 2f, h / 2f, r, fillPaint)
                    canvas.drawCircle(w / 2f, h / 2f, r, strokePaint)
                    canvas.drawText("2", w / 2f, h * 0.60f, textPaint)
                }
                else -> {
                    fillPaint.color = Color.parseColor("#3b82f6")
                    canvas.drawRect(pad, pad, w - pad, h - pad, fillPaint)
                    canvas.drawRect(pad, pad, w - pad, h - pad, strokePaint)
                    canvas.drawText("3", w / 2f, h * 0.60f, textPaint)
                }
            }
        }
    }
}
