package com.example.ui.screens

import android.app.Activity
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.border
import com.example.donation.findActivity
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SignalWifiOff
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ai.UsageQuotaSnapshot
import com.example.data.ContractorProfileEntity
import com.example.data.PriceBookItemEntity
import com.example.data.TradeTemplateType
import com.example.engagement.InAppSuggestionType
import com.example.ui.ScopeCraftViewModel
import com.example.ui.components.AppStoreActions
import com.example.ui.components.SettingsSupportDevelopmentCard
import com.example.ui.labelRes
import com.example.ui.localizedCoverage
import com.example.ui.localizedName
import com.example.ui.localizedResetCountdown
import com.example.ui.localizedSupplier
import com.example.ui.localizedUnit
import com.example.ui.shortLabelRes
import java.util.Locale

@Composable
fun PriceBookSettingsScreen(
    profile: ContractorProfileEntity,
    quota: UsageQuotaSnapshot,
    priceBook: List<PriceBookItemEntity>,
    viewModel: ScopeCraftViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val suggestionState by viewModel.suggestionState.collectAsStateWithLifecycle()
    var companyName by remember(profile.companyName) { mutableStateOf(profile.companyName) }
    var contractorName by remember(profile.contractorName) { mutableStateOf(profile.contractorName) }
    var phone by remember(profile.phone) { mutableStateOf(profile.phone) }
    var license by remember(profile.licenseNumber) { mutableStateOf(profile.licenseNumber) }
    var laborRateText by remember(profile.hourlyLaborRate) {
        mutableStateOf(String.format(Locale.US, "%.0f", profile.hourlyLaborRate))
    }
    var markupText by remember(profile.materialMarkupPercent) {
        mutableStateOf(String.format(Locale.US, "%.0f", profile.materialMarkupPercent))
    }
    var taxText by remember(profile.taxRatePercent) {
        mutableStateOf(String.format(Locale.US, "%.2f", profile.taxRatePercent))
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedTradeFilter by remember { mutableStateOf<String?>(null) }
    var editingSku by remember { mutableStateOf<PriceBookItemEntity?>(null) }

    val filteredPriceBook = remember(priceBook, searchQuery, selectedTradeFilter) {
        priceBook.filter { item ->
            val matchesTrade = selectedTradeFilter == null || item.tradeCategory == selectedTradeFilter
            val q = searchQuery.trim().lowercase()
            val localizedItemName = item.localizedName(context).lowercase()
            val localizedSupplierName = item.localizedSupplier(context).lowercase()
            val matchesQuery = q.isEmpty() ||
                localizedItemName.contains(q) ||
                item.name.lowercase().contains(q) ||
                item.skuCode.lowercase().contains(q) ||
                localizedSupplierName.contains(q) ||
                item.supplierReference.lowercase().contains(q)
            matchesTrade && matchesQuery
        }
    }

    if (editingSku != null) {
        EditPriceBookSkuDialog(
            item = editingSku!!,
            onSave = { newPrice ->
                viewModel.updatePriceBookSkuPrice(editingSku!!, newPrice)
                editingSku = null
            },
            onReset = {
                viewModel.resetPriceBookSku(editingSku!!.skuCode)
                editingSku = null
            },
            onDismiss = { editingSku = null }
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Basement / Zero-Signal Dead Zone Fallback Tester
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (profile.simulateOfflineDeadZone) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (profile.simulateOfflineDeadZone) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            },
                            RoundedCornerShape(18.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.SignalWifiOff,
                                contentDescription = null,
                                tint = if (profile.simulateOfflineDeadZone) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.title_offline_mode),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = stringResource(R.string.subtitle_offline_mode),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = profile.simulateOfflineDeadZone,
                            onCheckedChange = { viewModel.toggleSimulateOfflineDeadZone() },
                            modifier = Modifier.testTag("dead_zone_simulator_switch")
                        )
                    }
                }
            }

            // 2. AI Quota Guardrails, Eco Lite Mode, Value Receipt & Optional BYOK
            item {
                var byokInput by remember(quota.byokApiKey) { mutableStateOf(quota.byokApiKey) }
                var expandByok by remember { mutableStateOf(quota.hasByokKey) }

                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WorkspacePremium,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp)
                                )
                                Column {
                                    Text(
                                        text = when {
                                            quota.isProActive -> stringResource(R.string.title_pro_active)
                                            quota.hasByokKey -> stringResource(R.string.title_byok_active)
                                            else -> stringResource(
                                                R.string.title_free_quota_format,
                                                quota.totalCloudUsed,
                                                quota.effectiveDailyLimit
                                            )
                                        },
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.subtitle_quota_reset_format,
                                            quota.localizedResetCountdown(context),
                                            quota.offlineBuiltCount
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Button(
                                onClick = { viewModel.openProUpgradeDialog() },
                                modifier = Modifier.testTag("toggle_pro_plan_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Text(stringResource(if (quota.isProActive) R.string.btn_pro else R.string.btn_plans))
                            }
                        }

                        if (!quota.isProActive && !quota.hasByokKey) {
                            LinearProgressIndicator(
                                progress = {
                                    (quota.totalCloudUsed.toFloat() / quota.effectiveDailyLimit.coerceAtLeast(1)).coerceIn(0f, 1f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp),
                                color = if (quota.isNearSoftLimit || quota.isExhausted) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.secondary
                                }
                            )
                        }

                        // Eco Lite Mode Switch (Tier 2: gemini-3.5-flash-lite)
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Bolt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary
                                    )
                                    Column {
                                        Text(
                                            text = stringResource(R.string.title_eco_lite_ai),
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = stringResource(R.string.subtitle_eco_lite_format, quota.fallbackCascadeCount),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = quota.ecoLiteMode,
                                    onCheckedChange = { viewModel.toggleEcoLiteMode(it) },
                                    modifier = Modifier.testTag("eco_lite_mode_switch")
                                )
                            }
                        }

                        // Self-Serve Grace Credits & +25 Credit Pack Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.claimGraceCredits() },
                                enabled = !quota.graceClaimed,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_claim_grace_button")
                            ) {
                                Text(
                                    stringResource(if (quota.graceClaimed) R.string.btn_claimed else R.string.btn_plus_grace),
                                    maxLines = 1
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    val activity = context.findActivity()
                                    if (activity != null) {
                                        viewModel.launchCreditPackPurchase(activity)
                                    } else {
                                        viewModel.openProUpgradeDialog()
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_buy_pack_button")
                            ) {
                                Text(stringResource(R.string.btn_plus_pack), maxLines = 1)
                            }
                        }

                        // Optional Advanced BYOK (Bring Your Own Key)
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Key,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = if (quota.hasByokKey) {
                                                stringResource(R.string.title_byok_masked_format, quota.maskedByokKey())
                                            } else {
                                                stringResource(R.string.title_own_api_key)
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { expandByok = !expandByok },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("toggle_byok_section_button")
                                    ) {
                                        Text(stringResource(if (expandByok) R.string.btn_hide else R.string.btn_set_key))
                                    }
                                }

                                if (expandByok) {
                                    Text(
                                        text = stringResource(R.string.hint_byok_local_only),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedTextField(
                                        value = byokInput,
                                        onValueChange = { byokInput = it },
                                        label = { Text(stringResource(R.string.label_gemini_api_key)) },
                                        placeholder = { Text(stringResource(R.string.placeholder_paste_key)) },
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("byok_api_key_input")
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { viewModel.saveByokApiKey(byokInput) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("save_byok_key_button")
                                        ) {
                                            Text(stringResource(R.string.btn_save_key))
                                        }
                                        if (quota.hasByokKey) {
                                            OutlinedButton(
                                                onClick = {
                                                    byokInput = ""
                                                    viewModel.saveByokApiKey("")
                                                },
                                                modifier = Modifier.testTag("clear_byok_key_button")
                                            ) {
                                                Text(stringResource(R.string.btn_clear))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Contractor Business Profile & Default Pricing Rates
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
                        Text(
                            text = stringResource(R.string.section_profile_rates),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )

                        OutlinedTextField(
                            value = companyName,
                            onValueChange = { companyName = it },
                            label = { Text(stringResource(R.string.label_company_name)) },
                            placeholder = { Text(stringResource(R.string.placeholder_company_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = contractorName,
                                onValueChange = { contractorName = it },
                                label = { Text(stringResource(R.string.label_name)) },
                                placeholder = { Text(stringResource(R.string.placeholder_contractor_name)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = phone,
                                onValueChange = { phone = it },
                                label = { Text(stringResource(R.string.label_phone)) },
                                placeholder = { Text(stringResource(R.string.placeholder_phone)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        OutlinedTextField(
                            value = license,
                            onValueChange = { license = it },
                            label = { Text(stringResource(R.string.label_license)) },
                            placeholder = { Text(stringResource(R.string.placeholder_license)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = laborRateText,
                                onValueChange = { laborRateText = it },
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
                                val labor = laborRateText.toDoubleOrNull() ?: profile.hourlyLaborRate
                                val markup = markupText.toDoubleOrNull() ?: profile.materialMarkupPercent
                                val tax = taxText.toDoubleOrNull() ?: profile.taxRatePercent
                                viewModel.saveContractorProfile(
                                    companyName = companyName,
                                    contractorName = contractorName,
                                    phone = phone,
                                    licenseNumber = license,
                                    hourlyLaborRate = labor.coerceIn(20.0, 350.0),
                                    materialMarkupPercent = markup.coerceIn(0.0, 100.0),
                                    taxRatePercent = tax.coerceIn(0.0, 20.0)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("save_contractor_profile_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.btn_save), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 3b. App Updates, Feedback, Auto-Suggestions Control & Activity Log
            item {
                val recentEvents by viewModel.recentAppEvents.collectAsStateWithLifecycle()
                val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
                var showEventLog by remember { mutableStateOf(false) }
                val cooldownDays = remember(suggestionState) { viewModel.remainingSuggestionCooldownDays() }
                val statusLabel = when {
                    !suggestionState.autoSuggestionsEnabled -> stringResource(R.string.suggestion_status_off)
                    cooldownDays > 0 -> stringResource(R.string.suggestion_status_cooldown_format, cooldownDays)
                    else -> stringResource(R.string.suggestion_status_ready)
                }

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
                        Text(
                            text = stringResource(R.string.section_app_feedback),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.onAutoPromptAccepted(InAppSuggestionType.RATE)
                                    AppStoreActions.openPlayStore(context)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_rate_app_button")
                            ) {
                                Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.btn_rate_app), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.onAutoPromptAccepted(InAppSuggestionType.SHARE)
                                    AppStoreActions.shareApp(context)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_share_app_button")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.btn_share_app), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                viewModel.checkForAppUpdate(
                                    manual = true,
                                    onOpenPlayStore = { AppStoreActions.openPlayStore(context) }
                                )
                            },
                            enabled = !isCheckingUpdate,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_check_update_button")
                        ) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.btn_check_update), maxLines = 1)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.label_auto_suggestions),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.label_auto_suggestions_hint),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = suggestionState.autoSuggestionsEnabled,
                                onCheckedChange = { viewModel.setAutoSuggestionsEnabled(it) },
                                modifier = Modifier.testTag("toggle_auto_suggestions_switch")
                            )
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${stringResource(R.string.label_activity_log)} • $statusLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.activity_stats_format,
                                                suggestionState.sessionCount,
                                                suggestionState.successfulQuoteCount,
                                                recentEvents.size
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { showEventLog = !showEventLog },
                                        modifier = Modifier.testTag("toggle_activity_log_button")
                                    ) {
                                        Icon(
                                            imageVector = if (showEventLog) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = stringResource(R.string.cd_expand),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (showEventLog && recentEvents.isNotEmpty()) {
                                    recentEvents.takeLast(6).asReversed().forEach { ev ->
                                        val eventTitle = stringResource(ev.type.labelRes())
                                        val suffix = if (ev.detail.isNotBlank()) " (${ev.detail})" else ""
                                        Text(
                                            text = "• $eventTitle$suffix",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Local SQLite Pro Price Book (Layer 3 Offline Catalog + Custom Overrides)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.section_price_book_count_format, filteredPriceBook.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(stringResource(R.string.placeholder_search_sku)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedTradeFilter == null,
                            onClick = { selectedTradeFilter = null },
                            label = { Text(stringResource(R.string.chip_all)) }
                        )
                        TradeTemplateType.entries.forEach { trade ->
                            FilterChip(
                                selected = selectedTradeFilter == trade.name,
                                onClick = { selectedTradeFilter = trade.name },
                                label = { Text(stringResource(trade.shortLabelRes())) }
                            )
                        }
                    }
                }
            }

            items(filteredPriceBook, key = { it.skuCode }) { sku ->
                Card(
                    onClick = { editingSku = sku },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = sku.skuCode,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    if (sku.isCustomOverride) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.tertiaryContainer,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.BookmarkAdded,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.tertiary,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = stringResource(R.string.badge_my_price),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = sku.localizedName(context),
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${sku.localizedCoverage(context)} • ${sku.localizedSupplier(context)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(R.string.cd_edit_sku_price),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.price_budget_format, sku.budgetPrice),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(
                                    R.string.price_standard_format,
                                    sku.standardPrice,
                                    localizedUnit(context, sku.unit)
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.price_pro_format, sku.proPrice),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Permanent Support Development Section (Non-Intrusive Indie Craft Access)
            item {
                SettingsSupportDevelopmentCard(
                    isActiveSupporter = suggestionState.isActiveSupporter,
                    onSupportClick = { viewModel.openDonationDialog("settings_static") }
                )
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun EditPriceBookSkuDialog(
    item: PriceBookItemEntity,
    onSave: (Double) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var priceText by remember { mutableStateOf(String.format(Locale.US, "%.2f", item.standardPrice)) }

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
                        text = stringResource(R.string.dialog_edit_price),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close))
                    }
                }

                Text(item.localizedName(context), style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "${item.skuCode} • ${localizedUnit(context, item.unit)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )

                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it },
                    label = { Text(stringResource(R.string.label_standard_price_usd)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (item.isCustomOverride) {
                        OutlinedButton(
                            onClick = onReset,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.btn_reset))
                        }
                    }
                    Button(
                        onClick = {
                            priceText.toDoubleOrNull()?.let { onSave(it.coerceAtLeast(0.5)) }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(stringResource(R.string.btn_save), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
