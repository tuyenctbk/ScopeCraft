package com.example.domain

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import com.example.data.CaptureTier
import com.example.data.DEFAULT_SCOPE_EXCLUSIONS
import com.example.data.DimensionSource
import com.example.data.MaterialQualityTier
import com.example.data.PriceBookItemEntity
import com.example.data.QuoteEntity
import com.example.data.QuoteLineItem
import com.example.data.QuoteStatus
import com.example.data.TradeTemplateType
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

data class JobsiteWalkthroughScenario(
    val id: String,
    val title: String,
    val clientName: String,
    val clientPhone: String,
    val jobAddress: String,
    val tradeType: TradeTemplateType,
    val lengthFt: Int,
    val widthFt: Int,
    val ceilingFt: Int,
    val transcript: String,
    val scopeChips: List<String>,
    val frameDescriptions: List<String>
)

val DEMO_WALKTHROUGH_SCENARIOS = listOf(
    JobsiteWalkthroughScenario(
        id = "paint_drywall_bedroom",
        title = "Cracked Wall Skim, 2-Coat Paint & Baseboards",
        clientName = "Elena Rostova",
        clientPhone = "(512) 555-0182",
        jobAddress = "2914 Barton Creek Blvd, Austin TX",
        tradeType = TradeTemplateType.INTERIOR_PAINT,
        lengthFt = 14,
        widthFt = 12,
        ceilingFt = 8,
        transcript = "We are walking through a 12 by 14 bedroom with 8-foot ceilings. We're skimming this diagonal cracked drywall wall, spot-priming the repairs, rolling two coats of eggshell wall paint, painting the door and window trim white semi-gloss, and replacing the baseboards around the perimeter.",
        scopeChips = listOf("patch_cracks", "skim_coat", "spot_prime", "paint_walls_2c", "paint_trim", "replace_baseboards", "caulk_putty"),
        frameDescriptions = listOf(
            "Frame 1: South Wall 6ft Diagonal Settling Crack + 80\" Door Anchor",
            "Frame 2: Scuffed 4-1/4\" Baseboards Along 52 LF Perimeter",
            "Frame 3: East Window Casing & Drywall Corner Seam"
        )
    ),
    JobsiteWalkthroughScenario(
        id = "bath_water_drywall",
        title = "Water-Damaged Drywall Cutout & Ceiling Repaint",
        clientName = "Devon & Priya Patel",
        clientPhone = "(512) 555-0167",
        jobAddress = "710 Mueller Lake Dr, Austin TX",
        tradeType = TradeTemplateType.DRYWALL_REPAIR,
        lengthFt = 10,
        widthFt = 8,
        ceilingFt = 9,
        transcript = "Upstairs bathroom, roughly 8 by 10 with 9-foot ceilings. Upstairs leak stained the ceiling and softened a 4 by 8 section of drywall near the vanity. Need to cut out and hang 2 new sheets of half-inch drywall, tape and hot-mud seams, skim coat smooth, block water stains with KILZ primer, and repaint the ceiling and walls.",
        scopeChips = listOf("water_cutout", "patch_cracks", "skim_coat", "spot_prime", "paint_ceiling", "paint_walls_2c", "debris_haul"),
        frameDescriptions = listOf(
            "Frame 1: Ceiling Water Stain Ring & Soft Drywall Section (4x8 ft)",
            "Frame 2: Vanity Wall Plumbing Access Cutout & Moisture Line"
        )
    ),
    JobsiteWalkthroughScenario(
        id = "living_trim_lvp",
        title = "Living Room LVP Flooring & Craftsman Baseboards",
        clientName = "Garrett Thorne",
        clientPhone = "(512) 555-0133",
        jobAddress = "4502 South Congress Ave, Austin TX",
        tradeType = TradeTemplateType.FLOORING_LVP,
        lengthFt = 20,
        widthFt = 15,
        ceilingFt = 9,
        transcript = "15 by 20 living room with 9-foot ceilings. Pulling old carpet, laying vapor barrier and 300 square feet of 20-mil click-lock luxury vinyl plank flooring, installing new primed craftsman baseboards and quarter-round shoe molding around the 70-foot perimeter, caulking and painting the trim.",
        scopeChips = listOf("install_lvp", "replace_baseboards", "quarter_round", "caulk_putty", "paint_trim", "debris_haul"),
        frameDescriptions = listOf(
            "Frame 1: 15x20 Subfloor Slab & 80\" Patio Slider Door Scale Reference",
            "Frame 2: 70 LF Perimeter Baseboard & Door Transition Thresholds"
        )
    )
)

