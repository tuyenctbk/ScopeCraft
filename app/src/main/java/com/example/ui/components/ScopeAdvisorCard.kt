package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OfflineBolt
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AdvisorQuickAction
import com.example.ai.AiCapabilityTier
import com.example.ai.AiModelConfig
import com.example.ai.ScopeAdvisorUiState
import com.example.ai.UsageQuotaSnapshot

@Composable
fun ScopeAdvisorCard(
    advisorState: ScopeAdvisorUiState,
    quota: UsageQuotaSnapshot,
    isOffline: Boolean,
    onRunQuickAction: (AdvisorQuickAction) -> Unit,
    onSendQuestion: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenPlans: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var expanded by remember { mutableStateOf(false) }
    var inputText by remember { mutableStateOf("") }

    val route = remember(quota, isOffline) {
        AiModelConfig.resolveAdvisorRoute(quota, forceEcoLite = false, isOffline = isOffline)
    }
    val defaultTierBadge = when (route.tier) {
        AiCapabilityTier.LOCAL_DETERMINISTIC -> stringResource(R.string.badge_local_reflex)
        AiCapabilityTier.ECONOMY_LITE_CLOUD -> if (quota.hasByokKey) {
            stringResource(R.string.badge_byok_lite)
        } else {
            stringResource(R.string.badge_eco_lite)
        }
        AiCapabilityTier.PRIMARY_CLOUD -> if (quota.hasByokKey) {
            stringResource(R.string.badge_byok_direct)
        } else {
            stringResource(R.string.badge_primary_ai)
        }
    }
    val tierBadge = advisorState.activeTierBadge ?: defaultTierBadge
    val isLocalTier = route.tier == AiCapabilityTier.LOCAL_DETERMINISTIC

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f),
                shape = RoundedCornerShape(18.dp)
            )
            .testTag("scope_advisor_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .testTag("scope_advisor_toggle"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isLocalTier) Icons.Default.OfflineBolt else Icons.Default.AutoAwesome,
                        contentDescription = stringResource(R.string.title_scope_advisor),
                        tint = if (isLocalTier) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.title_scope_advisor),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = tierBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = stringResource(R.string.cd_expand),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Always show the 3 crisp 1-tap contractor actions so value is 1 tap away
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = {
                        expanded = true
                        onRunQuickAction(AdvisorQuickAction.CLIENT_PITCH)
                    },
                    enabled = !advisorState.isGenerating,
                    label = { Text(stringResource(R.string.chip_advisor_pitch), maxLines = 1) },
                    modifier = Modifier.testTag("advisor_chip_pitch")
                )
                AssistChip(
                    onClick = {
                        expanded = true
                        onRunQuickAction(AdvisorQuickAction.AUDIT_SCOPE)
                    },
                    enabled = !advisorState.isGenerating,
                    label = { Text(stringResource(R.string.chip_advisor_audit), maxLines = 1) },
                    modifier = Modifier.testTag("advisor_chip_audit")
                )
                AssistChip(
                    onClick = {
                        expanded = true
                        onRunQuickAction(AdvisorQuickAction.PRICE_OBJECTION)
                    },
                    enabled = !advisorState.isGenerating,
                    label = { Text(stringResource(R.string.chip_advisor_objection), maxLines = 1) },
                    modifier = Modifier.testTag("advisor_chip_objection")
                )
            }

            AnimatedVisibility(visible = expanded || advisorState.messages.isNotEmpty() || advisorState.isGenerating) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (advisorState.messages.isNotEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            advisorState.messages.takeLast(4).forEach { msg ->
                                Surface(
                                    color = if (msg.isUser) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (msg.isUser) {
                                                    stringResource(R.string.label_you)
                                                } else {
                                                    msg.tierBadge ?: stringResource(R.string.title_scope_advisor)
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (msg.isUser) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.secondary
                                                },
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (!msg.isUser && !msg.isStreaming && msg.text.isNotBlank()) {
                                                IconButton(
                                                    onClick = { clipboard.setText(AnnotatedString(msg.text)) },
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .testTag("advisor_copy_reply_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.ContentCopy,
                                                        contentDescription = stringResource(R.string.btn_copy),
                                                        modifier = Modifier.size(16.dp),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = msg.text,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (advisorState.isGenerating) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = stringResource(R.string.advisor_thinking),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    advisorState.lastError?.let { err ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = onOpenPlans,
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text(stringResource(R.string.btn_plans), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = { Text(stringResource(R.string.hint_advisor_input), maxLines = 1) },
                            singleLine = true,
                            enabled = !advisorState.isGenerating,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("advisor_question_input")
                        )
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(
                                    color = if (inputText.isNotBlank() && !advisorState.isGenerating) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable(enabled = inputText.isNotBlank() && !advisorState.isGenerating) {
                                    val q = inputText.trim()
                                    if (q.isNotEmpty()) {
                                        inputText = ""
                                        onSendQuestion(q)
                                    }
                                }
                                .testTag("advisor_send_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.btn_send),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (advisorState.messages.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isLocalTier) {
                                    stringResource(R.string.advisor_local_zero_cr)
                                } else {
                                    stringResource(R.string.advisor_context_window_hint)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(R.string.btn_clear),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable { onClearHistory() }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .testTag("advisor_clear_button")
                            )
                        }
                    }
                }
            }
        }
    }
}
