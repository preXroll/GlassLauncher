package com.example.glasslauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.max

/** Sayfa göstergesi noktaları. */
class PageDotsView(context: Context) : View(context) {

    var count: Int = 0
        set(value) {
            field = value
            requestLayout()
            invalidate()
        }

    var selected: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = max(0f, (count * 15f - 8f) * density).toInt()
        setMeasuredDimension(width, (18 * density).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val cy = height / 2f
        for (i in 0 until count) {
            paint.color = if (i == selected) Color.WHITE else 0x66FFFFFF
            canvas.drawCircle((3.5f + i * 15f) * density, cy, 3.5f * density, paint)
        }
    }
}
