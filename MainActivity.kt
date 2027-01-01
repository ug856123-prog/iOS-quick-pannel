package com.glass.panel

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(60, 60, 60, 60) }
        fun button(t: String, f: () -> Unit) = root.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        button("1. Turn on panel service") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        button("2. Allow Shizuku") {
            if (!Shizuku.pingBinder()) toast("Start the Shizuku app first")
            else if (Shizuku.checkSelfPermission() == 0) toast("Shizuku already allowed")
            else Shizuku.requestPermission(1)
        }
        root.addView(TextView(this).apply { text = "Then swipe down from the top right corner."; gravity = Gravity.CENTER })
        setContentView(root)
    }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
