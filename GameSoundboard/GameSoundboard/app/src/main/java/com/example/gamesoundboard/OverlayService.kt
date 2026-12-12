package com.example.gamesoundboard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.*
import kotlin.concurrent.thread

class OverlayService : Service() {
    companion object {
        const val ACTION_STOP = "com.example.gamesoundboard.STOP"
        @Volatile var running = false
    }

    private lateinit var wm: WindowManager
    private lateinit var panel: LinearLayout
    private lateinit var lp: WindowManager.LayoutParams
    private lateinit var playBtn: Button
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var loaded = false
    @Volatile private var destroyed = false
    private var attached = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stopSelf()
        return START_NOT_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        startForeground(1, buildNotification())
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        try {
            buildPanel()
        } catch (e: Exception) {
            Toast.makeText(this, "Overlay permission missing", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        loadAudio()
    }

    private fun buildNotification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("sb", "Soundboard", NotificationManager.IMPORTANCE_LOW))
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags)
        val stop = PendingIntent.getService(this, 1,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP), flags)
        return Notification.Builder(this, "sb")
            .setContentTitle("Game Soundboard running")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
    }

    private fun loadAudio() {
        val s = getSharedPreferences("sb", MODE_PRIVATE).getString("uri", null)
        if (s == null) { playBtn.text = "No audio"; return }
        thread {
            val r = try { AudioDecoder.decode(this, Uri.parse(s)) } catch (e: Exception) { null }
            val ok = r != null && !destroyed && NativeEngine.load(r.pcm, r.sampleRate)
            if (destroyed) { NativeEngine.release(); return@thread }
            loaded = ok
            ui.post {
                if (ok) { playBtn.isEnabled = true; playBtn.text = "▶ Play" }
                else {
                    playBtn.text = "Load failed"
                    Toast.makeText(this, "Could not load audio. Pick the file again.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun buildPanel() {
        val dm = resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(8))
            background = GradientDrawable().apply { setColor(Color.argb(225, 20, 20, 30)); cornerRadius = dp(14).toFloat() }
        }
        val handle = TextView(this).apply {
            text = "≡  Soundboard (drag)"; setTextColor(Color.LTGRAY); textSize = 12f
            setPadding(0, dp(4), 0, dp(6))
        }
        val toggle = Switch(this).apply { text = "Panel  "; setTextColor(Color.WHITE) }
        val controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val loop = CheckBox(this).apply { text = "Loop"; setTextColor(Color.WHITE) }
        playBtn = Button(this).apply { text = "Loading…"; isEnabled = false }
        val stop = Button(this).apply { text = "■ Stop" }
        val vol = SeekBar(this).apply { max = 100; progress = 100 }

        playBtn.setOnClickListener { if (loaded) NativeEngine.play(loop.isChecked) }
        stop.setOnClickListener { NativeEngine.stop() }
        vol.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) = NativeEngine.setVolume(p / 100f)
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        toggle.setOnCheckedChangeListener { _, c ->
            controls.visibility = if (c) View.VISIBLE else View.GONE
            if (!c) NativeEngine.stop()
        }
        controls.addView(playBtn); controls.addView(stop); controls.addView(loop); controls.addView(vol)
        panel.addView(handle); panel.addView(toggle); panel.addView(controls)

        lp = WindowManager.LayoutParams(
            dp(180), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(16); y = dp(120) }

        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f
        handle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; tx = e.rawX; ty = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    val maxX = (dm.widthPixels - panel.width).coerceAtLeast(0)
                    val maxY = (dm.heightPixels - panel.height).coerceAtLeast(0)
                    lp.x = (sx + (e.rawX - tx).toInt()).coerceIn(0, maxX)
                    lp.y = (sy + (e.rawY - ty).toInt()).coerceIn(0, maxY)
                    if (attached) wm.updateViewLayout(panel, lp)
                }
            }
            true
        }
        wm.addView(panel, lp)
        attached = true
    }

    override fun onDestroy() {
        destroyed = true
        running = false
        if (attached) { try { wm.removeView(panel) } catch (e: Exception) {}; attached = false }
        NativeEngine.release()
        super.onDestroy()
    }
}
