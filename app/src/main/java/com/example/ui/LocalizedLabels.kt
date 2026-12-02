package com.example.ui

import android.content.Context
import androidx.annotation.StringRes
import com.example.R
import com.example.ai.UsageQuotaSnapshot
import com.example.data.CaptureTier
import com.example.data.DimensionSource
import com.example.data.MaterialQualityTier
import com.example.data.PriceBookItemEntity
import com.example.data.QuoteStatus
import com.example.data.RoomPreset
import com.example.data.TradeTemplateType
import com.example.engagement.AppEventType

data class UiText(
    @StringRes val resId: Int,
    val args: List<Any> = emptyList()
) {
    fun resolve(context: Context): String {
        if (args.isEmpty()) return context.getString(resId)
        val resolvedArgs = args.map { arg ->
            if (arg is UiText) arg.resolve(context) else arg
        }
        return context.getString(resId, *resolvedArgs.toTypedArray())
    }
}

@StringRes
fun CaptureTier.badgeRes(): Int = when (this) {
    CaptureTier.VIDEO_WALKTHROUGH -> R.string.mode_video_badge
    CaptureTier.TRUCK_MODE_PHOTOS -> R.string.mode_photos_badge
    CaptureTier.SILENT_SCOPE_CHIPS -> R.string.mode_chips_badge
    CaptureTier.OFFLINE_CALCULATOR -> R.string.mode_offline_badge
}

@StringRes
fun CaptureTier.titleRes(): Int = when (this) {
    CaptureTier.VIDEO_WALKTHROUGH -> R.string.mode_video_walkthrough
    CaptureTier.TRUCK_MODE_PHOTOS -> R.string.mode_truck_photos_voice
    CaptureTier.SILENT_SCOPE_CHIPS -> R.string.mode_silent_scope_chips
    CaptureTier.OFFLINE_CALCULATOR -> R.string.mode_offline_calculator
}

@StringRes
fun CaptureTier.subtitleRes(): Int = when (this) {
    CaptureTier.VIDEO_WALKTHROUGH -> R.string.mode_video_subtitle
    CaptureTier.TRUCK_MODE_PHOTOS -> R.string.mode_photos_subtitle
    CaptureTier.SILENT_SCOPE_CHIPS -> R.string.mode_chips_subtitle
    CaptureTier.OFFLINE_CALCULATOR -> R.string.mode_offline_subtitle
}

@StringRes
fun DimensionSource.labelRes(): Int = when (this) {
    DimensionSource.ARCORE_TAP -> R.string.dim_source_ar
    DimensionSource.AI_VISUAL_EST -> R.string.dim_source_ai
    DimensionSource.ROOM_PRESET -> R.string.dim_source_preset
    DimensionSource.MANUAL_STEPPER -> R.string.dim_source_manual
}

@StringRes
fun MaterialQualityTier.labelRes(): Int = when (this) {
    MaterialQualityTier.BUDGET -> R.string.tier_budget
    MaterialQualityTier.STANDARD -> R.string.tier_standard
    MaterialQualityTier.PRO_PREMIUM -> R.string.tier_pro
}

@StringRes
fun MaterialQualityTier.subtitleRes(): Int = when (this) {
    MaterialQualityTier.BUDGET -> R.string.tier_budget_subtitle
    MaterialQualityTier.STANDARD -> R.string.tier_standard_subtitle
    MaterialQualityTier.PRO_PREMIUM -> R.string.tier_pro_subtitle
}

@StringRes
fun QuoteStatus.labelRes(): Int = when (this) {
    QuoteStatus.DRAFT -> R.string.status_draft
    QuoteStatus.QUEUED_OFFLINE -> R.string.status_queued
    QuoteStatus.AI_GENERATED -> R.string.status_ai_quote
    QuoteStatus.TEXT_AI_FALLBACK -> R.string.status_eco_lite
    QuoteStatus.TEMPLATE_FALLBACK -> R.string.status_offline_quote
    QuoteStatus.SENT -> R.string.status_sent
    QuoteStatus.APPROVED -> R.string.status_approved
}

@StringRes
fun TradeTemplateType.shortLabelRes(): Int = when (this) {
    TradeTemplateType.INTERIOR_PAINT -> R.string.trade_paint
    TradeTemplateType.DRYWALL_REPAIR -> R.string.trade_drywall
    TradeTemplateType.TRIM_BASEBOARD -> R.string.trade_trim
    TradeTemplateType.FLOORING_LVP -> R.string.trade_flooring
    TradeTemplateType.HANDYMAN_TM -> R.string.trade_handyman
}

