package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID
import kotlin.math.roundToInt

enum class TradeTemplateType(
    val title: String,
    val shortLabel: String,
    val description: String
) {
    INTERIOR_PAINT(
        title = "Interior Painting & Prep",
        shortLabel = "Interior Paint",
        description = "Walls, ceilings, trim enamel, priming & surface prep"
    ),
    DRYWALL_REPAIR(
        title = "Drywall Patch & Skim Coat",
        shortLabel = "Drywall & Skim",
        description = "Crack repair, drywall sheet replacement, taping & Level 4 skim"
    ),
    TRIM_BASEBOARD(
        title = "Baseboards & Trim Carpentry",
        shortLabel = "Trim & Baseboard",
        description = "Remove old trim, install MDF/pine baseboards, cope, caulk & paint"
    ),
    FLOORING_LVP(
        title = "LVP Flooring & Subfloor Prep",
        shortLabel = "LVP Flooring",
        description = "Luxury vinyl plank installation, underlayment & shoe molding"
    ),
    HANDYMAN_TM(
        title = "Handyman Time & Materials",
        shortLabel = "Handyman T&M",
        description = "Multi-task punch list, hardware swap, patching & touch-ups"
    )
}

enum class CaptureTier(
    val badge: String,
    val title: String,
    val subtitle: String
) {
    VIDEO_WALKTHROUGH(
        badge = "VIDEO + VOICE",
        title = "Video Walkthrough",
        subtitle = "Room scan + voice note"
    ),
    TRUCK_MODE_PHOTOS(
        badge = "TRUCK MODE",
        title = "Photos + Voice",
        subtitle = "Snap photos, narrate later"
    ),
    SILENT_SCOPE_CHIPS(
        badge = "SILENT SITE",
        title = "Photos + Chips",
        subtitle = "Tap tasks, zero audio"
    ),
    OFFLINE_CALCULATOR(
        badge = "OFFLINE",
        title = "Trade Calculator",
        subtitle = "Local math & price book"
    )
}

enum class DimensionSource(
    val label: String,
    val isEstimated: Boolean
) {
    ARCORE_TAP("AR Measured", false),
    AI_VISUAL_EST("~AI Est.", true),
    ROOM_PRESET("Preset", false),
    MANUAL_STEPPER("Manual", false)
}

enum class MaterialQualityTier(
    val label: String,
    val subtitle: String,
    val multiplier: Double
) {
    BUDGET("Budget", "Contractor / rental grade", 0.78),
    STANDARD("Standard", "Pro mid-tier residential", 1.0),
    PRO_PREMIUM("Pro", "Premium architectural grade", 1.32)
}

enum class QuoteStatus(val label: String) {
    DRAFT("Draft"),
    QUEUED_OFFLINE("Queued"),
    AI_GENERATED("AI Quote"),
    TEXT_AI_FALLBACK("Eco Lite"),
    TEMPLATE_FALLBACK("Offline"),
    SENT("Sent"),
    APPROVED("Approved")
}

data class RoomPreset(
    val id: String,
    val label: String,
    val lengthFt: Int,
    val widthFt: Int,
    val ceilingFt: Int
)

val DEFAULT_ROOM_PRESETS = listOf(
    RoomPreset("bath_small", "Bath 5×8", 8, 5, 8),
    RoomPreset("bed_std", "Bed 12×12", 12, 12, 8),
    RoomPreset("bed_master", "Master 12×14", 14, 12, 9),
    RoomPreset("living_lg", "Living 15×20", 20, 15, 9),
    RoomPreset("garage_2car", "Garage 20×22", 22, 20, 10)
)

data class ScopeChipOption(
    val id: String,
    val label: String,
    val defaultTrade: TradeTemplateType,
    val promptHint: String
)

