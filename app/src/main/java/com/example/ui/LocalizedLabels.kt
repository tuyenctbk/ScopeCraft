package com.example.ui

import android.content.Context
import androidx.annotation.StringRes
import com.example.R
import com.example.data.CaptureTier
import com.example.data.DimensionSource
import com.example.data.MaterialQualityTier
import com.example.data.QuoteStatus
import com.example.data.RoomPreset
import com.example.data.TradeTemplateType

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