@StringRes
fun scopeChipLabelRes(chipId: String): Int? = when (chipId) {
    "patch_cracks", "crack_patch" -> R.string.chip_crack_patch
    "skim_coat" -> R.string.chip_skim_coat
    "spot_prime", "water_stain" -> R.string.chip_water_stain
    "paint_walls_2c", "2coat_walls" -> R.string.chip_2coat_walls
    "paint_ceiling", "ceiling_paint" -> R.string.chip_ceiling_paint
    "paint_trim", "door_casing" -> R.string.chip_door_casing
    "replace_baseboards", "baseboards" -> R.string.chip_baseboards
    "quarter_round" -> R.string.chip_quarter_round
    "caulk_putty" -> R.string.chip_caulk_putty
    "water_cutout" -> R.string.chip_water_cutout
    "install_lvp", "lvp_floor" -> R.string.chip_lvp_floor
    "masking_prep", "mask_protect" -> R.string.chip_mask_protect
    "debris_haul", "haul_debris" -> R.string.chip_haul_debris
    else -> null
}

@StringRes
fun RoomPreset.labelRes(): Int? = when (id) {
    "bath_small" -> R.string.preset_bath_small
    "bed_std" -> R.string.preset_bed_std
    "bed_master" -> R.string.preset_bed_master
    "living_lg" -> R.string.preset_living_lg
    "garage_2car" -> R.string.preset_garage_2car
    else -> null
}

@StringRes
fun lineItemCategoryLabelRes(category: String): Int =
    if (category.equals("LABOR", ignoreCase = true)) R.string.chip_labor else R.string.chip_material

@StringRes
fun unitLabelRes(unit: String): Int? = when (unit.lowercase()) {
    "gal" -> R.string.unit_gal
    "kit" -> R.string.unit_kit
    "set" -> R.string.unit_set
    "sheet" -> R.string.unit_sheet
    "bucket" -> R.string.unit_bucket
    "bag" -> R.string.unit_bag
    "roll" -> R.string.unit_roll
    "lf", "ft" -> R.string.unit_lf
    "sqft", "sf" -> R.string.unit_sqft
    "ea" -> R.string.unit_ea
    "hrs", "hr" -> R.string.unit_hrs
    else -> null
}

fun localizedUnit(context: Context, unit: String): String =
    unitLabelRes(unit)?.let { context.getString(it) } ?: unit

fun defaultScopeExclusions(context: Context): List<String> = listOf(
    context.getString(R.string.exclusion_default_1),
    context.getString(R.string.exclusion_default_2),
    context.getString(R.string.exclusion_default_3),
    context.getString(R.string.exclusion_default_4),
    context.getString(R.string.exclusion_default_5),
    context.getString(R.string.exclusion_default_6)
)

@StringRes
fun skuNameRes(skuCode: String): Int? = when (skuCode.uppercase()) {
    "PNT-WALL-EGG" -> R.string.sku_name_pnt_wall_egg
    "PNT-CEIL-FLT" -> R.string.sku_name_pnt_ceil_flt
    "PNT-TRIM-SGL" -> R.string.sku_name_pnt_trim_sgl
    "PRM-STAIN-GAL" -> R.string.sku_name_prm_stain_gal
    "PRP-MASK-KIT" -> R.string.sku_name_prp_mask_kit
    "PRP-ROLLER-SET" -> R.string.sku_name_prp_roller_set
    "DRY-SHT-12" -> R.string.sku_name_dry_sht_12
    "DRY-MUD-45G" -> R.string.sku_name_dry_mud_45g
    "DRY-HOTMUD-45" -> R.string.sku_name_dry_hotmud_45
    "DRY-TAPE-MESH" -> R.string.sku_name_dry_tape_mesh
    "DRY-SAND-PVA" -> R.string.sku_name_dry_sand_pva
    "TRM-BASE-MDF4" -> R.string.sku_name_trm_base_mdf4
    "TRM-SHOE-QR" -> R.string.sku_name_trm_shoe_qr
    "TRM-CAULK-FAST" -> R.string.sku_name_trm_caulk_fast
    "FLR-LVP-20MIL" -> R.string.sku_name_flr_lvp_20mil
    "FLR-UNDER-VPR" -> R.string.sku_name_flr_under_vpr
    "HND-DISPOSAL" -> R.string.sku_name_hnd_disposal
    "HND-HDWR-MISC" -> R.string.sku_name_hnd_hdwr_misc
    else -> null
}