val JOBSITE_SCOPE_CHIPS = listOf(
    ScopeChipOption("patch_cracks", "Patch Cracks", TradeTemplateType.DRYWALL_REPAIR, "Tape, mud, and sand drywall cracks and nail pops"),
    ScopeChipOption("skim_coat", "Skim Coat", TradeTemplateType.DRYWALL_REPAIR, "Full wall skim coat with joint compound and fine finish sanding"),
    ScopeChipOption("spot_prime", "Stain Primer", TradeTemplateType.INTERIOR_PAINT, "Apply high-hide stain-blocking primer to repaired areas and water stains"),
    ScopeChipOption("paint_walls_2c", "2-Coat Walls", TradeTemplateType.INTERIOR_PAINT, "Roll and cut-in 2 finish coats of interior acrylic wall paint"),
    ScopeChipOption("paint_ceiling", "Ceiling Paint", TradeTemplateType.INTERIOR_PAINT, "Apply 1-2 coats of ultra-flat ceiling white paint"),
    ScopeChipOption("paint_trim", "Trim & Doors", TradeTemplateType.INTERIOR_PAINT, "Prep, scuff-sand, and apply semi-gloss enamel to baseboards and door casings"),
    ScopeChipOption("replace_baseboards", "Baseboards", TradeTemplateType.TRIM_BASEBOARD, "Demo existing baseboards and install new primed MDF/pine baseboards with brad nails"),
    ScopeChipOption("quarter_round", "Shoe Molding", TradeTemplateType.TRIM_BASEBOARD, "Install quarter-round shoe molding along floor perimeter"),
    ScopeChipOption("caulk_putty", "Caulk & Fill", TradeTemplateType.TRIM_BASEBOARD, "Fill brad nail holes with wood filler and caulk top baseboard gap"),
    ScopeChipOption("water_cutout", "Drywall Cutout", TradeTemplateType.DRYWALL_REPAIR, "Remove damaged 1/2-inch drywall section, install backing, hang new sheet, tape & finish"),
    ScopeChipOption("install_lvp", "LVP Flooring", TradeTemplateType.FLOORING_LVP, "Install luxury vinyl plank flooring with moisture underlayment"),
    ScopeChipOption("masking_prep", "Masking & Prep", TradeTemplateType.INTERIOR_PAINT, "Protect floors, fixtures, and furniture with tape, rosin paper, and drop cloths"),
    ScopeChipOption("debris_haul", "Cleanup & Haul", TradeTemplateType.HANDYMAN_TM, "Bag construction debris, vacuum dust, and haul off-site")
)

val DEFAULT_SCOPE_EXCLUSIONS = listOf(
    "Includes up to 2 finish coats of specified paint; extreme color changes (e.g., dark red to white) may require an additional primer coat.",
    "Excludes remediation of hidden mold, asbestos, lead paint, or structural rot discovered behind drywall or baseboards.",
    "Homeowner to clear small personal items and fragile decor prior to arrival; heavy furniture center-stacked and covered.",
    "Material prices valid for 14 days based on current regional supply house pricing.",
    "Electrical fixture removal beyond standard switch/outlet cover plates is excluded unless itemized.",
    "Subfloor leveling beyond minor 1/8-inch feathering compound is billed as a change order if uncovered during demo."
)

/**
 * Pure-Kotlin JSON codec so Room entities and calculators run identically on Android and pure JVM unit tests.
 */
internal object PureJsonCodec {
    fun escape(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> {
                    if (ch.code < 0x20) {
                        append("\\u%04x".format(ch.code))
                    } else {
                        append(ch)
                    }
                }
            }
        }
        append('"')
    }

    fun encodeStringArray(list: List<String>): String =
        list.joinToString(separator = ",", prefix = "[", postfix = "]") { escape(it) }

    fun decodeStringArray(json: String): List<String> {
        val trimmed = json.trim()
        if (trimmed.length < 2 || trimmed.first() != '[' || trimmed.last() != ']') return emptyList()
        val parser = Cursor(trimmed)
        parser.expect('[')
        val result = mutableListOf<String>()
        parser.skipWhitespace()
        if (parser.peek() == ']') return result
        while (!parser.eof()) {
            parser.skipWhitespace()
            val v = parser.readValue()
            if (v is String) result.add(v)
            parser.skipWhitespace()
            when (parser.peek()) {
                ',' -> parser.next()
                ']' -> break
                else -> break
            }
        }
        return result
    }

    fun decodeObjectArray(json: String): List<Map<String, Any?>> {
        val trimmed = json.trim()
        if (trimmed.length < 2 || trimmed.first() != '[' || trimmed.last() != ']') return emptyList()
        val parser = Cursor(trimmed)
        parser.expect('[')
        val result = mutableListOf<Map<String, Any?>>()
        parser.skipWhitespace()
        if (parser.peek() == ']') return result
        while (!parser.eof()) {
            parser.skipWhitespace()
            val obj = parser.readValue()
            @Suppress("UNCHECKED_CAST")
            if (obj is Map<*, *>) {
                result.add(obj as Map<String, Any?>)
            }
            parser.skipWhitespace()
            when (parser.peek()) {
                ',' -> parser.next()
                ']' -> break
                else -> break
            }
        }
        return result
    }

    private class Cursor(private val src: String) {
        private var pos = 0

        fun eof(): Boolean = pos >= src.length
        fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'
        fun next(): Char = src[pos++]

        fun skipWhitespace() {
            while (!eof() && src[pos].isWhitespace()) pos++
        }

        fun expect(ch: Char) {
            skipWhitespace()
            if (!eof() && src[pos] == ch) pos++
        }

        fun readValue(): Any? {
            skipWhitespace()
            if (eof()) return null
            return when (peek()) {
                '"' -> readString()
                '{' -> readObject()
                '[' -> readArray()
                't', 'f' -> readBoolean()
                'n' -> readNull()
                else -> readNumber()
            }
        }

        private fun readObject(): Map<String, Any?> {
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return map
            }
            while (!eof()) {
                skipWhitespace()
                if (peek() != '"') break
                val key = readString()
                skipWhitespace()
                if (peek() == ':') pos++
                val value = readValue()
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        break
                    }
                    else -> break
                }
            }
            return map
        }

        private fun readArray(): List<Any?> {
            expect('[')
            val list = mutableListOf<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return list
            }
            while (!eof()) {
                list.add(readValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        break
                    }
                    else -> break
                }
            }
            return list
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (!eof()) {
                val ch = next()
                if (ch == '"') break
                if (ch == '\\' && !eof()) {
                    when (val esc = next()) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'u' -> {
                            if (pos + 4 <= src.length) {
                                val hex = src.substring(pos, pos + 4)
                                pos += 4
                                hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                            }
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun readBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4
                true
            } else {
                pos += 5
                false
            }
        }

        private fun readNull(): Any? {
            if (src.startsWith("null", pos)) pos += 4
            return null
        }

        private fun readNumber(): Double {
            val start = pos
            while (!eof() && src[pos] in "0123456789+-.eE") pos++
            return src.substring(start, pos).toDoubleOrNull() ?: 0.0
        }
    }
}

