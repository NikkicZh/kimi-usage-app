package com.nikkiczh.kimiusage.ui

import android.content.Intent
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nikkiczh.kimiusage.ui.theme.PaceColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DashboardApp(viewModel: DashboardViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (val s = state) {
            UiState.Loading -> CircularProgressIndicator()
            UiState.SignedOut -> SignInScreen(viewModel)
            is UiState.AwaitingConfirmation -> AwaitingScreen(s, viewModel)
            is UiState.Dashboard -> DashboardScreen(s, viewModel)
            is UiState.Error -> ErrorScreen(s, viewModel)
        }
    }
}

// ---------- 登录页 ----------

@Composable
private fun SignInScreen(viewModel: DashboardViewModel) {
    var apiKey by remember { mutableStateOf("") }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Kimi 用量看板", fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text("登录后展示 Kimi Code 周配额与速率窗口用量", color = Color.Gray)
        Button(onClick = { viewModel.startOAuthLogin() }) {
            Text("OAuth 登录（推荐）")
        }
        Text("或使用 API Key", color = Color.Gray, fontSize = 14.sp)
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("sk-...") },
            singleLine = true,
        )
        OutlinedButton(
            onClick = { viewModel.loginWithApiKey(apiKey) },
            enabled = apiKey.startsWith("sk-"),
        ) {
            Text("使用 API Key 登录")
        }
    }
}

// ---------- OAuth 等待确认页 ----------

@Composable
private fun AwaitingScreen(s: UiState.AwaitingConfirmation, viewModel: DashboardViewModel) {
    val context = LocalContext.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text("请在浏览器中确认登录", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        // 验证码大字号展示，方便在任意设备上输入
        Text(s.userCode, fontSize = 64.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(s.verificationUri, color = Color.Gray)
        Button(onClick = {
            val url = s.verificationUriComplete ?: s.verificationUri
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        }) {
            Text("打开浏览器确认")
        }
        CircularProgressIndicator()
        TextButton(onClick = { viewModel.cancelLogin() }) { Text("取消") }
    }
}

// ---------- 用量看板主页 ----------

@Composable
private fun DashboardScreen(s: UiState.Dashboard, viewModel: DashboardViewModel) {
    val snapshot = s.snapshot
    val paceDelta = snapshot.paceDeltaPct()
    val paceColor = when {
        paceDelta == null -> MaterialTheme.colorScheme.onBackground
        paceDelta > 10 -> PaceColors.OverConsumed
        paceDelta > 0 -> PaceColors.SlightlyAhead
        else -> PaceColors.Normal
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 顶部操作行
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "更新于 ${formatTime(s.updatedAt)}",
                color = Color.Gray,
                fontSize = 14.sp,
            )
            TextButton(onClick = { viewModel.refreshUsage() }) { Text("刷新") }
        }

        // 7 天与 5 小时：上下两等分，完全相同的展示风格
        QuotaBlock(
            label = "7 天用量",
            pct = snapshot.weeklyUsedPct,
            accentColor = paceColor,
            used = snapshot.weeklyUsed,
            limit = snapshot.weeklyLimit,
            resetAt = snapshot.weeklyResetAt,
            footnote = paceDelta?.let { paceText(it) },
            footnoteColor = paceColor,
            modifier = Modifier.weight(1f),
        )
        HorizontalDivider(color = Color(0xFF2A3242))
        QuotaBlock(
            label = snapshot.windowLabel(),
            pct = snapshot.windowUsedPct,
            accentColor = MaterialTheme.colorScheme.primary,
            used = snapshot.windowUsed,
            limit = snapshot.windowLimit,
            resetAt = snapshot.windowResetAt,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 单个配额区块：标签 + 大百分比 + 进度条 + 数值 + 重置时间 */
@Composable
private fun QuotaBlock(
    label: String,
    pct: Double,
    accentColor: Color,
    used: Long,
    limit: Long,
    resetAt: Instant?,
    modifier: Modifier = Modifier,
    footnote: String? = null,
    footnoteColor: Color = Color.Gray,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, fontSize = 24.sp, color = Color.Gray)
        Text(
            formatPct(pct),
            fontSize = 80.sp,
            fontWeight = FontWeight.Bold,
            color = accentColor,
            lineHeight = 80.sp,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.height(16.dp))
        LinearProgressIndicator(
            progress = { (pct / 100).toFloat() },
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp),
            color = accentColor,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            "${formatCount(used)} / ${formatCount(limit)}",
            fontSize = 28.sp,
        )
        resetAt?.let {
            Text(
                "重置时间：${formatDateTime(it)}",
                fontSize = 20.sp,
                color = Color.Gray,
            )
        }
        footnote?.let {
            Text(it, fontSize = 18.sp, color = footnoteColor)
        }
    }
}

// ---------- 错误页 ----------

@Composable
private fun ErrorScreen(s: UiState.Error, viewModel: DashboardViewModel) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("出错了", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
        Text(s.message, color = Color.Gray)
        Row {
            if (s.hasCredentials) {
                Button(onClick = { viewModel.refreshUsage() }) { Text("重试") }
                Spacer(Modifier.width(12.dp))
            }
            OutlinedButton(onClick = { viewModel.signOut() }) { Text("重新登录") }
        }
    }
}

// ---------- 格式化工具 ----------

private val timeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss", Locale.getDefault())

private val dateTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.getDefault())

private fun formatTime(instant: Instant): String =
    instant.atZone(ZoneId.systemDefault()).format(timeFormatter)

/** 具体重置时刻，如 07-27 09:52 */
private fun formatDateTime(instant: Instant): String =
    instant.atZone(ZoneId.systemDefault()).format(dateTimeFormatter)

/** 大数字缩写：1234 → 1.2k，1234567 → 1.2M */
private fun formatCount(n: Long): String = when {
    n >= 1_000_000 -> String.format(Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1_000 -> String.format(Locale.US, "%.1fk", n / 1_000.0)
    else -> n.toString()
}

/** 百分比：接口数值为整数，直接取整显示，如 25% */
private fun formatPct(pct: Double): String = String.format(Locale.US, "%.0f%%", pct)

private fun paceText(delta: Int): String = when {
    delta > 10 -> "用量超进度 ${delta}%，注意控制"
    delta > 0 -> "用量略超进度 ${delta}%"
    else -> "用量进度正常"
}
