package com.cfour.loop

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0b0d13"))
            setPadding(64, 64, 64, 64)
        }

        val title = TextView(this).apply {
            text = "CfourLoop"
            textSize = 30f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#a855f7"))
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "Otomatik Döngü & Makro Motoru"
            textSize = 14f
            setTextColor(Color.parseColor("#9ca3af"))
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 48)
        }

        tvStatus = TextView(this).apply {
            text = "Durum Kontrol Ediliyor..."
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#131620"))
            setPadding(32, 32, 32, 32)
        }

        val btnOverlay = createButton("1. Üstte Gösterme İzni Ver") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
        }

        val btnAccessibility = createButton("2. Erişilebilirlik Servisini Aç") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(tvStatus)
        root.addView(btnOverlay)
        root.addView(btnAccessibility)

        setContentView(root)
    }

    private fun createButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#7e22ce"))
            textSize = 15f
            setPadding(32, 36, 32, 36)
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 32
            }
            layoutParams = params
            setOnClickListener { onClick() }
        }
    }

    override fun onResume() {
        super.onResume()
        val overlayOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
        val accOk = LoopAccessibilityService.instance != null
        tvStatus.text = "Üstte Gösterme: ${if (overlayOk) "AKTİF" else "İZİN GEREKLİ"}\n" +
                "Makro Servisi: ${if (accOk) "AKTİF (Yüzen Buton Ekranda)" else "KAPALI"}"
    }
}