object OfflineTradeCalculators {

    /**
     * Layer 4 Fallback B: Deterministic Kotlin Trade Calculators.
     * Executes in <50ms completely offline using the bundled/customized SQLite Price Book.
     */
    fun generateDeterministicQuote(
        title: String,
        clientName: String,
        clientPhone: String,
        jobAddress: String,
        tradeType: TradeTemplateType,
        captureTier: CaptureTier,
        lengthFt: Int,
        widthFt: Int,
        ceilingHeightFt: Int,
        dimensionSource: DimensionSource,
        materialTier: MaterialQualityTier,
        hourlyLaborRate: Double,
        materialMarkupPercent: Double,
        taxRatePercent: Double,
        voiceTranscript: String,
        selectedScopeChips: List<String>,
        capturedFrames: List<String>,
        priceBook: List<PriceBookItemEntity>,
        statusOverride: QuoteStatus = QuoteStatus.TEMPLATE_FALLBACK,
        fallbackBanner: String = "Created offline with Smart Trade Templates (Deterministic Kotlin Math)"
    ): QuoteEntity {
        val priceMap = priceBook.associateBy { it.skuCode }
        val wallSqFt = 2 * (lengthFt + widthFt) * ceilingHeightFt
        val netWallSqFt = max(40, wallSqFt - 35) // Standard door + window deduction
        val ceilingSqFt = lengthFt * widthFt
        val perimeterLf = 2 * (lengthFt + widthFt)

        val chips = selectedScopeChips.toSet()
        val items = mutableListOf<QuoteLineItem>()

        fun addSkuMaterial(sku: String, qty: Double, note: String) {
            val entry = priceMap[sku]
            val cleanQty = (qty * 10.0).roundToInt() / 10.0
            if (cleanQty <= 0.0) return
            if (entry != null) {
                items.add(
                    QuoteLineItem(
                        name = entry.name,
                        category = "MATERIAL",
                        skuCode = entry.skuCode,
                        quantity = cleanQty,
                        unit = entry.unit,
                        unitPrice = entry.priceForTier(materialTier),
                        budgetPrice = entry.budgetPrice,
                        standardPrice = entry.standardPrice,
                        proPrice = entry.proPrice,
                        notes = note,
                        isCustomPriceSaved = entry.isCustomOverride
                    )
                )
            }
        }

        fun addLabor(sku: String, name: String, hours: Double, note: String) {
            val cleanHrs = ((hours * 2.0).roundToInt() / 2.0).coerceAtLeast(0.5)
            items.add(
                QuoteLineItem(
                    name = name,
                    category = "LABOR",
                    skuCode = sku,
                    quantity = cleanHrs,
                    unit = "hrs",
                    unitPrice = hourlyLaborRate,
                    budgetPrice = hourlyLaborRate,
                    standardPrice = hourlyLaborRate,
                    proPrice = hourlyLaborRate,
                    notes = note
                )
            )
        }

        val includeDrywallCutout = "water_cutout" in chips || tradeType == TradeTemplateType.DRYWALL_REPAIR
        val includeDrywallPatch = "patch_cracks" in chips || tradeType == TradeTemplateType.DRYWALL_REPAIR
        val includeSkimCoat = "skim_coat" in chips || tradeType == TradeTemplateType.DRYWALL_REPAIR
        val includeSpotPrime = "spot_prime" in chips || includeSkimCoat || tradeType == TradeTemplateType.INTERIOR_PAINT
        val includeWallsPaint = "paint_walls_2c" in chips || tradeType == TradeTemplateType.INTERIOR_PAINT
        val includeCeilingPaint = "paint_ceiling" in chips
        val includeTrimPaint = "paint_trim" in chips || "replace_baseboards" in chips || tradeType == TradeTemplateType.TRIM_BASEBOARD
        val includeBaseboardReplace = "replace_baseboards" in chips || tradeType == TradeTemplateType.TRIM_BASEBOARD
        val includeShoeMolding = "quarter_round" in chips
        val includeCaulk = "caulk_putty" in chips || includeBaseboardReplace
        val includeLvp = "install_lvp" in chips || tradeType == TradeTemplateType.FLOORING_LVP
        val includeMasking = "masking_prep" in chips || includeWallsPaint || includeSkimCoat
        val includeDebris = "debris_haul" in chips || includeDrywallCutout || includeBaseboardReplace || includeLvp

        // 1. Drywall Repair & Skim Coating Formulas
        if (includeDrywallCutout) {
            val sheets = max(2.0, ceil(netWallSqFt * 0.20 / 32.0))
            addSkuMaterial("DRY-SHT-12", sheets, "Replace damaged 1/2\" drywall sections (32 sq ft/sheet)")
            addSkuMaterial("DRY-HOTMUD-45", 1.0, "45-min setting compound for deep joint pre-fill")
            addSkuMaterial("DRY-TAPE-MESH", 1.0, "Fiberglass mesh joint tape & 1-1/4\" drywall screws")
            addLabor("LAB-DRY-HANG", "Demo Damaged Board, Hang & Tape New Drywall Sheets", sheets * 1.25, "Includes stud backing & seam taping")
        } else if (includeDrywallPatch) {
            addSkuMaterial("DRY-HOTMUD-45", 1.0, "Crack & nail-pop repair setting compound")
            addSkuMaterial("DRY-TAPE-MESH", 1.0, "Joint reinforcement mesh tape")
            addLabor("LAB-DRY-PATCH", "Drywall Crack Routing, Taping & Patch Sanding Labor", 2.0, "Prep settling cracks and surface gouges")
        }

        if (includeSkimCoat) {
            // Skim coating 1 primary accent/damaged wall (~30% of room walls) or full drywall job
            val skimSqFt = if (tradeType == TradeTemplateType.DRYWALL_REPAIR) (netWallSqFt * 0.5).roundToInt() else (netWallSqFt * 0.30).roundToInt()
            val mudBuckets = max(1.0, ceil(skimSqFt / 120.0))
            addSkuMaterial("DRY-MUD-45G", mudBuckets, "Level 4 skim coat (~$skimSqFt sq ft surface area)")
            addSkuMaterial("DRY-SAND-PVA", 1.0, "PVA sealer & 220-grit finish sanding sponges")
            addLabor("LAB-DRY-SKIM", "Level 4 Skim Coat Application & Dustless Finish Sanding", max(2.5, skimSqFt / 45.0), "2 skim passes + fine sponge sanding")
        }

        // 2. Interior Painting Formulas (350 sq ft/gal per coat)
        if (includeSpotPrime) {
            val primerGals = max(1.0, ceil(netWallSqFt / 350.0))
            addSkuMaterial("PRM-STAIN-GAL", primerGals, "Prime patched/skimmed surfaces & block stains")
        }

        if (includeWallsPaint) {
            // 2 finish coats = netWallSqFt * 2 / 375 sq ft per gal
            val paintGals = max(1.0, ceil((netWallSqFt * 2.0) / 375.0))
            addSkuMaterial("PNT-WALL-EGG", paintGals, "2 finish coats on $netWallSqFt net paintable wall sq ft")
            val paintLaborHrs = max(3.0, (netWallSqFt / 85.0))
            addLabor("LAB-PNT-WALLS", "Prime, Cut-In Edges & Roll 2 Coats Wall Paint Labor", paintLaborHrs, "$netWallSqFt net sq ft @ $ceilingHeightFt ft ceiling height")
        }

        if (includeCeilingPaint) {
            val ceilGals = max(1.0, ceil(ceilingSqFt / 350.0))
            addSkuMaterial("PNT-CEIL-FLT", ceilGals, "Ceiling flat white for $ceilingSqFt sq ft ceiling")
            addLabor("LAB-PNT-CEIL", "Cut-In & Roll Ceiling Flat White Labor", max(1.5, ceilingSqFt / 110.0), "$ceilingSqFt sq ft ceiling area")
        }

        // 3. Baseboards & Trim Carpentry Formulas (Perimeter LF + 10% waste)
        if (includeBaseboardReplace) {
            val trimLfWithWaste = ceil(perimeterLf * 1.10)
            addSkuMaterial("TRM-BASE-MDF4", trimLfWithWaste, "$perimeterLf LF perimeter + 10% miter & cut waste")
            addLabor("LAB-TRIM-INST", "Demo Old Trim, Miter Cut & Install New Baseboards", max(2.5, perimeterLf / 18.0), "$perimeterLf linear ft perimeter carpentry")
        }

        if (includeShoeMolding) {
            val shoeLfWithWaste = ceil(perimeterLf * 1.10)
            addSkuMaterial("TRM-SHOE-QR", shoeLfWithWaste, "$perimeterLf LF floor perimeter + 10% waste")
            addLabor("LAB-TRIM-SHOE", "Miter & Brad-Nail Quarter-Round Shoe Molding", max(1.5, perimeterLf / 28.0), "$perimeterLf linear ft shoe molding")
        }

        if (includeCaulk) {
            addSkuMaterial("TRM-CAULK-FAST", 1.0, "Caulk top baseboard seam & fill brad nail holes")
        }

        if (includeTrimPaint) {
            addSkuMaterial("PNT-TRIM-SGL", 1.0, "Semi-gloss urethane enamel for $perimeterLf LF trim & doors")
            addLabor("LAB-PNT-TRIM", "Scuff-Sand, Caulk & Apply Semi-Gloss Trim Enamel", max(2.0, perimeterLf / 26.0), "$perimeterLf LF baseboards + door casings")
        }

        // 4. LVP Flooring Formulas (Floor Sq Ft + 10% cut waste)
        if (includeLvp) {
            val lvpSqFtWithWaste = ceil(ceilingSqFt * 1.10)
            addSkuMaterial("FLR-LVP-20MIL", lvpSqFtWithWaste, "$ceilingSqFt sq ft floor + 10% plank cut waste")
            addSkuMaterial("FLR-UNDER-VPR", max(1.0, ceil(ceilingSqFt / 250.0)), "Moisture barrier & threshold transition strips")
            addLabor("LAB-FLR-LVP", "Subfloor Prep & Click-Lock LVP Flooring Installation", max(4.0, ceilingSqFt / 35.0), "$ceilingSqFt sq ft floor area")
        }

        // 5. Masking, Consumables & Cleanup
        if (includeMasking) {
            addSkuMaterial("PRP-MASK-KIT", 1.0, "Mask floors, hardware & fixtures")
            addSkuMaterial("PRP-ROLLER-SET", 1.0, "Pro rollers, tray liners & cut-in brushes")
        }

        if (includeDebris) {
            addSkuMaterial("HND-DISPOSAL", 1.0, "Bag jobsite debris, HEPA vacuum & haul away")
        }

        // Fallback if no specific chips matched (General Handyman T&M)
        if (items.isEmpty()) {
            addSkuMaterial("HND-HDWR-MISC", 1.0, "General handyman fasteners, anchors & patch materials")
            addSkuMaterial("PRP-MASK-KIT", 1.0, "Work area floor & dust protection")
            addLabor("LAB-HND-TM", "Skilled Handyman Repair & Installation Labor", 4.0, "On-site troubleshooting, repair & finish work")
        }

        val inspectionSummary = buildString {
            append("Room: ${lengthFt}' × ${widthFt}' (${ceilingHeightFt}' ceiling) • ")
            append("$netWallSqFt net wall sq ft • $ceilingSqFt floor/ceiling sq ft • $perimeterLf LF perimeter. ")
            append("Calculated with ${materialTier.label} tier materials and $${hourlyLaborRate.toInt()}/hr labor rate.")
        }

        return QuoteEntity(
            title = title.ifBlank { "${tradeType.shortLabel} — ${lengthFt}×${widthFt} Room" },
            clientName = clientName.ifBlank { "Homeowner Client" },
            clientPhone = clientPhone,
            jobAddress = jobAddress.ifBlank { "Residential Jobsite" },
            tradeType = tradeType.name,
            captureTier = captureTier.name,
            status = statusOverride.name,
            lengthFt = lengthFt,
            widthFt = widthFt,
            ceilingHeightFt = ceilingHeightFt,
            dimensionSource = dimensionSource.name,
            materialTier = materialTier.name,
            hourlyLaborRate = hourlyLaborRate,
            materialMarkupPercent = materialMarkupPercent,
            taxRatePercent = taxRatePercent,
            voiceTranscript = voiceTranscript,
            aiInspectionSummary = inspectionSummary,
            fallbackBannerNote = fallbackBanner,
            scopeChipsJson = QuoteEntity.encodeStringList(selectedScopeChips),
            lineItemsJson = QuoteEntity.encodeLineItems(items),
            exclusionsJson = QuoteEntity.encodeStringList(DEFAULT_SCOPE_EXCLUSIONS.take(4)),
            capturedFramesJson = QuoteEntity.encodeStringList(capturedFrames)
        )
    }

