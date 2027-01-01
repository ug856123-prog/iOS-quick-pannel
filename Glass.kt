package com.glass.panel

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View

/** Translucent body with a bright rim at top left and bottom right. */
class Glass(private val radius: Float, var on: Int = 0) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(c: Canvas) {
        val r = RectF(bounds).apply { inset(2f, 2f) }
        p.style = Paint.Style.FILL
        p.shader = if (on != 0) null else LinearGradient(0f, r.top, 0f, r.bottom, 0x40FFFFFF, 0x1CFFFFFF, Shader.TileMode.CLAMP)
        p.color = if (on != 0) on else Color.WHITE
        c.drawRoundRect(r, radius, radius, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.WHITE
        p.shader = LinearGradient(r.left, r.top, r.right, r.bottom,
            intArrayOf(0xB0FFFFFF.toInt(), 0x10FFFFFF, 0x70FFFFFF), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, radius, radius, p)
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

class Slider(ctx: Context, private val icon: String, var value: Float, private val done: (Float) -> Unit) : View(ctx) {
    private val glass = Glass(70f)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        glass.setBounds(0, 0, width, height); glass.draw(c)
        val clip = Path().apply { addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 70f, 70f, Path.Direction.CW) }
        c.save(); c.clipPath(clip)
        p.color = 0xE6FFFFFF.toInt(); c.drawRect(0f, height * (1 - value), width.toFloat(), height.toFloat(), p)
        c.restore()
        p.color = Color.GRAY; p.textSize = 60f; p.textAlign = Paint.Align.CENTER
        c.drawText(icon, width / 2f, height - 50f, p)
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent.requestDisallowInterceptTouchEvent(true)
        value = (1 - e.y / height).coerceIn(0f, 1f); invalidate()
        if (e.action == MotionEvent.ACTION_UP) done(value)
        return true
    }
}
