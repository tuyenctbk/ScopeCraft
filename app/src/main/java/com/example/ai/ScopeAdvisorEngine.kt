package com.example.ai

import android.content.Context
import com.example.R
import com.example.data.ContractorProfileEntity
import com.example.data.MaterialQualityTier
import com.example.data.QuoteEntity
import com.example.data.QuoteLineItem
import com.example.ui.labelRes
import java.util.Locale
import java.util.UUID

enum class AdvisorQuickAction {
    CLIENT_PITCH,
    AUDIT_SCOPE,
    PRICE_OBJECTION
}

data class AdvisorMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val tierBadge: String? = null,
    val isStreaming: Boolean = false
)

data class ScopeAdvisorUiState(
    val quoteId: Long? = null,
    val messages: List<AdvisorMessage> = emptyList(),
    val isGenerating: Boolean = false,
    val lastError: String? = null,
    val activeTierBadge: String? = null
)

/**
 * Sliding context window & compact quote summary builder (Playbook Section 1C).
 * Caps conversation history to the last [maxTurns] messages so cloud token usage stays bounded.
 */
object SlidingContextWindow {
    fun trimHistory(
        messages: List<AdvisorMessage>,
        maxTurns: Int = AiModelConfig.MAX_ADVISOR_HISTORY_TURNS
    ): List<Pair<String, String>> {
        if (maxTurns <= 0) return emptyList()
        return messages
            .filter { !it.isStreaming && it.text.isNotBlank() }
            .takeLast(maxTurns)
            .map { msg -> (if (msg.isUser) "user" else "model") to msg.text }
    }

    fun buildCompactQuoteContext(
        quote: QuoteEntity,
        profile: ContractorProfileEntity
    ): String {
        val items = quote.parseLineItems()
        val exclusions = quote.parseExclusions()
        val itemsBrief = items.take(12).joinToString("; ") {
            "${it.name} (${it.category}, ${formatNum(it.quantity)} ${it.unit} @ $${formatMoney(it.unitPrice)})"
        }
        return buildString {
            appendLine("You are ScopeCraft Advisor, a concise business assistant for a solo residential contractor.")
            appendLine("Keep answers short, practical, and directly usable on a jobsite (max 120 words).")
            appendLine("ACTIVE QUOTE:")
            appendLine("- Title: ${quote.title} | Client: ${quote.clientName.ifBlank { "Homeowner" }}")
            appendLine("- Business: ${profile.companyName} | Rate: $${formatMoney(quote.hourlyLaborRate)}/hr")
            appendLine("- Room: ${quote.lengthFt}x${quote.widthFt}x${quote.ceilingHeightFt} ft (Wall ${quote.netPaintableWallSqFt} sqft, Ceiling ${quote.ceilingSqFt} sqft, Perimeter ${quote.perimeterLinearFt} lf)")
            appendLine("- Tier: ${quote.materialTier} | Materials+Markup: $${formatMoney(quote.materialsWithMarkup)} | Labor: ${formatNum(quote.totalLaborHours)} hrs ($${formatMoney(quote.laborSubtotal)}) | Tax: $${formatMoney(quote.taxAmount)} | TOTAL: $${formatMoney(quote.grandTotal)}")
            appendLine("- Line Items: $itemsBrief")
            appendLine("- Exclusions (${exclusions.size}): ${exclusions.take(5).joinToString("; ")}")
        }
    }

    private fun formatMoney(value: Double): String = String.format(Locale.US, "%.2f", value)
    private fun formatNum(value: Double): String =
        if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)
}

/**
 * Tier 3 Zero-Cost Local Reflex Engine (0 cloud tokens).
 * Inspects the active [QuoteEntity] and produces tailored contractor copy when offline or out of credits.
 */
object LocalScopeReflexEngine {
    fun answerForAction(
        action: AdvisorQuickAction,
        quote: QuoteEntity,
        profile: ContractorProfileEntity,
        context: Context? = null
    ): String {
        val items = quote.parseLineItems()
        val exclusions = quote.parseExclusions()
        val totalStr = String.format(Locale.US, "$%,.2f", quote.grandTotal)
        val matStr = String.format(Locale.US, "$%,.2f", quote.materialsWithMarkup)
        val labStr = String.format(Locale.US, "$%,.2f", quote.laborSubtotal)
        val defaultClient = context?.getString(R.string.reflex_pitch_default_client) ?: "there"
        val client = quote.clientName.ifBlank { defaultClient }
        val company = profile.companyName.ifBlank {
            context?.getString(R.string.default_company_name) ?: "ScopeCraft"
        }

        return when (action) {
            AdvisorQuickAction.CLIENT_PITCH -> {
                val topTasks = items.filter { it.category == "LABOR" }
                    .take(2)
                    .joinToString(" + ") { it.name }
                    .ifBlank { quote.title }
                context?.getString(
                    R.string.reflex_pitch_format,
                    client,
                    quote.title,
                    company,
                    totalStr,
                    quote.lengthFt,
                    quote.widthFt,
                    quote.ceilingHeightFt,
                    matStr,
                    formatHrs(quote.totalLaborHours),
                    topTasks
                ) ?: ("Hi $client — here is your ${quote.title} estimate from $company: $totalStr total " +
                    "(${quote.lengthFt}×${quote.widthFt}×${quote.ceilingHeightFt} ft, $matStr materials, ${formatHrs(quote.totalLaborHours)} hrs labor). " +
                    "Includes $topTasks and full site protection. Reply YES to confirm your start date.")
            }

            AdvisorQuickAction.AUDIT_SCOPE -> buildAuditChecklist(quote, items, exclusions, context)

            AdvisorQuickAction.PRICE_OBJECTION -> {
                val tierEnum = runCatching { MaterialQualityTier.valueOf(quote.materialTier) }
                    .getOrDefault(MaterialQualityTier.STANDARD)
                val tierLabel = context?.getString(tierEnum.labelRes()) ?: tierEnum.label
                val rateStr = String.format(Locale.US, "%.0f", quote.hourlyLaborRate)
                context?.getString(
                    R.string.reflex_objection_format,
                    totalStr,
                    matStr,
                    tierLabel,
                    quote.netPaintableWallSqFt,
                    labStr,
                    formatHrs(quote.totalLaborHours),
                    rateStr
                ) ?: ("This $totalStr quote breaks down clearly: $matStr covers $tierLabel-grade materials for " +
                    "${quote.netPaintableWallSqFt} sq ft wall area (incl. prep & markup), and $labStr covers " +
                    "${formatHrs(quote.totalLaborHours)} skilled labor hours at $$rateStr/hr. " +
                    "To lower cost, we can switch materials to Budget tier or phase trim work without cutting prep quality.")
            }
        }
    }

