package com.example.domain

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.ContractorProfileEntity
import com.example.data.MaterialQualityTier
import com.example.data.QuoteEntity
import com.example.ui.labelRes
import com.example.ui.lineItemCategoryLabelRes
import com.example.ui.localizedUnit
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object QuotePdfExporter {

    /**
     * Generates a structured, line-item PDF estimate ready to text or share with the homeowner.
     */
    fun generateAndSharePdf(
        context: Context,
        quote: QuoteEntity,
        profile: ContractorProfileEntity,
        onError: (String) -> Unit
    ): File? {
        val pdfDocument = PdfDocument()
        return try {
            drawProposalDocument(context, pdfDocument, quote, profile)

            val quotesDir = File(context.cacheDir, "quotes").apply { mkdirs() }
            val cleanTitle = quote.title.replace(Regex("[^A-Za-z0-9]"), "_").take(24)
            val pdfFile = File(quotesDir, "ScopeCraft_Estimate_${cleanTitle}_${quote.id}.pdf")

            FileOutputStream(pdfFile).use { out ->
                pdfDocument.writeTo(out)
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pdfFile
            )

            val companyDisplay = profile.companyName.trim()
                .ifBlank { context.getString(R.string.default_company_name) }
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(
                    Intent.EXTRA_SUBJECT,
                    context.getString(R.string.pdf_share_subject_format, quote.title, companyDisplay)
                )
                putExtra(
                    Intent.EXTRA_TEXT,
                    buildSmsSummaryText(quote, profile, context)
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooser = Intent.createChooser(shareIntent, context.getString(R.string.pdf_share_chooser)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            pdfFile
        } catch (e: Exception) {
            onError(
                context.getString(
                    R.string.pdf_export_error_format,
                    e.localizedMessage ?: context.getString(R.string.err_unknown)
                )
            )
            null
        } finally {
            pdfDocument.close()
        }
    }

    private fun drawProposalDocument(
        context: Context,
        pdfDocument: PdfDocument,
        quote: QuoteEntity,
        profile: ContractorProfileEntity
    ) {
        val pageWidth = 612
        val pageHeight = 792
        val leftMargin = 36f
        val rightMargin = 576f
        val maxContentY = 710f

        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#141923") }
        val amberAccentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF8A00") }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            isFakeBoldText = true
        }
        val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 10f
        }
        val sectionTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 12.5f
            isFakeBoldText = true
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 9.8f
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 10f
            isFakeBoldText = true
        }
        val rightBodyPaint = Paint(bodyPaint).apply { textAlign = Paint.Align.RIGHT }
        val rightBoldPaint = Paint(boldBodyPaint).apply { textAlign = Paint.Align.RIGHT }
        val rightTotalPaint = Paint(sectionTitlePaint).apply { textAlign = Paint.Align.RIGHT }
        val tableHeaderBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E2E8F0") }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 0.8f
        }
        val totalBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFF7ED") }

        val dateStr = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(quote.updatedAt))
        val companyDisplay = profile.companyName.trim()
            .ifBlank { context.getString(R.string.default_company_name) }
        val contractorDisplay = profile.contractorName.trim()
            .ifBlank { context.getString(R.string.default_contractor_name) }
        val contractorMeta = listOf(profile.contractorName, profile.phone, profile.licenseNumber)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" • ")
        var pageNumber = 1
        var currentPage = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas: Canvas = currentPage.canvas

        fun drawTableHeader(atY: Float): Float {
            canvas.drawRect(leftMargin, atY, rightMargin, atY + 20f, tableHeaderBg)
            canvas.drawText(context.getString(R.string.pdf_col_item), 44f, atY + 14f, boldBodyPaint)
            canvas.drawText(context.getString(R.string.pdf_col_type), 322f, atY + 14f, boldBodyPaint)
            canvas.drawText(context.getString(R.string.pdf_col_qty), 392f, atY + 14f, boldBodyPaint)
            canvas.drawText(context.getString(R.string.pdf_col_rate), 495f, atY + 14f, rightBoldPaint)
            canvas.drawText(context.getString(R.string.pdf_col_total), 570f, atY + 14f, rightBoldPaint)
            return atY + 28f
        }

        fun startContinuationPage(): Float {
            pdfDocument.finishPage(currentPage)
            pageNumber += 1
            currentPage = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            canvas = currentPage.canvas
            canvas.drawRect(0f, 0f, pageWidth.toFloat(), 44f, headerBgPaint)
            canvas.drawRect(0f, 41f, pageWidth.toFloat(), 44f, amberAccentPaint)
            canvas.drawText(
                context.getString(
                    R.string.pdf_continuation_header_format,
                    companyDisplay.uppercase(Locale.getDefault()).take(36),
                    1000 + quote.id,
                    pageNumber
                ),
                leftMargin,
                27f,
                subHeaderPaint
            )
            return 64f
        }

        // Page 1 Header
        canvas.drawRect(0f, 0f, pageWidth.toFloat(), 96f, headerBgPaint)
        canvas.drawRect(0f, 92f, pageWidth.toFloat(), 96f, amberAccentPaint)
        canvas.drawText(companyDisplay.uppercase(Locale.getDefault()).take(40), leftMargin, 38f, titlePaint)
        if (contractorMeta.isNotEmpty()) {
            canvas.drawText(
                contractorMeta.take(86),
                leftMargin,
                58f,
                subHeaderPaint
            )
        }
        canvas.drawText(
            context.getString(R.string.pdf_header_meta_format, 1000 + quote.id, dateStr),
            leftMargin,
            if (contractorMeta.isNotEmpty()) 76f else 62f,
            subHeaderPaint
        )

        var y = 120f
        canvas.drawText(
            context.getString(R.string.pdf_project_format, quote.title.take(64)),
            leftMargin,
            y,
            sectionTitlePaint
        )
        y += 16f
        val clientNameDisplay = quote.clientName.trim().ifBlank { context.getString(R.string.default_client_name) }
        val clientPhoneDisplay = quote.clientPhone.trim().ifBlank { "—" }
        val jobAddressDisplay = quote.jobAddress.trim().ifBlank { "—" }
        canvas.drawText(
            context.getString(R.string.pdf_client_format, clientNameDisplay, clientPhoneDisplay, jobAddressDisplay).take(96),
            leftMargin,
            y,
            bodyPaint
        )
        y += 15f
        val tierEnum = runCatching { MaterialQualityTier.valueOf(quote.materialTier) }.getOrDefault(MaterialQualityTier.STANDARD)
        val tierLabel = context.getString(tierEnum.labelRes())
        canvas.drawText(
            context.getString(
                R.string.pdf_dimensions_format,
                quote.lengthFt,
                quote.widthFt,
                quote.ceilingHeightFt,
                quote.netPaintableWallSqFt,
                quote.perimeterLinearFt,
                tierLabel
            ),
            leftMargin,
            y,
            boldBodyPaint
        )
        y += 18f
        y = drawTableHeader(y)

        val items = quote.parseLineItems()
        for (item in items) {
            val rowHeight = if (item.notes.isNotBlank()) 31f else 20f
            if (y + rowHeight > maxContentY) {
                y = startContinuationPage()
                y = drawTableHeader(y)
            }
            val truncatedName = if (item.name.length > 44) item.name.take(42) + "..." else item.name
            val localizedCategory = context.getString(lineItemCategoryLabelRes(item.category))
            val unitLabel = localizedUnit(context, item.unit)
            canvas.drawText(truncatedName, 44f, y, boldBodyPaint)
            canvas.drawText(localizedCategory.take(10), 322f, y, bodyPaint)
            canvas.drawText(String.format(Locale.US, "%.1f %s", item.quantity, unitLabel), 392f, y, bodyPaint)
            canvas.drawText(String.format(Locale.US, "$%,.2f", item.unitPrice), 495f, y, rightBodyPaint)
            canvas.drawText(String.format(Locale.US, "$%,.2f", item.lineTotal), 570f, y, rightBoldPaint)
            y += 12f
            if (item.notes.isNotBlank()) {
                val noteText = if (item.notes.length > 74) item.notes.take(72) + "..." else item.notes
                canvas.drawText("  • $noteText", 44f, y, bodyPaint)
                y += 11f
            }
            canvas.drawLine(leftMargin, y - 4f, rightMargin, y - 4f, dividerPaint)
            y += 8f
        }

        // Totals Block (ensure room so it never splits or collides with signature block)
        if (y + 92f > maxContentY) {
            y = startContinuationPage()
        }
        y += 6f
        val totalsLabelX = 240f
        canvas.drawText(
            context.getString(R.string.proposal_materials_format, quote.materialMarkupPercent.toInt()),
            totalsLabelX,
            y,
            bodyPaint
        )
        canvas.drawText(String.format(Locale.US, "$%,.2f", quote.materialsWithMarkup), 570f, y, rightBoldPaint)
        y += 15f

        canvas.drawText(
            context.getString(R.string.proposal_labor_format, quote.totalLaborHours, quote.hourlyLaborRate),
            totalsLabelX,
            y,
            bodyPaint
        )
        canvas.drawText(String.format(Locale.US, "$%,.2f", quote.laborSubtotal), 570f, y, rightBoldPaint)
        y += 15f

        canvas.drawText(
            context.getString(R.string.proposal_tax_format, quote.taxRatePercent),
            totalsLabelX,
            y,
            bodyPaint
        )
        canvas.drawText(String.format(Locale.US, "$%,.2f", quote.taxAmount), 570f, y, rightBoldPaint)
        y += 22f

        canvas.drawRect(totalsLabelX - 8f, y - 15f, rightMargin, y + 10f, totalBoxPaint)
        canvas.drawText(context.getString(R.string.pdf_total_label), totalsLabelX, y + 2f, sectionTitlePaint)
        canvas.drawText(String.format(Locale.US, "$%,.2f", quote.grandTotal), 570f, y + 2f, rightTotalPaint)
        y += 28f

        // Scope Creep Protection Exclusions
        val exclusions = quote.parseExclusions()
        if (exclusions.isNotEmpty()) {
            if (y + 34f > maxContentY) {
                y = startContinuationPage()
            }
            canvas.drawText(context.getString(R.string.pdf_exclusions_header), leftMargin, y, boldBodyPaint)
            y += 14f
            exclusions.forEach { exclusion ->
                val wrapped = wrapText(exclusion, 92)
                if (y + wrapped.size * 12f > maxContentY) {
                    y = startContinuationPage()
                }
                wrapped.forEachIndexed { idx, line ->
                    val prefix = if (idx == 0) "• " else "  "
                    canvas.drawText("$prefix$line", 42f, y, bodyPaint)
                    y += 12f
                }
                y += 2f
            }
        }

        // Signature block pinned cleanly at bottom of last page
        if (y > 720f) {
            startContinuationPage()
        }
        val sigY = 748f
        canvas.drawLine(leftMargin, sigY, 260f, sigY, dividerPaint)
        canvas.drawLine(330f, sigY, 566f, sigY, dividerPaint)
        canvas.drawText(context.getString(R.string.pdf_sig_homeowner), leftMargin, sigY + 14f, bodyPaint)
        canvas.drawText(
            context.getString(R.string.pdf_sig_contractor_format, contractorDisplay).take(42),
            330f,
            sigY + 14f,
            bodyPaint
        )

        pdfDocument.finishPage(currentPage)
    }

    private fun wrapText(text: String, maxChars: Int): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val words = text.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        val current = StringBuilder()
        for (word in words) {
            if (current.isNotEmpty() && current.length + 1 + word.length > maxChars) {
                lines.add(current.toString())
                current.clear()
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(word)
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    /**
     * Builds a clean SMS-friendly quote & 1-tap approval text summary.
     */
    fun buildSmsSummaryText(
        quote: QuoteEntity,
        profile: ContractorProfileEntity,
        context: Context? = null
    ): String {
        val items = quote.parseLineItems()
        val tierEnum = runCatching { MaterialQualityTier.valueOf(quote.materialTier) }.getOrDefault(MaterialQualityTier.STANDARD)
        val tierLabel = context?.getString(tierEnum.labelRes()) ?: tierEnum.label
        val companyDisplay = profile.companyName.trim().ifBlank {
            context?.getString(R.string.default_company_name) ?: "ScopeCraft Estimate"
        }
        val contractorDisplay = profile.contractorName.trim().ifBlank {
            context?.getString(R.string.default_contractor_name) ?: "Contractor"
        }
        val phoneDisplay = profile.phone.trim().ifBlank { "—" }
        val header = context?.getString(R.string.sms_quote_header_format, companyDisplay.uppercase(Locale.getDefault()))
            ?: "QUOTE: ${companyDisplay.uppercase(Locale.US)}"
        val totalLine = context?.getString(R.string.sms_quote_total_format, quote.grandTotal)
            ?: String.format(Locale.US, "TOTAL: $%.2f", quote.grandTotal)
        val matLine = context?.getString(R.string.proposal_materials_format, quote.materialMarkupPercent.toInt())
            ?: "Materials +${quote.materialMarkupPercent.toInt()}%"
        val laborLine = context?.getString(R.string.proposal_labor_format, quote.totalLaborHours, quote.hourlyLaborRate)
            ?: String.format(Locale.US, "Labor %.1fh", quote.totalLaborHours)
        val taxLine = context?.getString(R.string.proposal_tax_format, quote.taxRatePercent)
            ?: String.format(Locale.US, "Tax %.2f%%", quote.taxRatePercent)
        val exclHeader = context?.getString(R.string.label_scope_exclusions) ?: "Scope Exclusions"
        val approveLine = context?.getString(
            R.string.sms_quote_approve_format,
            1000 + quote.id,
            contractorDisplay,
            phoneDisplay
        ) ?: "APPROVE #SC-${1000 + quote.id} • $contractorDisplay ($phoneDisplay)"
        val clientAddressLine = listOf(quote.clientName.trim(), quote.jobAddress.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" • ")
        val dimsLine = context?.getString(
            R.string.proposal_room_dims_format,
            quote.lengthFt,
            quote.widthFt,
            quote.ceilingHeightFt,
            tierLabel
        ) ?: "${quote.lengthFt}'×${quote.widthFt}' (${quote.ceilingHeightFt}' H) • $tierLabel"

        return buildString {
            appendLine(header)
            appendLine(quote.title)
            if (clientAddressLine.isNotEmpty()) {
                appendLine(clientAddressLine)
            }
            appendLine(dimsLine)
            appendLine("----------------")
            items.forEach { item ->
                val unitLabel = context?.let { localizedUnit(it, item.unit) } ?: item.unit
                appendLine(
                    String.format(
                        Locale.US,
                        "• %s (%.1f %s): $%.2f",
                        item.name,
                        item.quantity,
                        unitLabel,
                        item.lineTotal
                    )
                )
            }
            appendLine("----------------")
            appendLine(String.format(Locale.US, "%s: $%.2f", matLine, quote.materialsWithMarkup))
            appendLine(String.format(Locale.US, "%s: $%.2f", laborLine, quote.laborSubtotal))
            appendLine(String.format(Locale.US, "%s: $%.2f", taxLine, quote.taxAmount))
            appendLine(totalLine)
            val exclusions = quote.parseExclusions()
            if (exclusions.isNotEmpty()) {
                appendLine()
                appendLine(exclHeader)
                exclusions.take(3).forEach { ex ->
                    appendLine("- $ex")
                }
            }
            appendLine()
            append(approveLine)
        }
    }

    /**
     * Launches an SMS composer intent; returns true if launched, false if no SMS app was found (copied to clipboard instead).
     */
    fun launchSmsIntent(
        context: Context,
        quote: QuoteEntity,
        profile: ContractorProfileEntity
    ): Boolean {
        val smsBody = buildSmsSummaryText(quote, profile, context)
        val phoneTarget = quote.clientPhone.filter { it.isDigit() || it == '+' }
        val smsIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:$phoneTarget")
            putExtra("sms_body", smsBody)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(smsIntent)
            true
        } catch (e: Exception) {
            copyToClipboard(context, smsBody)
            false
        }
    }

    fun copyToClipboard(context: Context, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.clipboard_quote_label), text))
    }
}
