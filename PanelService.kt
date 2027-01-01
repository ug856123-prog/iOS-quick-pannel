package com.glass.panel

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.PixelFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.*
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

class PanelService : AccessibilityService() {
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val camera by lazy { getSystemService(CameraManager::class.java) }
    private val main = Handler(Looper.getMainLooper())
    private var trigger: View? = null
    private var panel: View? = null
    private var torch = false
    private var recording = false
    private val blue = 0xFF0A84FF.toInt()
    private val green = 0xFF30D158.toInt()
    private val orange = 0xFFFF9F0A.toInt()
    private val torchCb = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, enabled: Boolean) { if (id == flashId()) torch = enabled }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun flashId() = camera.cameraIdList.firstOrNull {
        camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }

    override fun onServiceConnected() {
        camera.registerTorchCallback(torchCb, main)
        val cut = getSystemService(android.hardware.display.DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY).cutout?.boundingRectTop
        val hole = cut != null && !cut.isEmpty
        val width = if (hole) cut!!.width() + dp(20) else dp(72)
        val height = if (hole) cut!!.bottom + dp(14) else dp(44)
        val button = View(this).apply { contentDescription = "Open Glass Panel"; setOnClickListener { open() } }
        val lp = WindowManager.LayoutParams(width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.LEFT
        lp.x = if (hole) cut!!.left - dp(10) else (resources.displayMetrics.widthPixels - width) / 2
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        wm.addView(button, lp); trigger = button
    }

    private var snap: Bitmap? = null
    private var opening = false

    private fun open() {
        if (panel != null || opening) return
        snap = null
        if (wm.isCrossWindowBlurEnabled) { show(); return }
        opening = true
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(r: ScreenshotResult) {
                snap = Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                r.hardwareBuffer.close(); opening = false; show()
            }
            override fun onFailure(code: Int) { opening = false; show() }
        })
    }

    private fun close() { panel?.let { wm.removeView(it) }; panel = null }

    private fun show() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(60), dp(20), dp(40)) }
        val unit = (resources.displayMetrics.widthPixels - dp(40)) / 4
        fun row() = LinearLayout(this).also { col.addView(it) }
        fun LinearLayout.cell(v: View, w: Int = 1, h: Int = 1) =
            addView(v, LinearLayout.LayoutParams(unit * w - dp(10), unit * h - dp(10)).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) })

        fun tile(icon: String, name: String, active: Boolean = false, color: Int = blue, f: () -> Unit) =
            TextView(this).apply {
                text = "$icon\n$name"; gravity = Gravity.CENTER; textSize = 11f; setTextColor(Color.WHITE)
                background = Glass(unit.toFloat(), if (active) color else 0)
                contentDescription = "$name ${if (active) "on" else "off"}"
                setOnClickListener { animate().scaleX(.9f).scaleY(.9f).setDuration(70).withEndAction {
                    animate().scaleX(1f).scaleY(1f); f() } }
            }
        fun box() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = Glass(dp(34).toFloat()) }
        fun flag(k: String) = Settings.Global.getInt(contentResolver, k, 0) != 0
        fun toggle(icon: String, name: String, on: Boolean, color: Int, cmd: (String) -> String) =
            tile(icon, name, on, color) { sh(cmd(if (on) "disable" else "enable")) }

        val top = row()
        val net = box()
        fun pair(a: View, b: View) = net.addView(LinearLayout(this).apply {
            listOf(a, b).forEach { addView(it, LinearLayout.LayoutParams(unit - dp(18), unit - dp(18)).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }) } })
        val air = flag("airplane_mode_on")
        pair(toggle("✈", "Airplane", air, orange) { "cmd connectivity airplane-mode $it" },
            toggle("📶", "Data", flag("mobile_data"), green) { "svc data $it" })
        pair(toggle("🛜", "Wi-Fi", flag("wifi_on"), blue) { "svc wifi $it" },
            toggle("ᛒ", "Bluetooth", flag("bluetooth_on"), blue) { "svc bluetooth $it" })
        top.cell(net, 2, 2)

        val media = box()
        media.addView(TextView(this).apply { text = "Now playing"; setTextColor(Color.WHITE); gravity = Gravity.CENTER })
        media.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            listOf("⏮" to KeyEvent.KEYCODE_MEDIA_PREVIOUS, "⏯" to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "⏭" to KeyEvent.KEYCODE_MEDIA_NEXT)
                .forEach { (t, k) -> addView(TextView(context).apply {
                    text = t; textSize = 28f; setTextColor(Color.WHITE); setPadding(dp(10), dp(20), dp(10), dp(10))
                    setOnClickListener { audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, k)); audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, k)) }
                }) }
        })
        top.cell(media, 2, 2)

        val mid = row()
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val rot = Settings.System.getInt(contentResolver, "accelerometer_rotation", 1) == 1
        val dnd = flag("zen_mode")
        listOf(tile("🔒", "Rotation lock", !rot, orange) { rotation(if (rot) 0 else 1) },
            tile("🌙", "Focus", dnd, 0xFF5E5CE6.toInt()) { sh("cmd notification set_dnd ${if (dnd) "off" else "on"}") })
            .forEach { left.addView(it, LinearLayout.LayoutParams(unit * 2 - dp(10), unit - dp(10)).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) }) }
        mid.addView(left)
        val bright = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        mid.cell(Slider(this, "☀", bright.coerceIn(0f, 1f)) { brightness(it) }, 1, 2)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        mid.cell(Slider(this, "🔊", audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()) {
            volume(Math.round(it * max)) }, 1, 2)

        row().apply {
            cell(tile("🔦", "Torch", torch) { flashId()?.let { camera.setTorchMode(it, !torch); torch = !torch; reopen() } })
            cell(tile("⏱", "Timer") { launch(Intent(AlarmClock.ACTION_SHOW_TIMERS)) })
            cell(tile("🧮", "Calculator") { launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)) })
            cell(tile("📷", "Camera") { launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) })
        }
        row().apply {
            val low = flag("low_power")
            val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            cell(tile("🔋", "Low power", low, orange) { sh("cmd power set-mode ${if (low) 0 else 1}") })
            cell(tile("🌓", "Dark mode", dark) { sh("cmd uimode night ${if (dark) "no" else "yes"}") })
            cell(tile("⏺", "Record", recording, 0xFFFF453A.toInt()) { record() })
            cell(tile("✂", "Screenshot") { close(); main.postDelayed({ performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) }, 500) })
        }
        row().apply {
            cell(tile("📺", "Cast") { launch(Intent(Settings.ACTION_CAST_SETTINGS)) })
            cell(tile("🔗", "Hotspot") { launch(Intent(Settings.ACTION_WIRELESS_SETTINGS)) })
            cell(tile("▦", "Scan") { launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://lens.google.com"))) })
            cell(tile("⏻", "Lock") { close(); performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) })
        }

        val root = object : ScrollView(this) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                if (e.keyCode == KeyEvent.KEYCODE_BACK) { close(); return true }
                return super.dispatchKeyEvent(e)
            }
        }
        root.addView(col); root.isFillViewport = true
        col.setOnClickListener { close() }
        val live = wm.isCrossWindowBlurEnabled
        val frame = FrameLayout(this)
        snap?.let { frame.addView(ImageView(this).apply {
            setImageBitmap(it); scaleType = ImageView.ScaleType.CENTER_CROP
            setRenderEffect(RenderEffect.createBlurEffect(80f, 80f, Shader.TileMode.CLAMP)) }) }
        frame.addView(root)
        root.setBackgroundColor(if (live || snap != null) 0x50000000 else 0xE6202028.toInt())
        val lp = WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_BLUR_BEHIND, PixelFormat.TRANSLUCENT)
        lp.blurBehindRadius = 150
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        wm.addView(frame, lp); panel = frame
        frame.alpha = 0f; frame.animate().alpha(1f).setDuration(200)
        col.pivotX = resources.displayMetrics.widthPixels / 2f; col.pivotY = 0f
        col.scaleX = .82f; col.scaleY = .82f
        col.animate().scaleX(1f).scaleY(1f).setDuration(380)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.1f))
    }

    private fun reopen() { close(); show() }
    private fun launch(i: Intent) {
        close()
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { Toast.makeText(this, "No app found for this", Toast.LENGTH_SHORT).show() }
    }

    private fun hasShizuku() = try { Shizuku.pingBinder() && Shizuku.checkSelfPermission() == 0 } catch (e: Exception) { false }
    private fun say(t: String) = main.post { Toast.makeText(this, t, Toast.LENGTH_LONG).show() }
    private fun ready() = hasShizuku().also { if (!it) say("Open Glass Panel and allow Shizuku") }

    private fun exec(cmd: String) = thread {
        try {
            val m = Shizuku::class.java.getDeclaredMethod("newProcess",
                Array<String>::class.java, Array<String>::class.java, String::class.java)
            m.isAccessible = true
            val p = m.invoke(null, arrayOf("sh", "-c", "$cmd 2>&1"), null, null) as Process
            val out = p.inputStream.bufferedReader().readText()
            if (p.waitFor() != 0) say("Failed: $cmd\n${out.take(150)}")
        } catch (e: Exception) { say("Shizuku error: ${e.cause ?: e}") }
    }

    private fun sh(cmd: String) {
        if (hasShizuku()) {
            exec(cmd)
            main.postDelayed({ if (panel != null) reopen() }, 1200)
            return
        }
        say("Shizuku is off, opening settings")
        launch(Intent(when {
            "wifi" in cmd -> Settings.Panel.ACTION_WIFI
            "bluetooth" in cmd -> Settings.ACTION_BLUETOOTH_SETTINGS
            "airplane" in cmd -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "svc data" in cmd -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            "power" in cmd -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "uimode" in cmd -> Settings.ACTION_DISPLAY_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }))
    }

    private fun brightness(v: Float) {
        if (Settings.System.canWrite(this))
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
        when {
            hasShizuku() -> exec("cmd display set-brightness $v")
            Settings.System.canWrite(this) -> Settings.System.putInt(contentResolver,
                Settings.System.SCREEN_BRIGHTNESS, (v * 255).toInt().coerceAtLeast(1))
            else -> say("Open Glass Panel and allow Modify system settings")
        }
    }

    private fun volume(level: Int) {
        try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, AudioManager.FLAG_SHOW_UI) }
        catch (e: Exception) { say("Volume blocked: ${e.message}") }
        if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) != level && hasShizuku())
            exec("cmd media_session volume --stream 3 --set $level")
    }

    private fun rotation(auto: Int) {
        if (Settings.System.canWrite(this)) {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, auto); reopen()
        } else sh("settings put system accelerometer_rotation $auto")
    }

    private fun record() {
        if (!ready()) return
        if (recording) { exec("pkill -INT screenrecord"); recording = false; reopen() }
        else {
            recording = true; close()
            exec("screenrecord /sdcard/Movies/glass_${System.currentTimeMillis()}.mp4")
        }
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() {
        close(); trigger?.let { wm.removeView(it) }
        camera.unregisterTorchCallback(torchCb); super.onDestroy()
    }
}
