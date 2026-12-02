package com.example.ai

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.MaterialQualityTier
import com.example.data.QuoteEntity
import com.example.ui.labelRes
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

enum class FinishPreviewPreset(
    @StringRes val labelRes: Int,
    val swatchColorInt: Int,
    val hexCode: String,
    val editPrompt: String
) {
    WARM_WHITE(
        labelRes = R.string.preset_warm_white,
        swatchColorInt = 0xFFF3EFE6.toInt(),
        hexCode = "#F3EFE6",
        editPrompt = "Repaint the room walls in a crisp warm alabaster matte white (#F3EFE6) with freshly patched smooth drywall and clean bright baseboards. Keep exact room layout, doors, windows, and lighting realistic."
    ),
    MODERN_GREIGE(
        labelRes = R.string.preset_modern_greige,
        swatchColorInt = 0xFFD2C8BC.toInt(),
        hexCode = "#D2C8BC",
        editPrompt = "Repaint the interior walls in modern warm greige eggshell finish (#D2C8BC) with crisp satin-white trim and clean repaired drywall surfaces. Keep exact room geometry and lighting."
    ),
    CRISP_TRIM(
        labelRes = R.string.preset_crisp_trim,
        swatchColorInt = 0xFFECEFF4.toInt(),
        hexCode = "#ECEFF4",
        editPrompt = "Upgrade the room with fresh 5-inch satin-white baseboards, door casing, and freshly caulked corners with smooth painted walls. Keep exact room layout and natural photo realism."
    ),
    SMOOTH_SKIM(
        labelRes = R.string.preset_smooth_skim,
        swatchColorInt = 0xFFE6DDD2.toInt(),
        hexCode = "#E6DDD2",
        editPrompt = "Show this room after Level-4 drywall skim coat repair, crack removal, primer, and two clean coats of soft sandstone matte paint (#E6DDD2). Keep exact camera angle and fixtures."
    )
}

sealed interface FinishPreviewUiState {
    data object Idle : FinishPreviewUiState
    data class Loading(val tierLabel: String) : FinishPreviewUiState
    data class CloudAiSuccess(
        val bitmap: Bitmap,
        val preset: FinishPreviewPreset,
        val tierLabel: String
    ) : FinishPreviewUiState

    data class LocalSpecCardSuccess(
        val bitmap: Bitmap,
        val preset: FinishPreviewPreset
    ) : FinishPreviewUiState

    data class Error(
        val message: String,
        val canRetryEcoLite: Boolean = false,
        val isQuotaExhausted: Boolean = false
    ) : FinishPreviewUiState
}

/**
 * Tier 3 Zero-Quota Local Alternative & Share helper for the Before/After Finish Preview Studio.
 * Explicitly invoked by the user ("Spec Card • 0 cr") — never silently disguised as a failed AI image.
 */
object FinishPreviewStudio {
    fun renderLocalFinishSpecCard(
        sourceBitmap: Bitmap?,
        quote: QuoteEntity,
        preset: FinishPreviewPreset,
        context: Context? = null
    ): Bitmap {
        val width = 960
        val height = 640
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Blueprint dark-slate backdrop
        val bgPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(Color.parseColor("#0F172A"), Color.parseColor("#1E293B")),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Subtle architectural grid
        val gridPaint = Paint().apply {
            color = Color.argb(26, 0, 212, 245)
            strokeWidth = 1.5f
        }
        var gx = 0f
        while (gx < width) {
            canvas.drawLine(gx, 0f, gx, height.toFloat(), gridPaint)
            gx += 48f
        }
        var gy = 0f
        while (gy < height) {
            canvas.drawLine(0f, gy, width.toFloat(), gy, gridPaint)
            gy += 48f
        }

        // Left pane: captured photo or blueprint room block
        val photoRect = RectF(36f, 88f, 540f, 520f)
        val cardFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#162032")
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(photoRect, 20f, 20f, cardFramePaint)

        if (sourceBitmap != null) {
            val dstRect = Rect(
                photoRect.left.toInt() + 6,
                photoRect.top.toInt() + 6,
                photoRect.right.toInt() - 6,
                photoRect.bottom.toInt() - 6
            )
            val srcRect = centerCropRect(
                srcWidth = sourceBitmap.width,
                srcHeight = sourceBitmap.height,
                dstWidth = dstRect.width(),
                dstHeight = dstRect.height()
            )
            canvas.drawBitmap(sourceBitmap, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))
            // Subtle finish tint strip along right edge of photo for visual comparison
            val tintPaint = Paint().apply {
                color = preset.swatchColorInt
                alpha = 95
            }
            canvas.drawRect(
                photoRect.centerX() + 30f,
                photoRect.top + 6f,
                photoRect.right - 6f,
                photoRect.bottom - 6f,
                tintPaint
            )
        } else {
            val innerLeft = photoRect.left + 24f
            val innerRight = photoRect.right - 24f
            val wallTop = photoRect.top + 24f
            val trimTop = photoRect.bottom - 94f
            val floorTop = photoRect.bottom - 64f
            val innerBottom = photoRect.bottom - 24f

            // Painted wall with subtle natural directional daylight gradient
            val wallRect = RectF(innerLeft, wallTop, innerRight, trimTop)
            val wallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = preset.swatchColorInt
            }
            canvas.drawRoundRect(wallRect, 14f, 14f, wallPaint)
            val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    innerLeft, wallTop, innerRight, trimTop,
                    intArrayOf(Color.argb(38, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(34, 15, 23, 42)),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(wallRect, 14f, 14f, sheenPaint)

            // Crisp satin-white baseboard + subtle shadow crease
            val trimShadow = Paint().apply {
                color = Color.argb(40, 15, 23, 42)
                strokeWidth = 2f
            }
            canvas.drawLine(innerLeft, trimTop, innerRight, trimTop, trimShadow)
            val trimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FFFFFF")
            }
            canvas.drawRect(innerLeft, trimTop + 1f, innerRight, floorTop, trimPaint)

