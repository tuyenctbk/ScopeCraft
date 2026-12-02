package com.example.domain

import android.content.Context
import androidx.annotation.StringRes
import com.example.R
import com.example.data.CaptureTier
import com.example.data.DEFAULT_SCOPE_EXCLUSIONS
import com.example.data.DimensionSource
import com.example.data.MaterialQualityTier
import com.example.data.PriceBookItemEntity
import com.example.data.QuoteEntity
import com.example.data.QuoteLineItem
import com.example.data.QuoteStatus
import com.example.data.TradeTemplateType
import com.example.ui.defaultScopeExclusions
import com.example.ui.labelRes
import com.example.ui.localizedName
import com.example.ui.shortLabelRes
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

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
        fallbackBanner: String = "",
        context: Context? = null
    ): QuoteEntity {
        fun str(@StringRes resId: Int, fallback: String, vararg args: Any): String {
            return if (context != null) {
                if (args.isEmpty()) context.getString(resId) else context.getString(resId, *args)
            } else {
                fallback
            }
        }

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
                val displayName = context?.let { entry.localizedName(it) } ?: entry.name
                items.add(
                    QuoteLineItem(
                        name = displayName,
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
            addSkuMaterial("DRY-SHT-12", sheets, str(R.string.note_dry_cutout_sheets, "Replace damaged drywall sections (32 sq ft/sheet)"))
            addSkuMaterial("DRY-HOTMUD-45", 1.0, str(R.string.note_dry_hotmud_deep, "45-min setting compound for deep joint pre-fill"))
            addSkuMaterial("DRY-TAPE-MESH", 1.0, str(R.string.note_dry_tape_screws, "Fiberglass mesh joint tape & drywall screws"))
            addLabor(
                "LAB-DRY-HANG",
                str(R.string.lab_dry_hang_name, "Demo Damaged Board, Hang & Tape New Drywall"),
                sheets * 1.25,
                str(R.string.note_dry_hang_labor, "Includes stud backing & seam taping")
            )
        } else if (includeDrywallPatch) {
            addSkuMaterial("DRY-HOTMUD-45", 1.0, str(R.string.note_dry_patch_mud, "Crack & nail-pop repair setting compound"))
            addSkuMaterial("DRY-TAPE-MESH", 1.0, str(R.string.note_dry_patch_tape, "Joint reinforcement mesh tape"))
            addLabor(
                "LAB-DRY-PATCH",
                str(R.string.lab_dry_patch_name, "Drywall Crack Routing, Taping & Patch Sanding"),
                2.0,
                str(R.string.note_dry_patch_labor, "Prep settling cracks and surface gouges")
            )
        }

        if (includeSkimCoat) {
            val skimSqFt = if (tradeType == TradeTemplateType.DRYWALL_REPAIR) (netWallSqFt * 0.5).roundToInt() else (netWallSqFt * 0.30).roundToInt()
            val mudBuckets = max(1.0, ceil(skimSqFt / 120.0))
            addSkuMaterial("DRY-MUD-45G", mudBuckets, str(R.string.note_dry_skim_mud_format, "Level 4 skim coat (~$skimSqFt sq ft surface)", skimSqFt))
            addSkuMaterial("DRY-SAND-PVA", 1.0, str(R.string.note_dry_skim_pva, "PVA sealer & 220-grit finish sanding sponges"))
            addLabor(
                "LAB-DRY-SKIM",
                str(R.string.lab_dry_skim_name, "Level 4 Skim Coat & Dustless Finish Sanding"),
                max(2.5, skimSqFt / 45.0),
                str(R.string.note_dry_skim_labor, "2 skim passes + fine sponge sanding")
            )
        }

        // 2. Interior Painting Formulas (350 sq ft/gal per coat)
        if (includeSpotPrime) {
            val primerGals = max(1.0, ceil(netWallSqFt / 350.0))
            addSkuMaterial("PRM-STAIN-GAL", primerGals, str(R.string.note_prm_stain, "Prime patched/skimmed surfaces & block stains"))
        }

        if (includeWallsPaint) {
            val paintGals = max(1.0, ceil((netWallSqFt * 2.0) / 375.0))
            addSkuMaterial("PNT-WALL-EGG", paintGals, str(R.string.note_pnt_walls_format, "2 finish coats on $netWallSqFt net wall sq ft", netWallSqFt))
            val paintLaborHrs = max(3.0, (netWallSqFt / 85.0))
            addLabor(
                "LAB-PNT-WALLS",
                str(R.string.lab_pnt_walls_name, "Prime, Cut-In Edges & Roll 2 Coats Wall Paint"),
                paintLaborHrs,
                str(R.string.note_pnt_walls_labor_format, "$netWallSqFt net sq ft @ $ceilingHeightFt ft ceiling", netWallSqFt, ceilingHeightFt)
            )
        }

        if (includeCeilingPaint) {
            val ceilGals = max(1.0, ceil(ceilingSqFt / 350.0))
            addSkuMaterial("PNT-CEIL-FLT", ceilGals, str(R.string.note_pnt_ceil_format, "Ceiling flat white for $ceilingSqFt sq ft ceiling", ceilingSqFt))
            addLabor(
                "LAB-PNT-CEIL",
                str(R.string.lab_pnt_ceil_name, "Cut-In & Roll Ceiling Flat White"),
                max(1.5, ceilingSqFt / 110.0),
                str(R.string.note_pnt_ceil_labor_format, "$ceilingSqFt sq ft ceiling area", ceilingSqFt)
            )
        }

        // 3. Baseboards & Trim Carpentry Formulas (Perimeter LF + 10% waste)
        if (includeBaseboardReplace) {
            val trimLfWithWaste = ceil(perimeterLf * 1.10)
            addSkuMaterial("TRM-BASE-MDF4", trimLfWithWaste, str(R.string.note_trim_base_format, "$perimeterLf LF perimeter + 10% cut waste", perimeterLf))
            addLabor(
                "LAB-TRIM-INST",
                str(R.string.lab_trim_inst_name, "Demo Old Trim, Miter Cut & Install Baseboards"),
                max(2.5, perimeterLf / 18.0),
                str(R.string.note_trim_inst_labor_format, "$perimeterLf LF perimeter carpentry", perimeterLf)
            )
        }

        if (includeShoeMolding) {
            val shoeLfWithWaste = ceil(perimeterLf * 1.10)
            addSkuMaterial("TRM-SHOE-QR", shoeLfWithWaste, str(R.string.note_trim_shoe_format, "$perimeterLf LF floor perimeter + 10% waste", perimeterLf))
            addLabor(
                "LAB-TRIM-SHOE",
                str(R.string.lab_trim_shoe_name, "Miter & Brad-Nail Quarter-Round Shoe Molding"),
                max(1.5, perimeterLf / 28.0),
                str(R.string.note_trim_shoe_labor_format, "$perimeterLf LF shoe molding", perimeterLf)
            )
        }

        if (includeCaulk) {
            addSkuMaterial("TRM-CAULK-FAST", 1.0, str(R.string.note_trim_caulk, "Caulk top baseboard seam & fill nail holes"))
        }

        if (includeTrimPaint) {
            addSkuMaterial("PNT-TRIM-SGL", 1.0, str(R.string.note_pnt_trim_format, "Semi-gloss enamel for $perimeterLf LF trim & doors", perimeterLf))
            addLabor(
                "LAB-PNT-TRIM",
                str(R.string.lab_pnt_trim_name, "Scuff-Sand, Caulk & Apply Trim Enamel"),
                max(2.0, perimeterLf / 26.0),
                str(R.string.note_pnt_trim_labor_format, "$perimeterLf LF baseboards & door casings", perimeterLf)
            )
        }

        // 4. LVP Flooring Formulas (Floor Sq Ft + 10% cut waste)
        if (includeLvp) {
            val lvpSqFtWithWaste = ceil(ceilingSqFt * 1.10)
            addSkuMaterial("FLR-LVP-20MIL", lvpSqFtWithWaste, str(R.string.note_flr_lvp_format, "$ceilingSqFt sq ft floor + 10% plank cut waste", ceilingSqFt))
            addSkuMaterial("FLR-UNDER-VPR", max(1.0, ceil(ceilingSqFt / 250.0)), str(R.string.note_flr_under, "Moisture barrier & transition strips"))
            addLabor(
                "LAB-FLR-LVP",
                str(R.string.lab_flr_lvp_name, "Subfloor Prep & Click-Lock LVP Installation"),
                max(4.0, ceilingSqFt / 35.0),
                str(R.string.note_flr_lvp_labor_format, "$ceilingSqFt sq ft floor area", ceilingSqFt)
            )
        }

        // 5. Masking, Consumables & Cleanup
        if (includeMasking) {
            addSkuMaterial("PRP-MASK-KIT", 1.0, str(R.string.note_prp_mask, "Mask floors, hardware & fixtures"))
            addSkuMaterial("PRP-ROLLER-SET", 1.0, str(R.string.note_prp_roller, "Pro rollers, tray liners & cut-in brushes"))
        }

        if (includeDebris) {
            addSkuMaterial("HND-DISPOSAL", 1.0, str(R.string.note_hnd_disposal, "Bag jobsite debris, HEPA vacuum & haul away"))
        }

        // Fallback if no specific chips matched (General Handyman T&M)
        if (items.isEmpty()) {
            addSkuMaterial("HND-HDWR-MISC", 1.0, str(R.string.note_hnd_hdwr, "General fasteners, anchors & patch supplies"))
            addSkuMaterial("PRP-MASK-KIT", 1.0, str(R.string.note_hnd_protect, "Work area floor & dust protection"))
            addLabor(
                "LAB-HND-TM",
                str(R.string.lab_hnd_tm_name, "Skilled Handyman Repair & Installation Labor"),
                4.0,
                str(R.string.note_hnd_labor, "On-site troubleshooting, repair & finish work")
            )
        }

        val tradeLabel = context?.getString(tradeType.shortLabelRes()) ?: tradeType.shortLabel
        val tierLabel = context?.getString(materialTier.labelRes()) ?: materialTier.label
        val inspectionSummary = str(
            R.string.calc_summary_format,
            "Room: ${lengthFt}' × ${widthFt}' (${ceilingHeightFt}' ceiling) • $netWallSqFt net wall sq ft • $ceilingSqFt floor/ceiling sq ft • $perimeterLf LF perimeter. $tierLabel tier materials, $${hourlyLaborRate.toInt()}/hr labor.",
            lengthFt,
            widthFt,
            ceilingHeightFt,
            netWallSqFt,
            ceilingSqFt,
            perimeterLf,
            tierLabel,
            hourlyLaborRate.toInt()
        )
        val resolvedTitle = title.trim().ifBlank {
            str(R.string.calc_default_title_format, "$tradeLabel — ${lengthFt}×${widthFt} Room", tradeLabel, lengthFt, widthFt)
        }
        val resolvedBanner = fallbackBanner.ifBlank {
            str(R.string.banner_offline_calc_short, "Offline calc • 0 cr")
        }
        val exclusions = context?.let { defaultScopeExclusions(it).take(4) } ?: DEFAULT_SCOPE_EXCLUSIONS.take(4)

        return QuoteEntity(
            title = resolvedTitle,
            clientName = clientName.trim(),
            clientPhone = clientPhone.trim(),
            jobAddress = jobAddress.trim(),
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
            fallbackBannerNote = resolvedBanner,
            scopeChipsJson = QuoteEntity.encodeStringList(selectedScopeChips),
            lineItemsJson = QuoteEntity.encodeLineItems(items),
            exclusionsJson = QuoteEntity.encodeStringList(exclusions),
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
        newSource: DimensionSource,
        context: Context? = null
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

        val isOfflineTemplateQuote = quote.status == QuoteStatus.TEMPLATE_FALLBACK.name ||
            quote.status == QuoteStatus.QUEUED_OFFLINE.name ||
            quote.aiInspectionSummary.startsWith("Room: ")
        val updatedSummary = if (isOfflineTemplateQuote) {
            val tierEnum = runCatching { MaterialQualityTier.valueOf(quote.materialTier) }
                .getOrDefault(MaterialQualityTier.STANDARD)
            val tierLabel = context?.getString(tierEnum.labelRes()) ?: tierEnum.label
            context?.getString(
                R.string.calc_summary_format,
                newLengthFt,
                newWidthFt,
                newCeilingFt,
                tempUpdated.netPaintableWallSqFt,
                tempUpdated.ceilingSqFt,
                tempUpdated.perimeterLinearFt,
                tierLabel,
                quote.hourlyLaborRate.toInt()
            ) ?: ("Room: ${newLengthFt}' × ${newWidthFt}' (${newCeilingFt}' ceiling) • " +
                "${tempUpdated.netPaintableWallSqFt} net wall sq ft • ${tempUpdated.ceilingSqFt} floor/ceiling sq ft • " +
                "${tempUpdated.perimeterLinearFt} LF perimeter. " +
                "$tierLabel tier materials, $${quote.hourlyLaborRate.toInt()}/hr labor.")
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
}