    fun answerFreeQuestion(
        question: String,
        quote: QuoteEntity,
        profile: ContractorProfileEntity,
        context: Context? = null
    ): String {
        val q = question.lowercase(Locale.US)
        return when {
            q.contains("sms") || q.contains("text") || q.contains("pitch") || q.contains("message") || q.contains("email") ->
                answerForAction(AdvisorQuickAction.CLIENT_PITCH, quote, profile, context)

            q.contains("miss") || q.contains("audit") || q.contains("check") || q.contains("risk") || q.contains("forgot") ->
                answerForAction(AdvisorQuickAction.AUDIT_SCOPE, quote, profile, context)

            q.contains("price") || q.contains("expensive") || q.contains("discount") || q.contains("cheaper") || q.contains("objection") ->
                answerForAction(AdvisorQuickAction.PRICE_OBJECTION, quote, profile, context)

            else -> {
                val items = quote.parseLineItems()
                val matCount = items.count { it.category == "MATERIAL" }
                val labCount = items.count { it.category == "LABOR" }
                val matStr = String.format(Locale.US, "$%,.2f", quote.materialsWithMarkup)
                val totalStr = String.format(Locale.US, "$%,.2f", quote.grandTotal)
                context?.getString(
                    R.string.reflex_snapshot_format,
                    quote.title,
                    quote.lengthFt,
                    quote.widthFt,
                    quote.ceilingHeightFt,
                    quote.netPaintableWallSqFt,
                    quote.perimeterLinearFt,
                    matCount,
                    matStr,
                    labCount,
                    formatHrs(quote.totalLaborHours),
                    totalStr
                ) ?: ("Quote Snapshot (${quote.title}): ${quote.lengthFt}×${quote.widthFt}×${quote.ceilingHeightFt} ft " +
                    "(${quote.netPaintableWallSqFt} sq ft wall, ${quote.perimeterLinearFt} lf trim) • " +
                    "$matCount materials ($matStr) + " +
                    "$labCount labor tasks (${formatHrs(quote.totalLaborHours)} hrs) = " +
                    "$totalStr total.")
            }
        }
    }

    private fun buildAuditChecklist(
        quote: QuoteEntity,
        items: List<QuoteLineItem>,
        exclusions: List<String>,
        context: Context?
    ): String {
        val allText = items.joinToString(" ") { "${it.skuCode} ${it.name}".lowercase(Locale.US) }
        val flags = mutableListOf<String>()
        if (!allText.contains("prm-") && !allText.contains("pva") && !allText.contains("primer") && !allText.contains("sealer")) {
            flags.add(
                context?.getString(R.string.reflex_audit_missing_primer)
                    ?: "• Primer/stain blocker not listed — add if covering dark colors or raw patches."
            )
        }
        if (!allText.contains("prp-mask") && !allText.contains("mask") && !allText.contains("drop") && !allText.contains("prep") && !allText.contains("tape")) {
            flags.add(
                context?.getString(R.string.reflex_audit_missing_masking)
                    ?: "• Floor protection / masking supplies missing — consider adding a prep kit."
            )
        }
        if (quote.totalLaborHours < 2.0) {
            flags.add(
                context?.getString(R.string.reflex_audit_low_labor)
                    ?: "• Labor is under 2 hrs — verify minimum trip/setup charge."
            )
        }
        if (exclusions.size < 2) {
            flags.add(
                context?.getString(R.string.reflex_audit_few_exclusions_format, exclusions.size)
                    ?: "• Only ${exclusions.size} scope exclusion(s) — enable hidden-damage & furniture exclusions."
            )
        }
        return if (flags.isEmpty()) {
            context?.getString(
                R.string.reflex_audit_solid_format,
                items.size,
                formatHrs(quote.totalLaborHours),
                exclusions.size
            ) ?: "Scope looks solid: ${items.size} line items, ${formatHrs(quote.totalLaborHours)} hrs labor, and ${exclusions.size} exclusions active."
        } else {
            val header = context?.getString(R.string.reflex_audit_header) ?: "Quick Scope Audit:"
            "$header\n" + flags.joinToString("\n")
        }
    }

    private fun formatHrs(hours: Double): String =
        if (hours % 1.0 == 0.0) hours.toInt().toString() else String.format(Locale.US, "%.1f", hours)
}
