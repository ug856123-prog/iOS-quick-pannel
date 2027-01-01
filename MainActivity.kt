package com.glass.panel

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    override fun onResume() { super.onResume(); draw() }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { draw() }

    private fun draw() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(60, 60, 60, 60) }
        fun button(t: String, ok: Boolean, f: () -> Unit) = root.addView(Button(this).apply {
            text = "${if (ok) "✅" else "❌"} $t"; setOnClickListener { f() } })
        val services = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        val running = try { Shizuku.pingBinder() } catch (e: Exception) { false }
        val allowed = running && Shizuku.checkSelfPermission() == 0
        button("Panel service", packageName in services) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        button("Modify system settings", Settings.System.canWrite(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))) }
        button("Shizuku running", running) {
            packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let { startActivity(it) }
                ?: toast("Install Shizuku first") }
        button("Shizuku allowed", allowed) {
            if (!running) toast("Start Shizuku first")
            else if (!allowed) { Shizuku.requestPermission(1); root.postDelayed({ draw() }, 4000) }
        }
        root.addView(TextView(this).apply {
            text = "Tap each ❌ to fix it. Then tap the camera hole to open the panel."; gravity = Gravity.CENTER })
        setContentView(root)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