    /**
     * Dynamically scales room-dimension-dependent line items (wall paint, drywall, baseboards, LVP)
     * when the contractor taps a Room Preset or +/- dimension steppers on Screen 2.
     */
    fun rescaleQuoteForNewDimensions(
        quote: QuoteEntity,
        newLengthFt: Int,
        newWidthFt: Int,
        newCeilingFt: Int,
        newSource: DimensionSource
    ): QuoteEntity {
        val tempUpdated = quote.copy(
            lengthFt = newLengthFt,
            widthFt = newWidthFt,
            ceilingHeightFt = newCeilingFt,
            dimensionSource = newSource.name,
            updatedAt = System.currentTimeMillis()
        )
        if (newLengthFt == quote.lengthFt &&
            newWidthFt == quote.widthFt &&
            newCeilingFt == quote.ceilingHeightFt
        ) {
            return tempUpdated
        }

        val oldWallSqFt = max(40, quote.netPaintableWallSqFt).toDouble()
        val oldFloorSqFt = max(20, quote.ceilingSqFt).toDouble()
        val oldPerimLf = max(16, quote.perimeterLinearFt).toDouble()

        val newWallSqFt = max(40, tempUpdated.netPaintableWallSqFt).toDouble()
        val newFloorSqFt = max(20, tempUpdated.ceilingSqFt).toDouble()
        val newPerimLf = max(16, tempUpdated.perimeterLinearFt).toDouble()

        val wallRatio = newWallSqFt / oldWallSqFt
        val floorRatio = newFloorSqFt / oldFloorSqFt
        val perimRatio = newPerimLf / oldPerimLf

        val rescaledItems = quote.parseLineItems().map { item ->
            val unitLower = item.unit.lowercase()
            val sku = item.skuCode.uppercase()
            val newQty = when {
                unitLower == "lf" || unitLower == "ft" -> {
                    ceil(item.quantity * perimRatio).coerceAtLeast(1.0)
                }
                unitLower == "sqft" || unitLower == "sf" -> {
                    ceil(item.quantity * floorRatio).coerceAtLeast(1.0)
                }
                unitLower == "gal" || unitLower == "sheet" || unitLower == "bucket" -> {
                    val ratio = if (sku.contains("CEIL") || sku.contains("FLR")) floorRatio else wallRatio
                    (item.quantity * ratio).roundToInt().toDouble().coerceAtLeast(1.0)
                }
                item.category == "LABOR" -> {
                    val laborRatio = when {
                        sku.contains("FLR") || sku.contains("CEIL") -> floorRatio
                        sku.contains("TRIM") -> perimRatio
                        else -> (wallRatio + perimRatio) / 2.0
                    }
                    ((item.quantity * laborRatio * 2.0).roundToInt() / 2.0).coerceAtLeast(0.5)
                }
                else -> item.quantity // Keep discrete kits, sets, rolls, and flat disposal fees stable
            }
            item.copy(quantity = newQty)
        }

        val updatedSummary = if (quote.aiInspectionSummary.startsWith("Room: ")) {
            val tierLabel = runCatching { MaterialQualityTier.valueOf(quote.materialTier).label }
                .getOrDefault(quote.materialTier)
            "Room: ${newLengthFt}' × ${newWidthFt}' (${newCeilingFt}' ceiling) • " +
                "${tempUpdated.netPaintableWallSqFt} net wall sq ft • ${tempUpdated.ceilingSqFt} floor/ceiling sq ft • " +
                "${tempUpdated.perimeterLinearFt} LF perimeter. " +
                "Calculated with $tierLabel tier materials and $${quote.hourlyLaborRate.toInt()}/hr labor rate."
        } else {
            quote.aiInspectionSummary
        }

        return tempUpdated.copy(
            aiInspectionSummary = updatedSummary,
            lineItemsJson = QuoteEntity.encodeLineItems(rescaledItems)
        )
    }

