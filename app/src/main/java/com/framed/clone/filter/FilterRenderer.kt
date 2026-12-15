package com.framed.clone.filter

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.random.Random

object FilterRenderer {

    fun apply(source: Bitmap, preset: FilmPreset): Bitmap {
        val w = source.width
        val h = source.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1. Base color matrix: contrast + warmth + fade + tint
        val c = preset.contrast
        val t = (1f - c) * 128f + preset.fade * 55f
        val cm = ColorMatrix(
            floatArrayOf(
                c * (1f + preset.warmth), 0f, 0f, 0f, t + preset.tintR * 255f,
                0f, c, 0f, 0f, t + preset.tintG * 255f,
                0f, 0f, c * (1f - preset.warmth * 0.5f), 0f, t + preset.tintB * 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(source, 0f, 0f, paint)
        paint.colorFilter = null

        // 2. Halation: soft warm bloom from highlights
        if (preset.halation > 0.01f) {
            val halo = Paint(Paint.ANTI_ALIAS_FLAG)
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            glowPaint.color = android.graphics.Color.argb(
                (preset.halation * 70).toInt(), 255, 120, 60
            )
            glowPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            val r = w * 0.45f
            glowPaint.shader = RadialGradient(
                w * 0.72f, h * 0.25f, r,
                intArrayOf(glowPaint.color, android.graphics.Color.TRANSPARENT),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), glowPaint)
            halo.reset()
        }

        // 3. Light leak from corner
        if (preset.leak > 0.01f) {
            val leakPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val alpha = (preset.leak * 110).toInt().coerceIn(0, 255)
            val color = android.graphics.Color.argb(alpha, 255, 85, 40)
            leakPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            leakPaint.shader = RadialGradient(
                w * 0.95f, h * 0.08f, w * 0.65f,
                intArrayOf(color, android.graphics.Color.TRANSPARENT),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), leakPaint)
        }

        // 4. Film grain
        if (preset.grain > 0.01f) {
            val count = (w * h * preset.grain * 0.008f).toInt().coerceIn(500, 25000)
            val rnd = Random(System.currentTimeMillis())
            val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val strength = (preset.grain * 45).toInt().coerceIn(8, 70)
            for (i in 0 until count) {
                val x = rnd.nextFloat() * w
                val y = rnd.nextFloat() * h
                val a = rnd.nextInt(strength / 3, strength)
                val v = if (rnd.nextBoolean()) 255 else 0
                grainPaint.color = android.graphics.Color.argb(a, v, v, v)
                canvas.drawPoint(x, y, grainPaint)
            }
        }

        return out
    }
}