@StringRes
fun skuCoverageRes(skuCode: String): Int? = when (skuCode.uppercase()) {
    "PNT-WALL-EGG" -> R.string.sku_cov_pnt_wall_egg
    "PNT-CEIL-FLT" -> R.string.sku_cov_pnt_ceil_flt
    "PNT-TRIM-SGL" -> R.string.sku_cov_pnt_trim_sgl
    "PRM-STAIN-GAL" -> R.string.sku_cov_prm_stain_gal
    "PRP-MASK-KIT" -> R.string.sku_cov_prp_mask_kit
    "PRP-ROLLER-SET" -> R.string.sku_cov_prp_roller_set
    "DRY-SHT-12" -> R.string.sku_cov_dry_sht_12
    "DRY-MUD-45G" -> R.string.sku_cov_dry_mud_45g
    "DRY-HOTMUD-45" -> R.string.sku_cov_dry_hotmud_45
    "DRY-TAPE-MESH" -> R.string.sku_cov_dry_tape_mesh
    "DRY-SAND-PVA" -> R.string.sku_cov_dry_sand_pva
    "TRM-BASE-MDF4" -> R.string.sku_cov_trm_base_mdf4
    "TRM-SHOE-QR" -> R.string.sku_cov_trm_shoe_qr
    "TRM-CAULK-FAST" -> R.string.sku_cov_trm_caulk_fast
    "FLR-LVP-20MIL" -> R.string.sku_cov_flr_lvp_20mil
    "FLR-UNDER-VPR" -> R.string.sku_cov_flr_under_vpr
    "HND-DISPOSAL" -> R.string.sku_cov_hnd_disposal
    "HND-HDWR-MISC" -> R.string.sku_cov_hnd_hdwr_misc
    else -> null
}

fun PriceBookItemEntity.localizedName(context: Context): String =
    skuNameRes(skuCode)?.let { context.getString(it) } ?: name

fun PriceBookItemEntity.localizedCoverage(context: Context): String =
    skuCoverageRes(skuCode)?.let { context.getString(it) }
        ?: coverageInfo.ifBlank { context.getString(R.string.sku_custom_coverage) }

fun PriceBookItemEntity.localizedSupplier(context: Context): String =
    when {
        isCustomOverride -> context.getString(R.string.sku_custom_supplier)
        supplierReference.isNotBlank() -> supplierReference
        else -> context.getString(R.string.sku_default_supplier)
    }

fun UsageQuotaSnapshot.localizedResetCountdown(context: Context): String {
    val (hours, mins) = resetCountdownHoursMinutes()
    return context.getString(R.string.countdown_hm_format, hours, mins)
}

@StringRes
fun AppEventType.labelRes(): Int = when (this) {
    AppEventType.APP_OPEN -> R.string.event_app_open
    AppEventType.SCREEN_VIEW -> R.string.event_screen_view
    AppEventType.WALKTHROUGH_CAPTURED -> R.string.event_walkthrough_captured
    AppEventType.AR_MEASURED -> R.string.event_ar_measured
    AppEventType.SCOPE_ADVISOR_USED -> R.string.event_advisor_used
    AppEventType.FINISH_PREVIEW_GENERATED -> R.string.event_preview_generated
    AppEventType.QUOTE_GENERATED_AI -> R.string.event_quote_ai
    AppEventType.QUOTE_GENERATED_OFFLINE -> R.string.event_quote_offline
    AppEventType.QUOTE_EXPORTED_PDF -> R.string.event_quote_pdf
    AppEventType.QUOTE_SENT_SMS -> R.string.event_quote_sms
    AppEventType.QUOTE_COPIED -> R.string.event_quote_copied
    AppEventType.QUOTE_APPROVED -> R.string.event_quote_approved
    AppEventType.QUOTA_THRESHOLD_HIT -> R.string.event_quota_hit
    AppEventType.PRICE_BOOK_UPDATED -> R.string.event_price_book_updated
    AppEventType.PROFILE_SAVED -> R.string.event_profile_saved
    AppEventType.UPDATE_CHECKED -> R.string.event_update_checked
    AppEventType.AUTO_SUGGESTIONS_TOGGLED -> R.string.event_auto_suggestions
    AppEventType.ERROR_OCCURRED -> R.string.event_error
    AppEventType.PROMPT_SHOWN,
    AppEventType.PROMPT_ACCEPTED,
    AppEventType.PROMPT_DISMISSED,
    AppEventType.PROMPT_NEVER_ASK -> R.string.event_prompt
    AppEventType.DONATION_OPENED,
    AppEventType.DONATION_COMPLETED,
    AppEventType.DONATION_BANNER_DISMISSED -> R.string.event_support
    AppEventType.MILESTONE_REACHED -> R.string.event_milestone
}
