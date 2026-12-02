package com.example.donation

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

enum class DonationTipTier(
    val amountUsd: Int,
    val productId: String,
    val fallbackPriceLabel: String
) {
    COFFEE_3(amountUsd = 3, productId = "scopecraft_tip_3", fallbackPriceLabel = "$3"),
    LUNCH_5(amountUsd = 5, productId = "scopecraft_tip_5", fallbackPriceLabel = "$5"),
    BOOST_10(amountUsd = 10, productId = "scopecraft_tip_10", fallbackPriceLabel = "$10")
}

enum class PayPalPreset(val amountUsd: Int?) {
    USD_3(3),
    USD_5(5),
    USD_10(10),
    ANY(null)
}

/**
 * Pure JVM-testable donation URL builder and Android intent/clipboard/QR helpers.
 */
object DonationSupportConfig {
    const val PAYPAL_USERNAME = "scopecraftapp"
    const val KOFI_USERNAME = "scopecraftapp"

    fun buildPayPalUrl(
        amountUsd: Int?,
        username: String = PAYPAL_USERNAME
    ): String {
        val cleanHandle = username.trim().trim('/')
        return if (amountUsd != null && amountUsd > 0) {
            "https://paypal.me/$cleanHandle/${amountUsd}USD"
        } else {
            "https://paypal.me/$cleanHandle"
        }
    }

    fun buildKoFiUrl(username: String = KOFI_USERNAME): String {
        val cleanHandle = username.trim().trim('/')
        return "https://ko-fi.com/$cleanHandle"
    }
}

/**
 * Safely unwraps any ContextWrapper chain (ContextThemeWrapper, DialogWrapper, locale wrappers)
 * to retrieve the host Activity needed by Google Play Billing's launchBillingFlow().
 */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Offline ISO/IEC 18004 QR code bitmap renderer powered by ZXing Core.
 */
object QrCodeBitmapGenerator {
    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        if (content.isBlank() || sizePx <= 0) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            }
        }.getOrNull()
    }
}

object DonationActions {
    fun copyToClipboard(context: Context, label: String, text: String): Boolean {
        return runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
            true
        }.getOrDefault(false)
    }

    /**
     * Launches external browser/app via ACTION_VIEW, automatically falling back to clipboard copy
     * when no handler is installed so the tap is never a dead-end.
     * Returns true if the URL intent launched, false if copied to clipboard as fallback.
     */
    fun openUrlOrCopyFallback(context: Context, label: String, url: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched) {
            copyToClipboard(context, label, url)
        }
        return launched
    }

    fun shareDonationLink(context: Context, chooserTitle: String, shareText: String): Boolean {
        return runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