    /**
     * Switches all material line items between Budget, Standard, and Pro/Premium tiers in 1 tap.
     */
    fun repriceQuoteForMaterialTier(
        quote: QuoteEntity,
        newTier: MaterialQualityTier,
        priceBook: List<PriceBookItemEntity>
    ): QuoteEntity {
        val priceMap = priceBook.associateBy { it.skuCode }
        val updatedItems = quote.parseLineItems().map { item ->
            if (item.category == "LABOR") {
                item
            } else {
                val catalogMatch = priceMap[item.skuCode]
                val newPrice = when {
                    catalogMatch != null -> catalogMatch.priceForTier(newTier)
                    newTier == MaterialQualityTier.BUDGET -> item.budgetPrice
                    newTier == MaterialQualityTier.STANDARD -> item.standardPrice
                    else -> item.proPrice
                }
                item.copy(unitPrice = ((newPrice * 100.0).roundToInt() / 100.0))
            }
        }
        return quote.copy(
            materialTier = newTier.name,
            lineItemsJson = QuoteEntity.encodeLineItems(updatedItems),
            updatedAt = System.currentTimeMillis()
        )
    }

    /**
     * Generates a synthetic visual jobsite inspection frame Bitmap so multimodal Gemini AI
     * can inspect room geometry, crack markers, and 80" door anchors even on an emulator.
     */
    fun renderSyntheticJobsiteFrame(
        scenarioTitle: String,
        lengthFt: Int,
        widthFt: Int,
        ceilingFt: Int,
        scopeLabels: List<String>
    ): Bitmap {
        val width = 640
        val height = 400
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Background room wall & floor perspective
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#18212E") }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Wall elevation rectangle
        val wallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#253142") }
        canvas.drawRect(60f, 45f, 580f, 305f, wallPaint)

        // Baseboard strip along bottom of wall
        val baseboardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            style = Paint.Style.FILL
        }
        canvas.drawRect(60f, 290f, 580f, 305f, baseboardPaint)

