package com.maykvel.dynamicisland.overlay

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

class SettingsActivity : Activity() {

    private val prefs by lazy { getSharedPreferences("island_prefs", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 3, pad, pad)
        }
        setContentView(ScrollView(this).apply { addView(root) })

        root.addView(label("Dynamic Island", 26f))

        root.addView(button("Запустить остров") {
            val i = Intent(this, IslandService::class.java)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
        })
        root.addView(button("Остановить остров") {
            stopService(Intent(this, IslandService::class.java))
        })

        root.addView(label("Разрешения"))
        root.addView(button("Показ поверх других окон") {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        })
        root.addView(button("Доступ к уведомлениям (для музыки)") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })

        root.addView(label("Что показывать"))
        root.addView(toggle("Часы", "show_clock", true))
        root.addView(toggle("Заряд батареи", "show_battery", true))
        root.addView(toggle("Музыка", "show_music", true))

        root.addView(label("Размер свёрнутого острова"))
        addSlider(root, "Ширина", "w", 80, 220, 120)
        addSlider(root, "Высота", "h", 24, 60, 34)

        root.addView(label("Положение"))
        addSlider(root, "По горизонтали (0 = центр)", "x", -540, 540, 0)
        addSlider(root, "Отступ сверху", "y", 0, 400, 20)
        root.addView(button("Сбросить положение") {
            prefs.edit().putInt("x", 0).putInt("y", 20).apply()
            recreate()
        })
    }

    private fun label(title: String, size: Float = 18f) = TextView(this).apply {
        text = title
        textSize = size
        setPadding(0, 32, 0, 8)
    }

    private fun button(title: String, onClick: () -> Unit) = Button(this).apply {
        text = title
        setOnClickListener { onClick() }
    }

    private fun toggle(title: String, key: String, def: Boolean) = Switch(this).apply {
        text = title
        textSize = 17f
        isChecked = prefs.getBoolean(key, def)
        setPadding(0, 16, 0, 16)
        setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(key, checked).apply()
        }
    }

    private fun addSlider(root: LinearLayout, title: String, key: String, lo: Int, hi: Int, def: Int) {
        val current = prefs.getInt(key, def)
        val caption = TextView(this).apply {
            text = "$title: $current"
            textSize = 16f
            setPadding(0, 16, 0, 0)
        }
        val bar = SeekBar(this)
        bar.max = hi - lo
        bar.progress = current - lo
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = progress + lo
                caption.text = "$title: $v"
                if (fromUser) prefs.edit().putInt(key, v).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        root.addView(caption)
        root.addView(bar)
    }
}
