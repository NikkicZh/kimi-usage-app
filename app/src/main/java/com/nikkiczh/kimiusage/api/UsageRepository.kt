package com.nikkiczh.kimiusage.api

import com.nikkiczh.kimiusage.auth.AuthException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.util.concurrent.TimeUnit

// ---------- 接口响应模型（注意：数值字段均为字符串） ----------

@Serializable
data class UsagesResponse(
    val usage: UsageDetail? = null,
    val limits: List<LimitEntry> = emptyList(),
    val parallel: ParallelInfo? = null,
)

@Serializable
data class UsageDetail(
    val limit: String? = null,
    val used: String? = null,
    val remaining: String? = null,
    @SerialName("resetTime") val resetTime: String? = null,
)

@Serializable
data class LimitEntry(
    val window: WindowInfo? = null,
    val detail: UsageDetail? = null,
)

/** 限额窗口定义，如 300 分钟（5 小时） */
@Serializable
data class WindowInfo(
    val duration: Long = 0,
    val timeUnit: String? = null,
)

@Serializable
data class ParallelInfo(val limit: String? = null)

// ---------- 领域模型 ----------

/** 一次用量快照：7 天配额 + 限额窗口（如 5 小时）+ 并发上限 */
data class UsageSnapshot(
    val weeklyLimit: Long,
    val weeklyUsed: Long,
    val weeklyRemaining: Long,
    val weeklyResetAt: Instant?,
    val windowLimit: Long,
    val windowUsed: Long,
    val windowRemaining: Long,
    val windowResetAt: Instant?,
    /** 限额窗口时长（分钟），用于动态生成标签；未知为 null */
    val windowDurationMinutes: Long?,
    val parallelLimit: Long?,
) {
    /** 7 天用量百分比（0-100，保留两位小数的精度） */
    val weeklyUsedPct: Double
        get() = if (weeklyLimit > 0) (weeklyUsed * 100.0 / weeklyLimit).coerceIn(0.0, 100.0) else 0.0

    /** 窗口用量百分比（0-100，保留两位小数的精度） */
    val windowUsedPct: Double
        get() = if (windowLimit > 0) (windowUsed * 100.0 / windowLimit).coerceIn(0.0, 100.0) else 0.0

    /** 窗口标签，如 "5 小时用量"、"1 天用量"；时长未知时退回 "限额窗口" */
    fun windowLabel(): String {
        val minutes = windowDurationMinutes ?: return "限额窗口"
        return when {
            minutes > 0 && minutes % 1440 == 0L -> "${minutes / 1440} 天用量"
            minutes > 0 && minutes % 60 == 0L -> "${minutes / 60} 小时用量"
            minutes > 0 -> "$minutes 分钟用量"
            else -> "限额窗口"
        }
    }

    /**
     * pace 进度差（百分点）：用量进度 - 时间进度。
     * 与参考实现一致：假设 7 天配额窗口恒为 168 小时。
     * delta > 10 → 超支（红）；0 < delta <= 10 → 略快（黄）；delta <= 0 → 正常（绿）。
     */
    fun paceDeltaPct(now: Instant = Instant.now()): Int? {
        val reset = weeklyResetAt ?: return null
        val remainHours = (reset.toEpochMilli() - now.toEpochMilli()) / 3600000.0
        if (remainHours < 0 || remainHours > 168) return null
        val elapsedPct = (168 - remainHours) / 168 * 100
        return (weeklyUsedPct - elapsedPct).toInt()
    }
}

/** 用量接口调用 */
class UsageRepository {

    companion object {
        private const val USAGES_URL = "https://api.kimi.com/coding/v1/usages"

        /**
         * 必须伪装成 Kimi 编码 agent 的 UA，
         * 否则接口返回 access_terminated_error（参考实现源码注释确认的约束）。
         */
        private const val USER_AGENT = "KimiCLI/1.6"
    }

    private val client = OkHttpClient.Builder()
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetchUsage(token: String): UsageSnapshot = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(USAGES_URL)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            when (resp.code) {
                401, 403 -> throw AuthException("凭据已失效，请重新登录", fatal = true)
                !in 200..299 -> throw AuthException("获取用量失败：HTTP ${resp.code}")
            }
            val parsed = json.decodeFromString<UsagesResponse>(text)
            parsed.toSnapshot()
        }
    }

    private fun UsagesResponse.toSnapshot(): UsageSnapshot {
        val weekly = usage
        val entry = limits.firstOrNull()
        val window = entry?.detail
        return UsageSnapshot(
            weeklyLimit = weekly?.limit.toLongOr0(),
            weeklyUsed = weekly?.used.toLongOr0(),
            weeklyRemaining = weekly?.remaining.toLongOr0(),
            weeklyResetAt = weekly?.resetTime.toInstantOrNull(),
            windowLimit = window?.limit.toLongOr0(),
            windowUsed = window?.used.toLongOr0(),
            windowRemaining = window?.remaining.toLongOr0(),
            windowResetAt = window?.resetTime.toInstantOrNull(),
            windowDurationMinutes = entry?.window?.toMinutes(),
            parallelLimit = parallel?.limit?.toLongOrNull(),
        )
    }

    /** 把接口的窗口时长（duration + timeUnit）换算成分钟 */
    private fun WindowInfo.toMinutes(): Long? {
        if (duration <= 0) return null
        val factor = when (timeUnit) {
            "TIME_UNIT_MINUTE" -> 1L
            "TIME_UNIT_HOUR" -> 60L
            "TIME_UNIT_DAY" -> 1440L
            else -> return null
        }
        return duration * factor
    }

    /** 数值字段为字符串，正常是整数；兼容可能出现的小数字符串，统一取整 */
    private fun String?.toLongOr0(): Long = this?.toDoubleOrNull()?.toLong() ?: 0L

    private fun String?.toInstantOrNull(): Instant? =
        this?.let { runCatching { Instant.parse(it) }.getOrNull() }
}
