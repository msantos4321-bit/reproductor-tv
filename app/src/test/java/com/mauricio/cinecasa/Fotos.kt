package com.mauricio.cinecasa

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import coil.Coil
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.ImageResult
import coil.request.SuccessResult

/** Fotos simuladas para las capturas: paisajes y siluetas dibujados aquí. Nada sale a internet ni aparece nadie real. */
@OptIn(ExperimentalCoilApi::class)
object Fotos {
    fun poner(ctx: Context) = Coil.setImageLoader(ImageLoader.Builder(ctx).crossfade(false).components {
        add(object : Interceptor {
            override suspend fun intercept(chain: Interceptor.Chain): ImageResult =
                SuccessResult(BitmapDrawable(ctx.resources, dibujar(chain.request.data.toString())), chain.request, DataSource.MEMORY_CACHE)
        })
    }.build())

    fun quitar() = Coil.reset()

    private fun dibujar(url: String): Bitmap {
        val n = Math.floorMod(url.hashCode(), 997)
        val tono = (n * 47 % 360).toFloat()
        fun c(h: Float, s: Float, v: Float) = Color.HSVToColor(floatArrayOf(Math.floorMod(h.toInt(), 360).toFloat(), s, v))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun lienzo(w: Int, h: Int, draw: Canvas.() -> Unit) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).draw() }
        return when {
            "flag" in url || "countr" in url -> lienzo(60, 40) {
                for (i in 0..2) { p.color = c(tono + i * 120, 0.7f, 0.8f); drawRect(i * 20f, 0f, i * 20f + 20, 40f, p) }
            }
            "foto://c/" in url -> lienzo(200, 120) {
                p.color = c(tono, 0.75f, 0.85f); drawRoundRect(20f, 20f, 180f, 100f, 24f, 24f, p)
                p.color = Color.WHITE; drawCircle(70f, 60f, 20f, p); drawRect(105f, 48f, 160f, 72f, p)
            }
            "headshot" in url || "players" in url || "thumb" in url -> lienzo(240, 240) {
                p.shader = LinearGradient(0f, 0f, 0f, 240f, c(tono, 0.35f, 0.75f), c(tono, 0.5f, 0.35f), Shader.TileMode.CLAMP)
                drawRect(0f, 0f, 240f, 240f, p); p.shader = null
                p.color = c(25f, 0.4f, 0.55f + (n % 4) * 0.1f)
                drawRoundRect(100f, 120f, 140f, 180f, 10f, 10f, p); drawOval(82f, 45f, 158f, 145f, p); drawOval(20f, 165f, 220f, 330f, p)
                p.color = c(25f, 0.5f, 0.15f); drawArc(80f, 38f, 160f, 118f, 180f, 180f, true, p)
            }
            else -> {
                val w = if ("foto://p/" in url) 240 else 640
                val h = 360
                lienzo(w, h) {
                    p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), c(tono, 0.6f, 0.45f), c(tono + 40, 0.65f, 0.95f), Shader.TileMode.CLAMP)
                    drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
                    p.color = c(tono + 45, 0.2f, 1f); drawCircle(w * (0.3f + n % 5 * 0.1f), h * 0.42f, 38f, p)
                    for (k in 0..2) {
                        p.color = c(tono + 10, 0.7f, 0.42f - k * 0.13f)
                        val y = h * (0.58f + k * 0.14f)
                        drawPath(Path().apply {
                            moveTo(0f, h.toFloat()); lineTo(0f, y)
                            for (i in 0..6) lineTo(w * i / 6f, y + ((n / (i + 1 + k)) % 5 - 2) * 14f)
                            lineTo(w.toFloat(), h.toFloat()); close()
                        }, p)
                    }
                }
            }
        }
    }
}
