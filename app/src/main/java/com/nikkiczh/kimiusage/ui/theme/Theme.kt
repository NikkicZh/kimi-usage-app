package com.nikkiczh.kimiusage.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 看板固定深色主题：省电（OLED）且远距离可读 */
private val DashboardDarkScheme = darkColorScheme(
    primary = Color(0xFF8AB4F8),
    background = Color(0xFF0B0E14),
    surface = Color(0xFF141924),
    onBackground = Color(0xFFE6EAF2),
    onSurface = Color(0xFFE6EAF2),
    error = Color(0xFFF28B82),
)

/** pace 状态色 */
object PaceColors {
    val Normal = Color(0xFF81C995)   // 绿：进度正常
    val SlightlyAhead = Color(0xFFFDD663) // 黄：略快
    val OverConsumed = Color(0xFFF28B82)  // 红：超支
}

@Composable
fun KimiUsageTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DashboardDarkScheme,
        content = content,
    )
}
