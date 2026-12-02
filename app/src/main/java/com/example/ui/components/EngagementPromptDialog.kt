package com.example.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.engagement.InAppSuggestionType

object AppStoreActions {
    fun playStoreWebUrl(context: Context): String {
        return "https://play.google.com/store/apps/details?id=${context.packageName}"
    }

    fun openPlayStore(context: Context) {
        val packageName = context.packageName
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(marketIntent)
        } catch (_: ActivityNotFoundException) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(playStoreWebUrl(context))).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(webIntent) }
        }
    }

    fun shareApp(context: Context) {
        val url = playStoreWebUrl(context)
        val subject = context.getString(R.string.share_app_subject)
        val body = context.getString(R.string.share_app_body_format, url)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        val chooser = Intent.createChooser(sendIntent, context.getString(R.string.prompt_share_title)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }
}

@Composable
fun EngagementPromptDialog(
    promptType: InAppSuggestionType,
    onAccept: () -> Unit,
    onLater: () -> Unit,
    onNeverAsk: () -> Unit
) {
    val icon = when (promptType) {
        InAppSuggestionType.UPDATE -> Icons.Default.SystemUpdate
        InAppSuggestionType.RATE -> Icons.Default.Star
        InAppSuggestionType.SHARE -> Icons.Default.Share
        InAppSuggestionType.PRO_UPGRADE -> Icons.Default.WorkspacePremium
        InAppSuggestionType.DONATE -> Icons.Default.Coffee
    }
    val titleRes = when (promptType) {
        InAppSuggestionType.UPDATE -> R.string.prompt_update_title
        InAppSuggestionType.RATE -> R.string.prompt_rate_title
        InAppSuggestionType.SHARE -> R.string.prompt_share_title
        InAppSuggestionType.PRO_UPGRADE -> R.string.prompt_pro_title
        InAppSuggestionType.DONATE -> R.string.prompt_donate_title
    }
    val messageRes = when (promptType) {
        InAppSuggestionType.UPDATE -> R.string.prompt_update_message
        InAppSuggestionType.RATE -> R.string.prompt_rate_message
        InAppSuggestionType.SHARE -> R.string.prompt_share_message
        InAppSuggestionType.PRO_UPGRADE -> R.string.prompt_pro_message
        InAppSuggestionType.DONATE -> R.string.prompt_donate_message
    }
    val actionRes = when (promptType) {
        InAppSuggestionType.UPDATE -> R.string.prompt_update_action
        InAppSuggestionType.RATE -> R.string.prompt_rate_action
        InAppSuggestionType.SHARE -> R.string.prompt_share_action
        InAppSuggestionType.PRO_UPGRADE -> R.string.prompt_pro_action
        InAppSuggestionType.DONATE -> R.string.btn_support
    }

    Dialog(onDismissRequest = onLater) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                    RoundedCornerShape(22.dp)
                )
                .testTag("auto_prompt_dialog_${promptType.name.lowercase()}")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = stringResource(titleRes),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(10.dp)
                                .size(24.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(titleRes),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Text(
                    text = stringResource(messageRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onLater,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("auto_prompt_later_button")
                    ) {
                        Text(stringResource(R.string.prompt_later), maxLines = 1)
                    }
                    Button(
                        onClick = onAccept,
                        modifier = Modifier
                            .weight(1.2f)
                            .height(48.dp)
                            .testTag("auto_prompt_accept_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(actionRes),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    TextButton(
                        onClick = onNeverAsk,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("auto_prompt_never_button")
                    ) {
                        Text(
                            text = stringResource(R.string.prompt_never_ask),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
