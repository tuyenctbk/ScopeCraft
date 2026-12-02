package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ai.FinishPreviewStudio
import com.example.data.ContractorProfileEntity
import com.example.data.MaterialQualityTier
import com.example.data.QuoteEntity
import com.example.data.QuoteStatus
import com.example.domain.QuotePdfExporter
import com.example.engagement.AppEventType
import com.example.ui.AppScreen
import com.example.ui.ScopeCraftViewModel
import com.example.ui.components.FinishPreviewCard
import com.example.ui.components.PostTaskSupportCard
import com.example.ui.labelRes
import com.example.ui.lineItemCategoryLabelRes
import com.example.ui.localizedUnit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SendAndCloseScreen(
    quote: QuoteEntity?,
    profile: ContractorProfileEntity,
    viewModel: ScopeCraftViewModel,
    onShowSnackbar: (String) -> Unit,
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
                Text(stringResource(R.string.empty_quote_title), style = MaterialTheme.typography.headlineMedium)
                Button(onClick = { viewModel.navigateTo(AppScreen.CAPTURE_HUB) }) {
                    Text(stringResource(R.string.btn_open_capture))
                }
            }
        }
        return
    }

    val items = remember(quote.lineItemsJson) { quote.parseLineItems() }
    val exclusions = remember(quote.exclusionsJson) { quote.parseExclusions() }
    val statusEnum = remember(quote.status) {
        runCatching { QuoteStatus.valueOf(quote.status) }.getOrDefault(QuoteStatus.DRAFT)
    }
    val tierEnum = remember(quote.materialTier) {
        runCatching { MaterialQualityTier.valueOf(quote.materialTier) }.getOrDefault(MaterialQualityTier.STANDARD)
    }
    val tierLabel = stringResource(tierEnum.labelRes())
    val dateFormatted = remember(quote.updatedAt) {
        SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(quote.updatedAt))
    }
    var pdfStatusText by remember(quote.id) { mutableStateOf<String?>(null) }
    var completedTaskThisVisit by remember(quote.id) { mutableStateOf(false) }
    var postTaskSupportDismissed by remember(quote.id) { mutableStateOf(false) }
    val previewState by viewModel.finishPreviewState.collectAsStateWithLifecycle()
    val quota by viewModel.quotaState.collectAsStateWithLifecycle()
    val suggestionState by viewModel.suggestionState.collectAsStateWithLifecycle()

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
            // 1. Primary Send & Close Action Cluster
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            val file = QuotePdfExporter.generateAndSharePdf(
                                context = context,
                                quote = quote,
                                profile = profile,
                                onError = { msg ->
                                    viewModel.logEngagementEvent(AppEventType.ERROR_OCCURRED, "pdf_export")
                                    onShowSnackbar(msg)
                                }
                            )
                            if (file != null) {
                                viewModel.markActiveQuoteStatus(QuoteStatus.SENT, showToast = false)
                                viewModel.logEngagementEvent(AppEventType.QUOTE_EXPORTED_PDF, file.name)
                                completedTaskThisVisit = true
                                pdfStatusText = context.getString(R.string.msg_pdf_saved_format, file.name)
                                onShowSnackbar(context.getString(R.string.msg_pdf_ready))
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("export_share_pdf_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.btn_export_pdf),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val smsOpened = QuotePdfExporter.launchSmsIntent(context, quote, profile)
                                viewModel.markActiveQuoteStatus(QuoteStatus.SENT, showToast = false)
                                viewModel.logEngagementEvent(AppEventType.QUOTE_SENT_SMS, "opened=$smsOpened")
                                completedTaskThisVisit = true
                                onShowSnackbar(
                                    context.getString(
                                        if (smsOpened) R.string.msg_opening_sms else R.string.msg_copied_clipboard
                                    )
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("send_sms_quote_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            )
                        ) {
                            Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.btn_send_sms_link), fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val text = QuotePdfExporter.buildSmsSummaryText(quote, profile, context)
                                QuotePdfExporter.copyToClipboard(context, text)
                                viewModel.logEngagementEvent(AppEventType.QUOTE_COPIED, "quoteId=${quote.id}")
                                completedTaskThisVisit = true
                                onShowSnackbar(context.getString(R.string.msg_copied_clipboard))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("copy_proposal_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.btn_copy_quote_summary))
                        }
                    }

                    if (pdfStatusText != null) {
                        Text(
                            text = pdfStatusText!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }

                    // Value Realization Moment: Subtle post-task support card (hidden for Active Supporters)
                    if (completedTaskThisVisit &&
                        !suggestionState.isActiveSupporter &&
                        !suggestionState.donationNeverAsk &&
                        !postTaskSupportDismissed
                    ) {
                        PostTaskSupportCard(
                            onSupportClick = { viewModel.openDonationDialog("post_task") },
                            onDismiss = { postTaskSupportDismissed = true }
                        )
                    }
                }
            }

            // 1b. Before & After Finish Preview Studio (AI Image Tier 1/2 + 0-Credit Spec Card)
            item {
                FinishPreviewCard(
                    previewState = previewState,
                    quota = quota,
                    isOffline = profile.simulateOfflineDeadZone,
                    onGenerateAiPreview = { preset, forceEco ->
                        viewModel.generateFinishPreview(preset, forceEcoLite = forceEco)
                    },
                    onBuildLocalSpecCard = { preset ->
                        viewModel.buildLocalFinishSpecCard(preset)
                    },
                    onShareBitmap = { bmp ->
                        val shared = FinishPreviewStudio.sharePreviewBitmap(context, bmp, quote.title)
                        if (!shared) {
                            onShowSnackbar(context.getString(R.string.err_ai_failed))
                        }
                    },
                    onOpenPlans = { viewModel.openProUpgradeDialog() }
                )
            }

            // 2. Client 1-Tap Approval Status Tracker
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (statusEnum == QuoteStatus.APPROVED) Icons.Default.Verified else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (statusEnum == QuoteStatus.APPROVED) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    stringResource(R.string.label_status),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(stringResource(statusEnum.labelRes()), style = MaterialTheme.typography.titleMedium)
                            }
                        }

                        AnimatedContent(
                            targetState = statusEnum == QuoteStatus.APPROVED,
                            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                            label = "approval_cta_transition"
                        ) { isApproved ->
                            if (!isApproved) {
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.markActiveQuoteStatus(QuoteStatus.APPROVED)
                                        completedTaskThisVisit = true
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.tertiary,
                                        contentColor = MaterialTheme.colorScheme.onTertiary
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("mark_client_approved_button")
                                ) {
                                    Text(stringResource(R.string.btn_approve), fontWeight = FontWeight.Bold)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { viewModel.navigateTo(AppScreen.SANITY_CHECK_EDITOR) },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.btn_revise))
                                }
                            }
                        }
                    }
                }
            }

            // 3. Crisp Paper-Style Client Proposal Preview Card
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(20.dp)
                        )
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Branded Header Strip
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF141923))
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val companyHeader = profile.companyName.trim()
                                    .ifBlank { stringResource(R.string.default_company_name) }
                                Text(
                                    text = companyHeader.uppercase(Locale.getDefault()),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                )
                                Surface(
                                    color = Color(0xFFFF8A00),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "#SC-${1000 + quote.id}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF140C00),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            val contractorSubline = listOf(profile.contractorName, profile.phone, profile.licenseNumber)
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                                .joinToString(" • ")
                            if (contractorSubline.isNotEmpty()) {
                                Text(
                                    text = contractorSubline,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFCBD5E1)
                                )
                            }
                            Text(
                                text = stringResource(R.string.proposal_valid_format, dateFormatted),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .background(Color(0xFFFF8A00))
                        )

                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = quote.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color(0xFF0F172A)
                                )
                                val clientMetaLine = listOf(quote.clientName.trim(), quote.jobAddress.trim())
                                    .filter { it.isNotEmpty() }
                                    .joinToString(" • ")
                                if (clientMetaLine.isNotEmpty()) {
                                    Text(
                                        text = clientMetaLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF475569)
                                    )
                                }
                                Text(
                                    text = stringResource(
                                        R.string.proposal_room_dims_format,
                                        quote.lengthFt,
                                        quote.widthFt,
                                        quote.ceilingHeightFt,
                                        tierLabel
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF0F172A)
                                )
                            }

                            HorizontalDivider(color = Color(0xFFE2E8F0))

                            // Itemized Lines
                            items.forEach { line ->
                                val categoryDisplay = stringResource(lineItemCategoryLabelRes(line.category))
                                val unitDisplay = localizedUnit(context, line.unit)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = line.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF0F172A)
                                        )
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "%s • %.1f %s @ $%.2f",
                                                categoryDisplay,
                                                line.quantity,
                                                unitDisplay,
                                                line.unitPrice
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF64748B)
                                        )
                                    }
                                    Text(
                                        text = String.format(Locale.US, "$%,.2f", line.lineTotal),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF0F172A)
                                    )
                                }
                            }

                            HorizontalDivider(color = Color(0xFFE2E8F0))

                            // Totals Ledger
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                ProposalLedgerRow(
                                    label = stringResource(R.string.proposal_materials_format, quote.materialMarkupPercent.toInt()),
                                    value = String.format(Locale.US, "$%,.2f", quote.materialsWithMarkup)
                                )
                                ProposalLedgerRow(
                                    label = stringResource(R.string.proposal_labor_format, quote.totalLaborHours, quote.hourlyLaborRate),
                                    value = String.format(Locale.US, "$%,.2f", quote.laborSubtotal)
                                )
                                ProposalLedgerRow(
                                    label = stringResource(R.string.proposal_tax_format, quote.taxRatePercent),
                                    value = String.format(Locale.US, "$%,.2f", quote.taxAmount)
                                )
                            }

                            Surface(
                                color = Color(0xFFFFF7ED),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, Color(0xFFFF8A00).copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.label_total),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color(0xFF0F172A)
                                    )
                                    Text(
                                        text = String.format(Locale.US, "$%,.2f", quote.grandTotal),
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = Color(0xFFD97200)
                                    )
                                }
                            }

                            if (exclusions.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = stringResource(R.string.label_scope_exclusions),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF0F172A),
                                        fontWeight = FontWeight.Bold
                                    )
                                    exclusions.forEach { clause ->
                                        Text(
                                            text = "• $clause",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFF475569)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun ProposalLedgerRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF475569)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF0F172A)
        )
    }
}
