package com.example.glasslauncher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable

/**
 * Her uygulama ikonunu aynı yuvarlatılmış kare (squircle benzeri) maskeye oturtur.
 * Böylece cihazın kendi ikon şekli ne olursa olsun tüm ikonlar tek tip görünür.
 */
object IconRenderer {

    private const val CORNER_RATIO = 0.225f
    private const val FALLBACK_BACKGROUND = 0xFFF2F2F7.toInt()

    fun render(src: Drawable, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val radius = sizePx * CORNER_RATIO
        val mask = Path().apply {
            addRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), radius, radius, Path.Direction.CW)
        }
        canvas.clipPath(mask)
        canvas.drawColor(FALLBACK_BACKGROUND)

        if (src is AdaptiveIconDrawable) {
            // Adaptive ikon katmanları 108dp, görünen alan 72dp: her kenarda %25 taşma var.
            val off = (sizePx * 0.25f).toInt()
            val layerBounds = intArrayOf(-off, -off, sizePx + off, sizePx + off)
            src.background?.let {
                it.setBounds(layerBounds[0], layerBounds[1], layerBounds[2], layerBounds[3])
                it.draw(canvas)
            }
            src.foreground?.let {
                it.setBounds(layerBounds[0], layerBounds[1], layerBounds[2], layerBounds[3])
                it.draw(canvas)
            }
        } else {
            val inset = (sizePx * 0.14f).toInt()
            src.setBounds(inset, inset, sizePx - inset, sizePx - inset)
            src.draw(canvas)
        }
        return bmp
    }
}
