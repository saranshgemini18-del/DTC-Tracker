package com.dtc.radar.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import java.util.concurrent.ConcurrentHashMap

object MarkerBitmaps {
    private val busIconCache = ConcurrentHashMap<String, Drawable>()
    private var stopIconCache: Drawable? = null
    private var userIconCache: Drawable? = null

    fun getBusDrawable(context: Context, route: String): Drawable {
        val key = route.ifBlank { "DTC" }
        return busIconCache.getOrPut(key) {
            createBusDrawable(context, key)
        }
    }

    private fun createBusDrawable(context: Context, route: String): Drawable {
        val density = context.resources.displayMetrics.density
        val text = "🚌 $route"

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 11f * density
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val textWidth = textPaint.measureText(text)
        val padH = 8f * density
        val padV = 4f * density
        val strokeW = 2f * density

        val width = (textWidth + padH * 2 + strokeW * 2).toInt().coerceAtLeast(1)
        val height = (textPaint.textSize + padV * 2 + strokeW * 2).toInt().coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val rect = RectF(strokeW / 2, strokeW / 2, width - strokeW / 2, height - strokeW / 2)
        val radius = height / 2f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DC2626")
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = strokeW
        }

        canvas.drawRoundRect(rect, radius, radius, bgPaint)
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

        val fm = textPaint.fontMetrics
        val textY = height / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, (width - textWidth) / 2f, textY, textPaint)

        return BitmapDrawable(context.resources, bitmap)
    }

    fun getStopDrawable(context: Context): Drawable {
        stopIconCache?.let { return it }
        val density = context.resources.displayMetrics.density
        val size = (24f * density).toInt()
        val strokeW = 2f * density

        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val rect = RectF(strokeW / 2, strokeW / 2, size - strokeW / 2, size - strokeW / 2)
        val radius = 6f * density

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D97706")
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = strokeW
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 11f * density
            textAlign = Paint.Align.CENTER
        }

        canvas.drawRoundRect(rect, radius, radius, bgPaint)
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

        val fm = textPaint.fontMetrics
        val textY = size / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText("🚏", size / 2f, textY, textPaint)

        return BitmapDrawable(context.resources, bitmap).also { stopIconCache = it }
    }

    fun getUserDrawable(context: Context): Drawable {
        userIconCache?.let { return it }
        val density = context.resources.displayMetrics.density
        val size = (24f * density).toInt()
        val strokeW = 3f * density

        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val center = size / 2f

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 59, 130, 246)
            style = Paint.Style.FILL
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#3B82F6")
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = strokeW
        }

        canvas.drawCircle(center, center, center, glowPaint)
        canvas.drawCircle(center, center, center * 0.65f, dotPaint)
        canvas.drawCircle(center, center, center * 0.65f, borderPaint)

        return BitmapDrawable(context.resources, bitmap).also { userIconCache = it }
    }
}
