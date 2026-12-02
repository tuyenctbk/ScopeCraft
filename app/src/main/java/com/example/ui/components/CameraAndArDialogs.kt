package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun ArCornerTapMeasureDialog(
    initialLengthFt: Int,
    initialWidthFt: Int,
    onMeasured: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val tappedPoints = remember { mutableStateListOf<Offset>() }
    var canvasWidthPx by remember { mutableStateOf(600f) }
    var canvasHeightPx by remember { mutableStateOf(400f) }
    val pulseTransition = rememberInfiniteTransition(label = "ar_pulse")
    val pinPulse by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(950, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pin_pulse"
    )

    val computedLengthFt = if (tappedPoints.size >= 2) {
        val p1 = tappedPoints[0]
        val p2 = tappedPoints[1]
        val distRatio = hypot((p2.x - p1.x).toDouble(), (p2.y - p1.y).toDouble()) / canvasWidthPx.coerceAtLeast(1f)
        (distRatio * 24.0).roundToInt().coerceIn(5, 36)
    } else {
        initialLengthFt
    }

    val computedWidthFt = if (tappedPoints.size >= 3) {
        val p2 = tappedPoints[1]
        val p3 = tappedPoints[2]
        val distRatio = hypot((p3.x - p2.x).toDouble(), (p3.y - p2.y).toDouble()) / canvasHeightPx.coerceAtLeast(1f)
        (distRatio * 20.0).roundToInt().coerceIn(5, 30)
    } else {
        initialWidthFt
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(12.dp),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Straighten,
                            contentDescription = stringResource(R.string.dialog_ar_measure),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.dialog_ar_measure),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close))
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF101722))
                        .border(1.dp, MaterialTheme.colorScheme.secondary, RoundedCornerShape(16.dp))
                        .onSizeChanged { intSize ->
                            if (intSize.width > 0 && intSize.height > 0) {
                                canvasWidthPx = intSize.width.toFloat()
                                canvasHeightPx = intSize.height.toFloat()
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                if (tappedPoints.size >= 3) {
                                    tappedPoints.clear()
                                }
                                tappedPoints.add(offset)
                            }
                        }
                        .testTag("ar_measure_canvas")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val gridColor = Color(0xFF1E293B)
                        val stepX = size.width / 8f
                        val stepY = size.height / 6f
                        for (i in 1..7) {
                            drawLine(
                                color = gridColor,
                                start = Offset(i * stepX, 0f),
                                end = Offset(i * stepX, size.height),
                                strokeWidth = 1f
                            )
                        }
                        for (j in 1..5) {
                            drawLine(
                                color = gridColor,
                                start = Offset(0f, j * stepY),
                                end = Offset(size.width, j * stepY),
                                strokeWidth = 1f
                            )
                        }

                        val laserColor = Color(0xFF00D4F5)
                        val amberColor = Color(0xFFFF8A00)

                        // Draw inferred 4th corner room footprint once 3 corners are placed
                        if (tappedPoints.size == 3) {
                            val p0 = tappedPoints[0]
                            val p1 = tappedPoints[1]
                            val p2 = tappedPoints[2]
                            val p3 = Offset(p0.x + (p2.x - p1.x), p0.y + (p2.y - p1.y))
                            val roomPath = Path().apply {
                                moveTo(p0.x, p0.y)
                                lineTo(p1.x, p1.y)
                                lineTo(p2.x, p2.y)
                                lineTo(p3.x, p3.y)
                                close()
                            }
                            drawPath(roomPath, color = laserColor.copy(alpha = 0.14f))
                            val dashed = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                            drawLine(laserColor.copy(alpha = 0.65f), p2, p3, strokeWidth = 2.5f, pathEffect = dashed)
                            drawLine(amberColor.copy(alpha = 0.65f), p3, p0, strokeWidth = 2.5f, pathEffect = dashed)
                            drawCircle(color = laserColor.copy(alpha = 0.45f), radius = 8f, center = p3)
                        }

                        for (idx in 0 until tappedPoints.size - 1) {
                            drawLine(
                                color = if (idx == 0) laserColor else amberColor,
                                start = tappedPoints[idx],
                                end = tappedPoints[idx + 1],
                                strokeWidth = 5f
                            )
                        }
                        tappedPoints.forEachIndexed { index, pt ->
                            val pinColor = if (index == 0) laserColor else amberColor
                            drawCircle(
                                color = pinColor.copy(alpha = 0.25f),
                                radius = 12f * pinPulse,
                                center = pt
                            )
                            drawCircle(
                                color = pinColor,
                                radius = 12f,
                                center = pt
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 5f,
                                center = pt
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        color = Color(0xCC0F141C),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.ar_points_dims_format,
                                tappedPoints.size,
                                computedLengthFt,
                                computedWidthFt
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF00D4F5),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    if (tappedPoints.isEmpty()) {
                        Text(
                            text = stringResource(R.string.hint_tap_corners),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFCBD5E1),
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { tappedPoints.clear() },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.cd_reset_points))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_reset))
                    }

                    Button(
                        onClick = {
                            onMeasured(computedLengthFt, computedWidthFt)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("lock_ar_measurement_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        )
                    ) {
                        Icon(Icons.Default.Check, contentDescription = stringResource(R.string.cd_apply_dimensions))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.btn_lock_dims_format, computedLengthFt, computedWidthFt),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
