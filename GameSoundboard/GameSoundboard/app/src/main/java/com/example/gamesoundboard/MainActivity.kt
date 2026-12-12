package com.example.gamesoundboard

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        status = TextView(this).apply { textSize = 16f }
        fun btn(t: String, a: () -> Unit) = Button(this).apply { text = t; setOnClickListener { a() } }

        root.addView(status)
        root.addView(btn("1. Choose audio file") { pickAudio() })
        root.addView(btn("2. Allow display over other apps") { askOverlay() })
        root.addView(btn("3. Start panel") { startPanel() })
        root.addView(btn("Stop panel") { stopService(Intent(this, OverlayService::class.java)) })
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        refresh()
    }

    private fun refresh() {
        val u = getSharedPreferences("sb", MODE_PRIVATE).getString("uri", null)
        status.text = if (u == null) "No audio chosen yet." else "Audio ready:\n" + Uri.parse(u).lastPathSegment
    }

    private fun pickAudio() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "audio/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }, 10)
    }

    private fun askOverlay() {
        if (Settings.canDrawOverlays(this)) Toast.makeText(this, "Already allowed", Toast.LENGTH_SHORT).show()
        else startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    private fun startPanel() {
        if (!Settings.canDrawOverlays(this)) { askOverlay(); return }
        if (getSharedPreferences("sb", MODE_PRIVATE).getString("uri", null) == null) {
            Toast.makeText(this, "Choose an audio file first", Toast.LENGTH_SHORT).show(); return
        }
        startForegroundService(Intent(this, OverlayService::class.java))
        Toast.makeText(this, "Panel started. Open your game.", Toast.LENGTH_SHORT).show()
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 10 && res == RESULT_OK && data?.data != null) {
            val uri = data.data!!
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            getSharedPreferences("sb", MODE_PRIVATE).edit().putString("uri", uri.toString()).apply()
            refresh()
        }
    }
}
