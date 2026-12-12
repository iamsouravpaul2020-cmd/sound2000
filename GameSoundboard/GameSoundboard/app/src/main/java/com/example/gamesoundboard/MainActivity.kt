package com.example.gamesoundboard

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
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
        status = TextView(this).apply { textSize = 16f; setPadding(0, 0, 0, 32) }
        fun btn(t: String, a: () -> Unit) = Button(this).apply { text = t; setOnClickListener { a() } }

        root.addView(status)
        root.addView(btn("1. Choose audio file") { pickAudio() })
        root.addView(btn("2. Allow display over other apps") { askOverlay() })
        root.addView(btn("3. Start panel") { startPanel() })
        root.addView(btn("Stop panel") {
            stopService(Intent(this, OverlayService::class.java)); refresh()
        })
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun savedUri(): String? = getSharedPreferences("sb", MODE_PRIVATE).getString("uri", null)

    private fun refresh() {
        val u = savedUri()
        val audio = if (u == null) "Audio: none chosen" else "Audio: " + (Uri.parse(u).lastPathSegment ?: "selected")
        val perm = if (Settings.canDrawOverlays(this)) "Overlay permission: granted" else "Overlay permission: NOT granted"
        val run = if (OverlayService.running) "Panel: running" else "Panel: stopped"
        status.text = "$audio\n$perm\n$run"
    }

    private fun pickAudio() {
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "audio/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }, 10)
    }

    private fun askOverlay() {
        if (Settings.canDrawOverlays(this)) toast("Already allowed")
        else startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    private fun startPanel() {
        when {
            !Settings.canDrawOverlays(this) -> askOverlay()
            savedUri() == null -> toast("Choose an audio file first")
            OverlayService.running -> toast("Panel is already running")
            else -> {
                startForegroundService(Intent(this, OverlayService::class.java))
                toast("Panel started. Open your game.")
                status.postDelayed({ refresh() }, 500)
            }
        }
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data
        if (req == 10 && res == RESULT_OK && uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: SecurityException) { /* provider doesn't support persisting */ }
            getSharedPreferences("sb", MODE_PRIVATE).edit().putString("uri", uri.toString()).apply()
            if (OverlayService.running) toast("Restart the panel to use the new audio")
            refresh()
        }
    }
}
