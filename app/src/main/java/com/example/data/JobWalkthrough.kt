package com.example.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import kotlin.math.roundToInt

enum class WalkthroughStatus {
    PENDING,
    PROCESSING,
    READY
}

/**
 * Room [TypeConverter]s for persisting [WalkthroughStatus] and `List<String>` metadata fields.
 */
class JobWalkthroughConverters {
    @TypeConverter
    fun fromWalkthroughStatus(status: WalkthroughStatus): String = status.name

    @TypeConverter
    fun toWalkthroughStatus(value: String): WalkthroughStatus =
        runCatching { WalkthroughStatus.valueOf(value) }.getOrDefault(WalkthroughStatus.PENDING)

    @TypeConverter
    fun fromStringList(values: List<String>): String = JobWalkthrough.encodeFilePaths(values)

    @TypeConverter
    fun toStringList(serialized: String): List<String> = JobWalkthrough.decodeFilePaths(serialized)
}

/**
 * Offline-first Room entity storing captured jobsite walkthrough media file paths,
 * voice transcript, room measurements (length, width, height), and local processing status.
 */
@Entity(tableName = "job_walkthroughs")
data class JobWalkthrough(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "timestamp")
    val timestamp: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "status")
    val status: WalkthroughStatus = WalkthroughStatus.PENDING,

    @ColumnInfo(name = "file_paths")
    val filePaths: String = "",

    @ColumnInfo(name = "transcript")
    val transcript: String = "",

    @ColumnInfo(name = "width")
    val width: Float = 12f,

    @ColumnInfo(name = "length")
    val length: Float = 12f,

    @ColumnInfo(name = "height")
    val height: Float = 8f,

    // Contextual metadata linking the walkthrough to a project and generated estimate
    @ColumnInfo(name = "title")
    val title: String = "",

    @ColumnInfo(name = "client_name")
    val clientName: String = "",

    @ColumnInfo(name = "job_address")
    val jobAddress: String = "",

    @ColumnInfo(name = "trade_type")
    val tradeType: String = TradeTemplateType.INTERIOR_PAINT.name,

    @ColumnInfo(name = "capture_tier")
    val captureTier: String = CaptureTier.VIDEO_WALKTHROUGH.name,

    @ColumnInfo(name = "measurement_source")
    val measurementSource: String = DimensionSource.MANUAL_STEPPER.name,

    @ColumnInfo(name = "scope_chips")
    val scopeChips: List<String> = emptyList(),

    @ColumnInfo(name = "linked_quote_id")
    val linkedQuoteId: Long? = null
) {
    val wallSqFt: Float
        get() = 2f * (length + width) * height

    val netPaintableWallSqFt: Int
        get() = (wallSqFt - 35f).roundToInt().coerceAtLeast(40)

    val floorSqFt: Float
        get() = length * width

    val perimeterLinearFt: Float
        get() = 2f * (length + width)

    fun parseFilePaths(): List<String> = decodeFilePaths(filePaths)

    companion object {
        fun encodeFilePaths(paths: List<String>): String {
            if (paths.isEmpty()) return "[]"
            return paths.joinToString(prefix = "[", postfix = "]", separator = ",") { raw ->
                val escaped = raw
                    .replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\n", "\\n")
                    .replace("\r", "\\r")
                    .replace("\t", "\\t")
                "\"$escaped\""
            }
        }

        fun decodeFilePaths(serialized: String): List<String> {
            val trimmed = serialized.trim()
            if (trimmed.isEmpty() || trimmed == "[]") return emptyList()
            if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) {
                return trimmed.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            }
            val result = mutableListOf<String>()
            val current = StringBuilder()
            var inQuotes = false
            var escaping = false
            for (i in 1 until trimmed.length - 1) {
                val c = trimmed[i]
                when {
                    escaping -> {
                        when (c) {
                            'n' -> current.append('\n')
                            'r' -> current.append('\r')
                            't' -> current.append('\t')
                            else -> current.append(c)
                        }
                        escaping = false
                    }
                    c == '\\' && inQuotes -> escaping = true
                    c == '"' -> {
                        if (inQuotes) {
                            result.add(current.toString())
                            current.setLength(0)
                            inQuotes = false
                        } else {
                            inQuotes = true
                        }
                    }
                    inQuotes -> current.append(c)
                }
            }
            return result
        }
    }
}