data class QuoteLineItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val category: String, // "MATERIAL" or "LABOR"
    val skuCode: String = "",
    val quantity: Double,
    val unit: String, // "gal", "sheet", "lf", "hrs", "ea", "roll", "bucket", "sqft"
    val unitPrice: Double,
    val budgetPrice: Double = unitPrice * 0.78,
    val standardPrice: Double = unitPrice,
    val proPrice: Double = unitPrice * 1.32,
    val notes: String = "",
    val isCustomPriceSaved: Boolean = false
) {
    val lineTotal: Double
        get() = quantity * unitPrice

    fun toJsonString(): String = buildString {
        append('{')
        append("\"id\":").append(PureJsonCodec.escape(id)).append(',')
        append("\"name\":").append(PureJsonCodec.escape(name)).append(',')
        append("\"category\":").append(PureJsonCodec.escape(category)).append(',')
        append("\"skuCode\":").append(PureJsonCodec.escape(skuCode)).append(',')
        append("\"quantity\":").append(quantity).append(',')
        append("\"unit\":").append(PureJsonCodec.escape(unit)).append(',')
        append("\"unitPrice\":").append(unitPrice).append(',')
        append("\"budgetPrice\":").append(budgetPrice).append(',')
        append("\"standardPrice\":").append(standardPrice).append(',')
        append("\"proPrice\":").append(proPrice).append(',')
        append("\"notes\":").append(PureJsonCodec.escape(notes)).append(',')
        append("\"isCustomPriceSaved\":").append(isCustomPriceSaved)
        append('}')
    }

    companion object {
        fun fromMap(map: Map<String, Any?>): QuoteLineItem {
            val unitPrice = (map["unitPrice"] as? Number)?.toDouble() ?: 25.0
            return QuoteLineItem(
                id = (map["id"] as? String)?.ifBlank { UUID.randomUUID().toString() } ?: UUID.randomUUID().toString(),
                name = (map["name"] as? String)?.ifBlank { "Item" } ?: "Item",
                category = (map["category"] as? String)?.ifBlank { "MATERIAL" } ?: "MATERIAL",
                skuCode = (map["skuCode"] as? String) ?: "",
                quantity = (map["quantity"] as? Number)?.toDouble() ?: 1.0,
                unit = (map["unit"] as? String)?.ifBlank { "ea" } ?: "ea",
                unitPrice = unitPrice,
                budgetPrice = (map["budgetPrice"] as? Number)?.toDouble() ?: (unitPrice * 0.78),
                standardPrice = (map["standardPrice"] as? Number)?.toDouble() ?: unitPrice,
                proPrice = (map["proPrice"] as? Number)?.toDouble() ?: (unitPrice * 1.32),
                notes = (map["notes"] as? String) ?: "",
                isCustomPriceSaved = (map["isCustomPriceSaved"] as? Boolean) ?: false
            )
        }
    }
}