        // Standard 80" Reference Door Frame on left side
        val doorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00D4F5")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRect(95f, 95f, 185f, 305f, doorPaint)

        // Diagonal drywall crack line on center-right wall
        val crackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF8A00")
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        canvas.drawLine(310f, 80f, 360f, 155f, crackPaint)
        canvas.drawLine(360f, 155f, 345f, 210f, crackPaint)
        canvas.drawLine(345f, 210f, 410f, 275f, crackPaint)

        // Dimension laser grid lines
        val laserPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00D4F5")
            style = Paint.Style.STROKE
            strokeWidth = 2f
            pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
        }
        canvas.drawLine(60f, 330f, 580f, 330f, laserPaint)
        canvas.drawLine(40f, 45f, 40f, 305f, laserPaint)

        // Text overlays for multimodal OCR & visual context
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            isFakeBoldText = true
        }
        canvas.drawText("SCOPECRAFT WALKTHROUGH: $scenarioTitle", 65f, 30f, textPaint)

        val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFB74D")
            textSize = 15f
            isFakeBoldText = true
        }
        canvas.drawText("80\" STD DOOR ANCHOR", 85f, 86f, subTextPaint)
        canvas.drawText("DRYWALL CRACK / SKIM ZONE", 300f, 70f, subTextPaint)
        canvas.drawText("ROOM SCALE: ${lengthFt}ft L x ${widthFt}ft W x ${ceilingFt}ft H (Perimeter ${2 * (lengthFt + widthFt)} LF)", 65f, 355f, subTextPaint)

        val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 13f
        }
        val chipsText = "Scope: " + scopeLabels.take(5).joinToString(", ")
        canvas.drawText(chipsText, 65f, 380f, chipPaint)

        return bitmap
    }
}
