package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OfflineBolt
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.UsageQuotaSnapshot
import com.example.billing.BillingConnectionStatus
import com.example.billing.ProBillingState
import com.example.donation.findActivity
import com.example.ui.localizedResetCountdown

@Composable
fun UpgradeToProScreen(
    quota: UsageQuotaSnapshot,
    billingState: ProBillingState,
    totalSavedQuotes: Int,
    onSubscribePro: (Activity?) -> Unit,
    onPurchaseCreditPack: (Activity?) -> Unit,
    onRestorePurchases: () -> Unit,
    onManageSubscription: () -> Unit,
    onClaimGraceCredits: () -> Unit,
    onToggleEcoLite: () -> Unit,
    onContinueOfflineFree: () -> Unit,
    onOpenByokSettings: () -> Unit,
    onBack: () -> Unit,
    hostActivity: Activity? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = hostActivity ?: context.findActivity()

    BackHandler(onBack = onBack)

    val isProActive = quota.isProActive || billingState.isProSubscribed
    val displayProPrice = billingState.proFormattedPrice ?: stringResource(R.string.pro_price_default)
    val displayPackPrice = billingState.creditPackFormattedPrice ?: stringResource(R.string.pro_pack_price_default)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("upgrade_to_pro_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Personal Value Receipt Card
            item {
                ValueReceiptCard(
                    quota = quota,
                    isProActive = isProActive,
                    totalSavedQuotes = totalSavedQuotes
                )
            }

            // 2. Pro Subscription Card (Google Play Billing)
            item {
                ProSubscriptionCard(
                    isProActive = isProActive,
                    billingState = billingState,
                    displayProPrice = displayProPrice,
                    displayPackPrice = displayPackPrice,
                    onSubscribeClick = {
                        if (isProActive) {
                            onManageSubscription()
                        } else {
                            onSubscribePro(activity)
                        }
                    },
                    onRestoreClick = onRestorePurchases,
                    onBuyPackClick = {
                        onPurchaseCreditPack(activity)
                    }
                )
            }

            // 3. Free Alternatives Strip (Zero Paywall Dead-Ends)
            if (!isProActive && !quota.hasByokKey) {
                item {
                    FreeOptionsStrip(
                        quota = quota,
                        onClaimGraceCredits = onClaimGraceCredits,
                        onToggleEcoLite = onToggleEcoLite,
                        onContinueOfflineFree = onContinueOfflineFree,
                        onOpenByokSettings = onOpenByokSettings
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun ValueReceiptCard(
    quota: UsageQuotaSnapshot,
    isProActive: Boolean,
    totalSavedQuotes: Int
) {
    val context = LocalContext.current
    val outlineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val notchColor = MaterialTheme.colorScheme.background
    val bonusTotal = quota.bonusGraceCredits + quota.purchasedPackCredits

    val planBadgeText = when {
        isProActive -> stringResource(R.string.plan_pro)
        quota.hasByokKey -> stringResource(R.string.plan_byok)
        else -> stringResource(R.string.plan_starter)
    }
    val planBadgeColor = when {
        isProActive -> MaterialTheme.colorScheme.primary
        quota.hasByokKey -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.secondary
    }
    val activeModelLabel = when {
        isProActive || quota.hasByokKey -> stringResource(R.string.receipt_model_priority)
        quota.ecoLiteMode -> stringResource(R.string.status_eco_lite)
        else -> stringResource(R.string.receipt_model_standard)
    }

    Card(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 8.dp, bottomEnd = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = outlineColor,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 8.dp, bottomEnd = 8.dp)
            )
            .testTag("value_receipt_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Receipt Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                            contentDescription = stringResource(R.string.title_value_receipt),
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.title_value_receipt),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = quota.dateIso,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        color = planBadgeColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.border(
                            1.dp,
                            planBadgeColor.copy(alpha = 0.55f),
                            RoundedCornerShape(10.dp)
                        )
                    ) {
                        Text(
                            text = planBadgeText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = planBadgeColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                ReceiptDashedDivider(color = outlineColor)

                // Itemized Daily Usage Stats
                ReceiptStatRow(
                    label = stringResource(R.string.receipt_vision_ai),
                    value = quota.visionUsed.toString()
                )
                ReceiptStatRow(
                    label = stringResource(R.string.receipt_eco_lite_ai),
                    value = quota.textAiUsed.toString()
                )
                if (quota.advisorUsed > 0) {
                    ReceiptStatRow(
                        label = stringResource(R.string.receipt_advisor_ai),
                        value = quota.advisorUsed.toString()
                    )
                }
                if (quota.previewUsed > 0) {
                    ReceiptStatRow(
                        label = stringResource(R.string.receipt_finish_previews),
                        value = quota.previewUsed.toString()
                    )
                }
                ReceiptStatRow(
                    label = stringResource(R.string.receipt_offline_quotes),
                    value = quota.offlineBuiltCount.toString()
                )
                if (bonusTotal > 0) {
                    ReceiptStatRow(
                        label = stringResource(R.string.receipt_bonus_credits),
                        value = "+$bonusTotal",
                        valueColor = MaterialTheme.colorScheme.tertiary
                    )
                }

                ReceiptDashedDivider(color = outlineColor)

                // Daily Limit Total & Progress
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.receipt_daily_limit),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (quota.hasByokKey) {
                            "∞"
                        } else {
                            "${quota.totalCloudUsed} / ${quota.effectiveDailyLimit}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (quota.isExhausted) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                }

                if (!quota.hasByokKey) {
                    LinearProgressIndicator(
                        progress = { quota.usageRatio.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = when {
                            quota.isExhausted -> MaterialTheme.colorScheme.error
                            isProActive -> MaterialTheme.colorScheme.primary
                            quota.isNearSoftLimit -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.secondary
                        },
                        trackColor = MaterialTheme.colorScheme.surface
                    )
                }

                // Compact Footer Row: Reset Countdown + Model + Saved Quotes
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(R.string.resets_in_format, quota.localizedResetCountdown(context)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "$activeModelLabel • ${stringResource(R.string.receipt_saved_quotes_format, totalSavedQuotes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Serrated thermal-receipt bottom edge
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            ) {
                val radius = 5.dp.toPx()
                val step = radius * 3f
                var cx = step / 2f
                while (cx < size.width) {
                    drawCircle(
                        color = notchColor,
                        radius = radius,
                        center = Offset(cx, size.height)
                    )
                    cx += step
                }
            }
        }
    }
}

@Composable
private fun ReceiptStatRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = valueColor
        )
    }
}

@Composable
private fun ReceiptDashedDivider(color: Color) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
    ) {
        drawLine(
            color = color,
            start = Offset(0f, 0f),
            end = Offset(size.width, 0f),
            strokeWidth = 2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
        )
    }
}