@Entity(tableName = "quotes")
data class QuoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val clientName: String,
    val clientPhone: String,
    val jobAddress: String,
    val tradeType: String, // TradeTemplateType.name
    val captureTier: String, // CaptureTier.name
    val status: String, // QuoteStatus.name
    val lengthFt: Int,
    val widthFt: Int,
    val ceilingHeightFt: Int,
    val dimensionSource: String, // DimensionSource.name
    val materialTier: String, // MaterialQualityTier.name
    val hourlyLaborRate: Double,
    val materialMarkupPercent: Double,
    val taxRatePercent: Double,
    val voiceTranscript: String,
    val aiInspectionSummary: String,
    val fallbackBannerNote: String,
    val scopeChipsJson: String,
    val lineItemsJson: String,
    val exclusionsJson: String,
    val capturedFramesJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val wallSqFt: Int
        get() = 2 * (lengthFt + widthFt) * ceilingHeightFt

    val netPaintableWallSqFt: Int
        get() = (wallSqFt - 35).coerceAtLeast(40) // Deducts 1 standard 21 sqft door + 14 sqft window

    val ceilingSqFt: Int
        get() = lengthFt * widthFt

    val perimeterLinearFt: Int
        get() = 2 * (lengthFt + widthFt)

    fun parseLineItems(): List<QuoteLineItem> {
        if (lineItemsJson.isBlank()) return emptyList()
        return try {
            PureJsonCodec.decodeObjectArray(lineItemsJson).map { QuoteLineItem.fromMap(it) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun parseScopeChips(): List<String> = parseStringList(scopeChipsJson)
    fun parseExclusions(): List<String> = parseStringList(exclusionsJson)
    fun parseCapturedFrames(): List<String> = parseStringList(capturedFramesJson)

    val materialsSubtotal: Double
        get() = parseLineItems().filter { it.category == "MATERIAL" }.sumOf { it.lineTotal }

    val materialsWithMarkup: Double
        get() = materialsSubtotal * (1.0 + materialMarkupPercent / 100.0)

    val markupDollarAmount: Double
        get() = materialsWithMarkup - materialsSubtotal

    val laborSubtotal: Double
        get() = parseLineItems().filter { it.category == "LABOR" }.sumOf { it.lineTotal }

    val totalLaborHours: Double
        get() = parseLineItems().filter { it.category == "LABOR" }.sumOf { it.quantity }

    val taxAmount: Double
        get() = materialsWithMarkup * (taxRatePercent / 100.0)

    val grandTotal: Double
        get() {
            var matSub = 0.0
            var labSub = 0.0
            for (item in parseLineItems()) {
                if (item.category == "MATERIAL") {
                    matSub += item.lineTotal
                } else if (item.category == "LABOR") {
                    labSub += item.lineTotal
                }
            }
            val matMarkedUp = matSub * (1.0 + materialMarkupPercent / 100.0)
            val tax = matMarkedUp * (taxRatePercent / 100.0)
            return matMarkedUp + labSub + tax
        }

    companion object {
        fun encodeLineItems(items: List<QuoteLineItem>): String =
            items.joinToString(separator = ",", prefix = "[", postfix = "]") { it.toJsonString() }

        fun encodeStringList(list: List<String>): String = PureJsonCodec.encodeStringArray(list)

        fun parseStringList(json: String): List<String> {
            if (json.isBlank()) return emptyList()
            return try {
                PureJsonCodec.decodeStringArray(json)
            } catch (e: Exception) {
                emptyList()
            }
        }
    }
}

@Entity(tableName = "price_book")
data class PriceBookItemEntity(
    @PrimaryKey val skuCode: String,
    val name: String,
    val tradeCategory: String, // TradeTemplateType.name
    val unit: String,
    val budgetPrice: Double,
    val standardPrice: Double,
    val proPrice: Double,
    val customOverridePrice: Double? = null,
    val isCustomOverride: Boolean = false,
    val coverageInfo: String = "",
    val supplierReference: String = "Pro Desk Regional Avg"
) {
    fun priceForTier(tier: MaterialQualityTier): Double {
        if (isCustomOverride && customOverridePrice != null) {
            val raw = when (tier) {
                MaterialQualityTier.BUDGET -> customOverridePrice * 0.80
                MaterialQualityTier.STANDARD -> customOverridePrice
                MaterialQualityTier.PRO_PREMIUM -> customOverridePrice * 1.28
            }
            return (raw * 100.0).roundToInt() / 100.0
        }
        return when (tier) {
            MaterialQualityTier.BUDGET -> budgetPrice
            MaterialQualityTier.STANDARD -> standardPrice
            MaterialQualityTier.PRO_PREMIUM -> proPrice
        }
    }
}

@Entity(tableName = "contractor_profile")
data class ContractorProfileEntity(
    @PrimaryKey val id: Int = 1,
    val companyName: String = "Apex Field Contracting LLC",
    val contractorName: String = "Marcus Vance",
    val phone: String = "(512) 555-0194",
    val licenseNumber: String = "TX-HIC #409821",
    val hourlyLaborRate: Double = 75.0,
    val materialMarkupPercent: Double = 20.0,
    val taxRatePercent: Double = 8.25,
    val defaultMaterialTier: String = MaterialQualityTier.STANDARD.name,
    val quotesUsedThisMonth: Int = 1,
    val freeQuotesLimit: Int = 2,
    val isProSubscribed: Boolean = false,
    val simulateOfflineDeadZone: Boolean = false
)