            // Warm oak floor strip at base for realistic elevation cue
            val floorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    innerLeft, floorTop, innerRight, innerBottom,
                    intArrayOf(Color.parseColor("#7C5A3C"), Color.parseColor("#5B4029")),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(
                RectF(innerLeft, floorTop, innerRight, innerBottom),
                8f,
                8f,
                floorPaint
            )
            // Square off top corners of floor strip cleanly where it meets baseboard
            canvas.drawRect(innerLeft, floorTop, innerRight, floorTop + 10f, floorPaint)
        }

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawRoundRect(photoRect, 20f, 20f, borderPaint)

        // Header badge
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8FAFC")
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(
            context?.getString(R.string.spec_card_header) ?: "FINISH SPEC CARD",
            36f,
            54f,
            headerPaint
        )

        // Right pane: Finish swatch + room specs
        val swatchRect = RectF(576f, 88f, 924f, 248f)
        val swatchFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = preset.swatchColorInt }
        canvas.drawRoundRect(swatchRect, 20f, 20f, swatchFill)
        val swatchBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRoundRect(swatchRect, 20f, 20f, swatchBorder)

        val presetLabel = context?.getString(preset.labelRes).orEmpty()
        if (presetLabel.isNotBlank()) {
            val swatchTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 22f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(
                ellipsizeToWidth(presetLabel, swatchTitlePaint, swatchRect.width() - 44f),
                swatchRect.left + 22f,
                swatchRect.top + 38f,
                swatchTitlePaint
            )
        }

        val hexPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        canvas.drawText(preset.hexCode, swatchRect.left + 22f, swatchRect.bottom - 22f, hexPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8FAFC")
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 21f
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF8A00")
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val maxRightWidth = swatchRect.right - swatchRect.left
        val safeTitle = ellipsizeToWidth(quote.title, titlePaint, maxRightWidth)
        val tierEnum = runCatching { MaterialQualityTier.valueOf(quote.materialTier) }
            .getOrDefault(MaterialQualityTier.STANDARD)
        val tierLabel = context?.getString(tierEnum.labelRes()) ?: tierEnum.label
        val roomLine = context?.getString(
            R.string.spec_card_room_format,
            quote.lengthFt,
            quote.widthFt,
            quote.ceilingHeightFt
        ) ?: "${quote.lengthFt} × ${quote.widthFt} × ${quote.ceilingHeightFt} ft"
        val wallsLine = context?.getString(
            R.string.spec_card_walls_format,
            quote.netPaintableWallSqFt,
            quote.perimeterLinearFt
        ) ?: "${quote.netPaintableWallSqFt} sq ft • ${quote.perimeterLinearFt} lf"
        val tierLine = context?.getString(R.string.spec_card_tier_format, tierLabel) ?: tierLabel
        val rawEstimate = context?.getString(R.string.spec_card_estimate_format, quote.grandTotal)
            ?: String.format(Locale.US, "$%,.2f", quote.grandTotal)
        val plainUs = String.format(Locale.US, "%.2f", quote.grandTotal)
        val groupedUs = String.format(Locale.US, "%,.2f", quote.grandTotal)
        val estimateLine = if (rawEstimate.contains(plainUs)) rawEstimate.replace(plainUs, groupedUs) else rawEstimate
        val footerLine = context?.getString(R.string.spec_card_footer) ?: "On-device • Ready"

        canvas.drawText(safeTitle, 576f, 298f, titlePaint)
        canvas.drawText(roomLine, 576f, 342f, bodyPaint)
        canvas.drawText(wallsLine, 576f, 378f, bodyPaint)
        canvas.drawText(tierLine, 576f, 414f, bodyPaint)
        canvas.drawText(estimateLine, 576f, 476f, accentPaint)

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 18f
        }
        canvas.drawText(footerLine, 36f, 588f, footerPaint)
        return out
    }

    private fun ellipsizeToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end).trimEnd() + ellipsis) > maxWidth) {
            end--
        }
        return text.substring(0, end).trimEnd() + ellipsis
    }

    private fun centerCropRect(srcWidth: Int, srcHeight: Int, dstWidth: Int, dstHeight: Int): Rect {
        if (srcWidth <= 0 || srcHeight <= 0 || dstWidth <= 0 || dstHeight <= 0) {
            return Rect(0, 0, srcWidth.coerceAtLeast(1), srcHeight.coerceAtLeast(1))
        }
        val srcAspect = srcWidth.toFloat() / srcHeight.toFloat()
        val dstAspect = dstWidth.toFloat() / dstHeight.toFloat()
        return if (srcAspect > dstAspect) {
            val croppedW = (srcHeight * dstAspect).toInt().coerceIn(1, srcWidth)
            val left = (srcWidth - croppedW) / 2
            Rect(left, 0, left + croppedW, srcHeight)
        } else {
            val croppedH = (srcWidth / dstAspect).toInt().coerceIn(1, srcHeight)
            val top = (srcHeight - croppedH) / 2
            Rect(0, top, srcWidth, top + croppedH)
        }
    }

    fun sharePreviewBitmap(context: Context, bitmap: Bitmap, title: String): Boolean {
        return runCatching {
            val dir = File(context.cacheDir, "quotes").apply { mkdirs() }
            val safeName = title.replace(Regex("[^a-zA-Z0-9]+"), "_").take(24).ifBlank { "preview" }
            val file = File(dir, "scopecraft_${safeName}_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, title).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
