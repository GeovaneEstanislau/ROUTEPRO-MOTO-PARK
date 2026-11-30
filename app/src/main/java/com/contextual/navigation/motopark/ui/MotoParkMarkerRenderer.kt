package com.contextual.navigation.motopark.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import com.contextual.navigation.motopark.domain.ParkingVerificationStatus

/**
 * Generates crisp, outdoor-legible custom map markers per Moto Park verification status.
 * Caches generated bitmaps by (status, selected) to avoid repeated allocations during map updates.
 */
object MotoParkMarkerRenderer {

    private data class CacheKey(val status: ParkingVerificationStatus, val isSelected: Boolean, val densityDpi: Int)
    private val cache = mutableMapOf<CacheKey, Bitmap>()

    fun getMarkerDrawable(
        context: Context,
        status: ParkingVerificationStatus,
        isSelected: Boolean
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val key = CacheKey(status, isSelected, context.resources.displayMetrics.densityDpi)
        val bitmap = cache.getOrPut(key) {
            createMarkerBitmap(status, isSelected, density)
        }
        return BitmapDrawable(context.resources, bitmap)
    }

    private fun createMarkerBitmap(
        status: ParkingVerificationStatus,
        isSelected: Boolean,
        density: Float
    ): Bitmap {
        val baseSize = if (isSelected) 46f else 36f
        val w = (baseSize * density).toInt()
        val h = ((baseSize + 10f) * density).toInt()

        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val fillColor = when (status) {
            ParkingVerificationStatus.OFFICIAL_ACTIVE -> Color.parseColor("#10B981")
            ParkingVerificationStatus.COMMUNITY_CONFIRMED -> Color.parseColor("#00B8D4")
            ParkingVerificationStatus.UNVERIFIED -> Color.parseColor("#F59E0B")
            ParkingVerificationStatus.UNDER_REVIEW -> Color.parseColor("#EF4444")
            ParkingVerificationStatus.DISABLED -> Color.parseColor("#64748B")
        }

        val cx = w / 2f
        val radius = (w * 0.42f)
        val cy = radius + (3f * density)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Selection halo
        if (isSelected) {
            paint.color = Color.argb(95, 255, 255, 255)
            canvas.drawCircle(cx, cy, radius + 4f * density, paint)
        }

        // Pin pointer triangle
        val pointer = Path().apply {
            moveTo(cx - radius * 0.48f, cy + radius * 0.6f)
            lineTo(cx + radius * 0.48f, cy + radius * 0.6f)
            lineTo(cx, h - 2f * density)
            close()
        }
        paint.color = Color.parseColor("#0A0E21")
        canvas.drawPath(pointer, paint)

        // Outer dark border for contrast on daylight or dark tiles
        paint.color = Color.parseColor("#0A0E21")
        canvas.drawCircle(cx, cy, radius + 2f * density, paint)

        // Status fill
        paint.color = fillColor
        canvas.drawCircle(cx, cy, radius, paint)

        // Inner badge glyph ("P" for active/official/confirmed, "?" for unverified, "!" for review, "X" disabled)
        val glyph = when (status) {
            ParkingVerificationStatus.OFFICIAL_ACTIVE -> "P"
            ParkingVerificationStatus.COMMUNITY_CONFIRMED -> "P✓"
            ParkingVerificationStatus.UNVERIFIED -> "P?"
            ParkingVerificationStatus.UNDER_REVIEW -> "!"
            ParkingVerificationStatus.DISABLED -> "×"
        }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (status == ParkingVerificationStatus.UNVERIFIED) Color.parseColor("#0A0E21") else Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = if (glyph.length > 1) radius * 0.85f else radius * 1.15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val textBounds = android.graphics.Rect()
        textPaint.getTextBounds(glyph, 0, glyph.length, textBounds)
        val textY = cy - textBounds.exactCenterY()
        canvas.drawText(glyph, cx, textY, textPaint)

        // Official badge corner star/shield dot
        if (status == ParkingVerificationStatus.OFFICIAL_ACTIVE) {
            val dotR = 4.5f * density
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            canvas.drawCircle(cx + radius * 0.68f, cy - radius * 0.68f, dotR + 1f * density, paint.apply {
                color = Color.parseColor("#0A0E21")
            })
            canvas.drawCircle(cx + radius * 0.68f, cy - radius * 0.68f, dotR, dotPaint)
        }

        return bitmap
    }
}
