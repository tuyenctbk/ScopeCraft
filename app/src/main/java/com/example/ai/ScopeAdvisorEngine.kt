package com.example.ai

import com.example.data.ContractorProfileEntity
import com.example.data.MaterialQualityTier
import com.example.data.QuoteEntity
import com.example.data.QuoteLineItem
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
        profile: ContractorProfileEntity
    ): String {
        val items = quote.parseLineItems()
        val exclusions = quote.parseExclusions()
        val totalStr = String.format(Locale.US, "$%,.2f", quote.grandTotal)
        val matStr = String.format(Locale.US, "$%,.2f", quote.materialsWithMarkup)
        val labStr = String.format(Locale.US, "$%,.2f", quote.laborSubtotal)
        val client = quote.clientName.ifBlank { "there" }

        return when (action) {
            AdvisorQuickAction.CLIENT_PITCH -> {
                val topTasks = items.filter { it.category == "LABOR" }
                    .take(2)
                    .joinToString(" + ") { it.name }
                    .ifBlank { quote.title }
                "Hi $client — here is your ${quote.title} estimate from ${profile.companyName}: $totalStr total " +
                    "(${quote.lengthFt}×${quote.widthFt}×${quote.ceilingHeightFt} ft, $matStr materials, ${formatHrs(quote.totalLaborHours)} hrs labor). " +
                    "Includes $topTasks and full site protection. Reply YES to lock in your start date."
            }

            AdvisorQuickAction.AUDIT_SCOPE -> buildAuditChecklist(quote, items, exclusions)

            AdvisorQuickAction.PRICE_OBJECTION -> {
                val tierLabel = runCatching { MaterialQualityTier.valueOf(quote.materialTier).label }
                    .getOrDefault(quote.materialTier)
                "This $totalStr quote breaks down cleanly: $matStr covers $tierLabel-grade materials for " +
                    "${quote.netPaintableWallSqFt} sq ft wall area (incl. prep & markup), and $labStr covers " +
                    "${formatHrs(quote.totalLaborHours)} skilled labor hours at $${String.format(Locale.US, "%.0f", quote.hourlyLaborRate)}/hr. " +
                    "If you want to lower cost, we can switch materials to Budget tier or split trim into Phase 2 without cutting prep quality."
            }
        }
    }

    fun answerFreeQuestion(
        question: String,
        quote: QuoteEntity,
        profile: ContractorProfileEntity
    ): String {
        val q = question.lowercase(Locale.US)
        return when {
            q.contains("sms") || q.contains("text") || q.contains("pitch") || q.contains("message") || q.contains("email") ->
                answerForAction(AdvisorQuickAction.CLIENT_PITCH, quote, profile)

            q.contains("miss") || q.contains("audit") || q.contains("check") || q.contains("risk") || q.contains("forgot") ->
                answerForAction(AdvisorQuickAction.AUDIT_SCOPE, quote, profile)

            q.contains("price") || q.contains("expensive") || q.contains("discount") || q.contains("cheaper") || q.contains("objection") ->
                answerForAction(AdvisorQuickAction.PRICE_OBJECTION, quote, profile)

            else -> {
                val items = quote.parseLineItems()
                val matCount = items.count { it.category == "MATERIAL" }
                val labCount = items.count { it.category == "LABOR" }
                "Quote Snapshot (${quote.title}): ${quote.lengthFt}×${quote.widthFt}×${quote.ceilingHeightFt} ft " +
                    "(${quote.netPaintableWallSqFt} sq ft wall, ${quote.perimeterLinearFt} lf trim) • " +
                    "$matCount material items ($${String.format(Locale.US, "%,.2f", quote.materialsWithMarkup)}) + " +
                    "$labCount labor tasks (${formatHrs(quote.totalLaborHours)} hrs) = " +
                    "$${String.format(Locale.US, "%,.2f", quote.grandTotal)} total."
            }
        }
    }

    private fun buildAuditChecklist(
        quote: QuoteEntity,
        items: List<QuoteLineItem>,
        exclusions: List<String>
    ): String {
        val allNames = items.joinToString(" ") { it.name.lowercase(Locale.US) }
        val flags = mutableListOf<String>()
        if (!allNames.contains("primer") && !allNames.contains("sealer")) {
            flags.add("• Primer/stain blocker not listed — add if covering dark colors or raw patches.")
        }
        if (!allNames.contains("mask") && !allNames.contains("drop") && !allNames.contains("prep") && !allNames.contains("tape")) {
            flags.add("• Floor protection / masking supplies missing — consider adding a prep kit.")
        }
        if (quote.totalLaborHours < 2.0) {
            flags.add("• Labor is under 2 hrs — verify minimum trip/setup charge.")
        }
        if (exclusions.size < 2) {
            flags.add("• Only ${exclusions.size} scope exclusion(s) — enable hidden-damage & furniture exclusions.")
        }
        return if (flags.isEmpty()) {
            "Scope looks solid: ${items.size} line items, ${formatHrs(quote.totalLaborHours)} hrs labor, and ${exclusions.size} scope-creep exclusions active."
        } else {
            "Quick Scope Audit:\n" + flags.joinToString("\n")
        }
    }

    private fun formatHrs(hours: Double): String =
        if (hours % 1.0 == 0.0) hours.toInt().toString() else String.format(Locale.US, "%.1f", hours)
}
