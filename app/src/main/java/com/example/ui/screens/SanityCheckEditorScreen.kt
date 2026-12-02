package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.DEFAULT_ROOM_PRESETS
import com.example.data.DimensionSource
import com.example.data.MaterialQualityTier
import com.example.data.PriceBookItemEntity
import com.example.data.QuoteEntity
import com.example.data.QuoteLineItem
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.AppScreen
import com.example.ui.ScopeCraftViewModel
import com.example.ui.components.ScopeAdvisorCard
import com.example.ui.defaultScopeExclusions
import com.example.ui.labelRes
import com.example.ui.lineItemCategoryLabelRes
import com.example.ui.localizedCoverage
import com.example.ui.localizedName
import com.example.ui.localizedUnit
import com.example.ui.subtitleRes
import java.util.Locale

@Composable
fun SanityCheckEditorScreen(
    quote: QuoteEntity?,
    priceBook: List<PriceBookItemEntity>,
    viewModel: ScopeCraftViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    if (quote == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = stringResource(R.string.empty_draft_title),
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = stringResource(R.string.empty_draft_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { viewModel.navigateTo(AppScreen.CAPTURE_HUB) },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(stringResource(R.string.btn_open_capture))
                }
            }
        }
        return
    }

    var editingLineItem by remember { mutableStateOf<QuoteLineItem?>(null) }
    var showAddItemDialog by remember { mutableStateOf(false) }
    var showEditRatesDialog by remember { mutableStateOf(false) }
    var customExclusionInput by remember { mutableStateOf("") }
    val advisorState by viewModel.advisorState.collectAsStateWithLifecycle()
    val quota by viewModel.quotaState.collectAsStateWithLifecycle()
    val profile by viewModel.contractorProfile.collectAsStateWithLifecycle()

    val lineItems = remember(quote.lineItemsJson) { quote.parseLineItems() }
    val activeExclusions = remember(quote.exclusionsJson) { quote.parseExclusions() }
    val dimSource = remember(quote.dimensionSource) {
        runCatching { DimensionSource.valueOf(quote.dimensionSource) }.getOrDefault(DimensionSource.AI_VISUAL_EST)
    }
    val currentTier = remember(quote.materialTier) {
        runCatching { MaterialQualityTier.valueOf(quote.materialTier) }.getOrDefault(MaterialQualityTier.STANDARD)
    }

    val animatedGrandTotal by animateFloatAsState(
        targetValue = quote.grandTotal.toFloat(),
        animationSpec = tween(durationMillis = 360),
        label = "rolling_grand_total"
    )

    if (editingLineItem != null) {
        EditLineItemDialog(
            item = editingLineItem!!,
            onSave = { name, qty, price, saveToBook ->
                viewModel.updateLineItemPriceAndQuantity(
                    itemId = editingLineItem!!.id,
                    newName = name,
                    newQuantity = qty,
                    newUnitPrice = price,
                    saveToMyPriceBook = saveToBook
                )
                editingLineItem = null
            },
            onDismiss = { editingLineItem = null }
        )
    }

    if (showAddItemDialog) {
        AddCatalogOrCustomItemDialog(
            priceBook = priceBook,
            activeTradeType = quote.tradeType,
            materialTier = currentTier,
            hourlyLaborRate = quote.hourlyLaborRate,
            onAddItem = { name, cat, sku, qty, unit, price, notes ->
                viewModel.addCatalogOrCustomLineItem(name, cat, sku, qty, unit, price, notes)
                showAddItemDialog = false
            },
            onDismiss = { showAddItemDialog = false }
        )
    }

    if (showEditRatesDialog) {
        EditQuoteRatesDialog(
            laborRate = quote.hourlyLaborRate,
            markupPercent = quote.materialMarkupPercent,
            taxPercent = quote.taxRatePercent,
            onSave = { labor, markup, tax ->
                viewModel.updateActiveQuoteRates(labor, markup, tax)
                showEditRatesDialog = false
            },
            onDismiss = { showEditRatesDialog = false }
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            // Sticky Live Financial Total Banner
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = quote.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showEditRatesDialog = true }
                                .padding(top = 2.dp, bottom = 2.dp, end = 4.dp)
                                .testTag("edit_quote_rates_trigger")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = stringResource(R.string.section_profile_rates),
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = stringResource(
                                    R.string.draft_financial_summary_format,
                                    quote.materialMarkupPercent,
                                    quote.materialsWithMarkup,
                                    quote.totalLaborHours,
                                    quote.laborSubtotal,
                                    quote.taxAmount
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = stringResource(R.string.label_total),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = String.format(Locale.US, "$%,.2f", animatedGrandTotal),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("live_grand_total_text")
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Provenance / Fallback Banner + Inspection Summary
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = quote.fallbackBannerNote.ifBlank { stringResource(R.string.draft_summary_fallback) },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = quote.aiInspectionSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 1b. AI Scope Advisor (3-tier fallback + sliding 6-turn context window)
                item {
                    ScopeAdvisorCard(
                        advisorState = advisorState,
                        quota = quota,
                        isOffline = profile.simulateOfflineDeadZone,
                        onRunQuickAction = { action -> viewModel.runScopeAdvisorAction(action) },
                        onSendQuestion = { q -> viewModel.askScopeAdvisor(q) },
                        onClearHistory = { viewModel.clearScopeAdvisorHistory() },
                        onOpenPlans = { viewModel.openProUpgradeDialog() }
                    )
                }

                // 2. Live Room Dimension Bar (Presets + Steppers auto-recalculate materials & labor!)
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.label_room_dimensions),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Surface(
                                    color = if (dimSource.isEstimated) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (dimSource.isEstimated) {
                                            Icon(
                                                imageVector = Icons.Default.WarningAmber,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                        Text(
                                            text = stringResource(dimSource.labelRes()),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DEFAULT_ROOM_PRESETS.forEach { preset ->
                                    val selected = quote.lengthFt == preset.lengthFt &&
                                        quote.widthFt == preset.widthFt &&
                                        quote.ceilingHeightFt == preset.ceilingFt
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.updateActiveQuoteDimensions(
                                                preset.lengthFt,
                                                preset.widthFt,
                                                preset.ceilingFt,
                                                DimensionSource.ROOM_PRESET
                                            )
                                        },
                                        label = { Text(preset.labelRes()?.let { stringResource(it) } ?: preset.label) }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CompactDimensionStepper(
                                    label = stringResource(R.string.dim_length),
                                    valueFt = quote.lengthFt,
                                    onStep = { delta ->
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.updateActiveQuoteDimensions(
                                            quote.lengthFt + delta,
                                            quote.widthFt,
                                            quote.ceilingHeightFt,
                                            DimensionSource.MANUAL_STEPPER
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                CompactDimensionStepper(
                                    label = stringResource(R.string.dim_width),
                                    valueFt = quote.widthFt,
                                    onStep = { delta ->
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.updateActiveQuoteDimensions(
                                            quote.lengthFt,
                                            quote.widthFt + delta,
                                            quote.ceilingHeightFt,
                                            DimensionSource.MANUAL_STEPPER
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                CompactDimensionStepper(
                                    label = stringResource(R.string.dim_ceiling),
                                    valueFt = quote.ceilingHeightFt,
                                    onStep = { delta ->
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.updateActiveQuoteDimensions(
                                            quote.lengthFt,
                                            quote.widthFt,
                                            quote.ceilingHeightFt + delta,
                                            DimensionSource.MANUAL_STEPPER
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Text(
                                text = stringResource(
                                    R.string.dim_editor_summary_format,
                                    quote.netPaintableWallSqFt,
                                    quote.ceilingSqFt,
                                    quote.perimeterLinearFt
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 3. Layer 3: 1-Tap Material Quality Tier Switcher
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.label_material_tier),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MaterialQualityTier.entries.forEach { tier ->
                                    val selected = currentTier == tier
                                    val pillBg by animateColorAsState(
                                        targetValue = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        },
                                        animationSpec = tween(200),
                                        label = "tier_bg_${tier.name}"
                                    )
                                    val pillFg by animateColorAsState(
                                        targetValue = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        animationSpec = tween(200),
                                        label = "tier_fg_${tier.name}"
                                    )
                                    Surface(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.updateActiveQuoteMaterialTier(tier)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = pillBg,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .border(
                                                1.dp,
                                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                                RoundedCornerShape(12.dp)
                                            )
                                            .testTag("tier_button_${tier.name.lowercase()}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = stringResource(tier.labelRes()),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = pillFg
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = stringResource(currentTier.subtitleRes()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 4. Materials & Labor Line Items Header
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.section_line_items_format, lineItems.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        TextButton(
                            onClick = { showAddItemDialog = true },
                            modifier = Modifier.testTag("add_line_item_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.btn_add_item))
                        }
                    }
                }

                items(lineItems, key = { it.id }) { item ->
                    LineItemEditorCard(
                        item = item,
                        onDecrement = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.stepLineItemQuantity(item.id, -1.0)
                        },
                        onIncrement = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.stepLineItemQuantity(item.id, 1.0)
                        },
                        onEditClick = { editingLineItem = item },
                        onDeleteClick = { viewModel.deleteLineItem(item.id) },
                        modifier = Modifier.animateItem()
                    )
                }

                // 5. Scope Creep Protection (Assumptions & Exclusions)
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                                Text(
                                    text = stringResource(R.string.label_scope_exclusions),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }

                            val allExclusionCandidates = (defaultScopeExclusions(context) + activeExclusions).distinct()
                            allExclusionCandidates.forEach { clause ->
                                val isChecked = clause in activeExclusions
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.toggleActiveQuoteExclusion(clause)
                                        }
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isChecked) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                        contentDescription = stringResource(
                                            if (isChecked) R.string.cd_selected_exclusion else R.string.cd_unselected_exclusion
                                        ),
                                        tint = if (isChecked) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        text = clause,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isChecked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = customExclusionInput,
                                    onValueChange = { customExclusionInput = it },
                                    placeholder = { Text(stringResource(R.string.placeholder_add_exclusion)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        if (customExclusionInput.isNotBlank()) {
                                            viewModel.addCustomExclusionToActiveQuote(customExclusionInput)
                                            customExclusionInput = ""
                                        }
                                    },
                                    modifier = Modifier.height(52.dp)
                                ) {
                                    Text(stringResource(R.string.btn_add))
                                }
                            }
                        }
                    }
                }

                // 6. Proceed to Send & Close CTA
                item {
                    Button(
                        onClick = { viewModel.navigateTo(AppScreen.SEND_AND_CLOSE) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("proceed_to_send_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.btn_preview_send),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                    }
                }

                item { Spacer(modifier = Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
private fun LineItemEditorCard(
    item: QuoteLineItem,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isLabor = item.category == "LABOR"
    val unitDisplay = localizedUnit(context, item.unit)
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (isLabor) {
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                },
                shape = RoundedCornerShape(16.dp)
            )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Surface(
                        color = if (isLabor) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isLabor) Icons.Default.Build else Icons.Default.Inventory2,
                            contentDescription = stringResource(lineItemCategoryLabelRes(item.category)),
                            tint = if (isLabor) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(16.dp)
                        )
                    }
                    Column {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (item.notes.isNotBlank()) {
                            Text(
                                text = item.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (item.isCustomPriceSaved) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(top = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.BookmarkAdded,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = stringResource(R.string.badge_saved_price),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }
                    }
                }
                Text(
                    text = String.format(Locale.US, "$%,.2f", item.lineTotal),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Big Thumb-Friendly - / + Stepper
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        onClick = onDecrement,
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.cd_decrease_qty))
                        }
                    }

                    Text(
                        text = String.format(Locale.US, "%.1f %s", item.quantity, unitDisplay),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )

                    Surface(
                        onClick = onIncrement,
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_increase_qty))
                        }
                    }
                }

                // Unit Rate & Tap-to-Edit Price Book Override
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onEditClick) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(String.format(Locale.US, "$%.2f/%s", item.unitPrice, unitDisplay))
                    }
                    IconButton(onClick = onDeleteClick, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_remove_item),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditLineItemDialog(
    item: QuoteLineItem,
    onSave: (String, Double, Double, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(item.name) }
    var qtyText by remember { mutableStateOf(String.format(Locale.US, "%.1f", item.quantity)) }
    var priceText by remember { mutableStateOf(String.format(Locale.US, "%.2f", item.unitPrice)) }
    var saveToMyBook by remember { mutableStateOf(item.category == "MATERIAL") }
    val unitDisplay = localizedUnit(context, item.unit)

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.dialog_edit_item), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close))
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.label_description)) },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it },
                        label = { Text(stringResource(R.string.label_qty_unit_format, unitDisplay)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text(stringResource(R.string.label_rate_usd)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (item.category == "MATERIAL") {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.label_save_to_price_book),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = saveToMyBook,
                                onCheckedChange = { saveToMyBook = it }
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        val qty = qtyText.toDoubleOrNull() ?: item.quantity
                        val price = priceText.toDoubleOrNull() ?: item.unitPrice
                        onSave(name, qty, price, saveToMyBook)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(stringResource(R.string.btn_save), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun AddCatalogOrCustomItemDialog(
    priceBook: List<PriceBookItemEntity>,
    activeTradeType: String,
    materialTier: MaterialQualityTier,
    hourlyLaborRate: Double,
    onAddItem: (String, String, String, Double, String, Double, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var skuQuery by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }
    var customPrice by remember { mutableStateOf("") }
    var customQty by remember { mutableStateOf("1.0") }
    var isLabor by remember { mutableStateOf(false) }
    val customItemNote = stringResource(R.string.note_custom_item)

    val matchingSkus = remember(priceBook, activeTradeType, skuQuery) {
        val q = skuQuery.trim().lowercase()
        priceBook
            .filter { sku ->
                val locName = sku.localizedName(context)
                q.isEmpty() ||
                    locName.lowercase().contains(q) ||
                    sku.name.lowercase().contains(q) ||
                    sku.skuCode.lowercase().contains(q) ||
                    sku.tradeCategory.lowercase().contains(q)
            }
            .sortedByDescending { it.tradeCategory == activeTradeType }
            .take(if (q.isEmpty()) 8 else 18)
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.btn_add_item),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close))
                    }
                }

                Text(
                    text = stringResource(R.string.section_price_book),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )

                OutlinedTextField(
                    value = skuQuery,
                    onValueChange = { skuQuery = it },
                    placeholder = { Text(stringResource(R.string.placeholder_search_sku)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    matchingSkus.forEach { sku ->
                        val tierPrice = sku.priceForTier(materialTier)
                        val skuDisplayName = sku.localizedName(context)
                        val skuDisplayCoverage = sku.localizedCoverage(context)
                        Surface(
                            onClick = {
                                onAddItem(
                                    skuDisplayName,
                                    "MATERIAL",
                                    sku.skuCode,
                                    1.0,
                                    sku.unit,
                                    tierPrice,
                                    skuDisplayCoverage
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = skuDisplayName,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = String.format(Locale.US, "+ $%.2f", tierPrice),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    text = stringResource(R.string.section_custom),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isLabor,
                        onClick = { isLabor = false },
                        label = { Text(stringResource(R.string.chip_material)) }
                    )
                    FilterChip(
                        selected = isLabor,
                        onClick = {
                            isLabor = true
                            customPrice = String.format(Locale.US, "%.2f", hourlyLaborRate)
                        },
                        label = { Text(stringResource(R.string.chip_labor)) }
                    )
                }

                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    label = { Text(stringResource(R.string.label_description)) },
                    placeholder = { Text(stringResource(R.string.placeholder_custom_item)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = customQty,
                        onValueChange = { customQty = it },
                        label = { Text(stringResource(if (isLabor) R.string.label_hours else R.string.label_qty)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = customPrice,
                        onValueChange = { customPrice = it },
                        label = { Text(stringResource(R.string.label_rate_usd)) },
                        placeholder = { Text("0.00") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = {
                        if (customName.isNotBlank()) {
                            onAddItem(
                                customName.trim(),
                                if (isLabor) "LABOR" else "MATERIAL",
                                if (isLabor) "LAB-CUST" else "MAT-CUST",
                                customQty.toDoubleOrNull() ?: 1.0,
                                if (isLabor) "hrs" else "ea",
                                customPrice.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                                customItemNote
                            )
                        }
                    },
                    enabled = customName.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(stringResource(R.string.btn_add))
                }
            }
        }
    }
}

@Composable
private fun EditQuoteRatesDialog(
    laborRate: Double,
    markupPercent: Double,
    taxPercent: Double,
    onSave: (Double, Double, Double) -> Unit,
    onDismiss: () -> Unit
) {
    var laborText by remember { mutableStateOf(String.format(Locale.US, "%.0f", laborRate)) }
    var markupText by remember { mutableStateOf(String.format(Locale.US, "%.0f", markupPercent)) }
    var taxText by remember { mutableStateOf(String.format(Locale.US, "%.2f", taxPercent)) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.section_profile_rates),
                        style = MaterialTheme.typography.titleLarge
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close))
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = laborText,
                        onValueChange = { laborText = it },
                        label = { Text(stringResource(R.string.label_labor_rate)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = markupText,
                        onValueChange = { markupText = it },
                        label = { Text(stringResource(R.string.label_markup_pct)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = taxText,
                        onValueChange = { taxText = it },
                        label = { Text(stringResource(R.string.label_tax_pct)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = {
                        val nextLabor = (laborText.toDoubleOrNull() ?: laborRate).coerceIn(20.0, 350.0)
                        val nextMarkup = (markupText.toDoubleOrNull() ?: markupPercent).coerceIn(0.0, 100.0)
                        val nextTax = (taxText.toDoubleOrNull() ?: taxPercent).coerceIn(0.0, 20.0)
                        onSave(nextLabor, nextMarkup, nextTax)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(stringResource(R.string.btn_save), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
