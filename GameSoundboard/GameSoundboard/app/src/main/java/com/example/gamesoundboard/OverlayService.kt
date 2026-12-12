package com.example.gamesoundboard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.*
import kotlin.concurrent.thread

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var panel: LinearLayout
    private lateinit var lp: WindowManager.LayoutParams
    private var on = false
    private var loaded = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("sb", "Soundboard", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "sb")
            .setContentTitle("Game Soundboard running")
            .setSmallIcon(android.R.drawable.ic_media_play).build())

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        buildPanel()
        loadAudio()
    }

    private fun loadAudio() {
        val s = getSharedPreferences("sb", MODE_PRIVATE).getString("uri", null) ?: return
        thread {
            val r = try { AudioDecoder.decode(this, Uri.parse(s)) } catch (e: Exception) { null }
            loaded = r != null && NativeEngine.load(r.pcm, r.sampleRate)
            if (!loaded) panel.post { Toast.makeText(this, "Could not load audio", Toast.LENGTH_LONG).show() }
        }
    }

    private fun buildPanel() {
        fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply { setColor(Color.argb(220, 20, 20, 30)); cornerRadius = dp(14).toFloat() }
        }
        val toggle = Switch(this).apply { text = "Panel  "; setTextColor(Color.WHITE) }
        val controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val loop = CheckBox(this).apply { text = "Loop"; setTextColor(Color.WHITE) }
        val play = Button(this).apply { text = "▶ Play" }
        val stop = Button(this).apply { text = "■ Stop" }
        val vol = SeekBar(this).apply { max = 100; progress = 100 }

        play.setOnClickListener { if (loaded) NativeEngine.play(loop.isChecked) }
        stop.setOnClickListener { NativeEngine.stop() }
        vol.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) = NativeEngine.setVolume(p / 100f)
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        toggle.setOnCheckedChangeListener { _, c ->
            on = c
            controls.visibility = if (c) View.VISIBLE else View.GONE
            if (!c) NativeEngine.stop()
        }
        controls.addView(play); controls.addView(stop); controls.addView(loop); controls.addView(vol)
        panel.addView(toggle); panel.addView(controls)

        lp = WindowManager.LayoutParams(
            dp(170), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(16); y = dp(120) }

        // drag by touching the panel background / title
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f
        toggle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; tx = e.rawX; ty = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = sx + (e.rawX - tx).toInt(); lp.y = sy + (e.rawY - ty).toInt()
                    wm.updateViewLayout(panel, lp)
                }
            }
            false
        }
        wm.addView(panel, lp)
    }

    override fun onDestroy() {
        if (::panel.isInitialized) wm.removeView(panel)
        NativeEngine.release()
        super.onDestroy()
    }
}