@Composable
private fun ProSubscriptionCard(
    isProActive: Boolean,
    billingState: ProBillingState,
    displayProPrice: String,
    displayPackPrice: String,
    onSubscribeClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onBuyPackClick: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.5.dp,
                brush = Brush.linearGradient(colors = listOf(primary, secondary)),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("pro_subscription_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Pro Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WorkspacePremium,
                            contentDescription = stringResource(R.string.pro_card_title),
                            tint = primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.pro_card_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (isProActive) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(R.string.title_pro_active),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else if (billingState.isPendingPurchase) {
                            Text(
                                text = stringResource(R.string.billing_status_pending),
                                style = MaterialTheme.typography.labelSmall,
                                color = primary
                            )
                        } else if (billingState.connectionStatus == BillingConnectionStatus.CONNECTING) {
                            Text(
                                text = stringResource(R.string.billing_status_connecting),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Surface(
                    color = primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = displayProPrice,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            // 3 Core Pro Perks
            ProPerkRow(
                icon = Icons.Filled.Bolt,
                iconTint = primary,
                title = stringResource(R.string.pro_perk_limits_title),
                subtitle = stringResource(R.string.pro_perk_limits_sub)
            )
            ProPerkRow(
                icon = Icons.Filled.AutoAwesome,
                iconTint = secondary,
                title = stringResource(R.string.pro_perk_models_title),
                subtitle = stringResource(R.string.pro_perk_models_sub)
            )
            ProPerkRow(
                icon = Icons.Filled.CloudDone,
                iconTint = MaterialTheme.colorScheme.tertiary,
                title = stringResource(R.string.pro_perk_cloud_title),
                subtitle = stringResource(R.string.pro_perk_cloud_sub)
            )

            // Primary Play Billing Subscribe / Manage CTA
            Button(
                onClick = onSubscribeClick,
                enabled = !billingState.isPurchasing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("upgrade_subscribe_pro_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                if (billingState.isPurchasing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.billing_status_processing),
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.WorkspacePremium,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isProActive) {
                            stringResource(R.string.btn_manage_subscription)
                        } else {
                            stringResource(R.string.btn_subscribe_pro_format, displayProPrice)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Secondary Play Billing Row: Restore + One-Time +25 Credit Pack
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onRestoreClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("upgrade_restore_purchases_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Restore,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_restore_purchases),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onBuyPackClick,
                    enabled = !billingState.isPurchasing,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("upgrade_credit_pack_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AddCircleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_credit_pack_format, displayPackPrice),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Concise Google Play Billing Disclosure
            Text(
                text = stringResource(R.string.pro_billing_disclosure),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ProPerkRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(iconTint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FreeOptionsStrip(
    quota: UsageQuotaSnapshot,
    onClaimGraceCredits: () -> Unit,
    onToggleEcoLite: () -> Unit,
    onContinueOfflineFree: () -> Unit,
    onOpenByokSettings: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.section_free_options),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onClaimGraceCredits,
                enabled = !quota.graceClaimed,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("upgrade_claim_grace_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = stringResource(if (quota.graceClaimed) R.string.btn_claimed else R.string.btn_plus_grace),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onToggleEcoLite,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("upgrade_eco_lite_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Bolt,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(if (quota.ecoLiteMode) R.string.btn_eco_lite_on else R.string.btn_eco_lite),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onContinueOfflineFree,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("upgrade_offline_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.OfflineBolt,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.btn_offline),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onOpenByokSettings,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("upgrade_byok_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Key,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.plan_byok),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
