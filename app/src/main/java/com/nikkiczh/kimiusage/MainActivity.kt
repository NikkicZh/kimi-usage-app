package com.nikkiczh.kimiusage

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.nikkiczh.kimiusage.ui.DashboardApp
import com.nikkiczh.kimiusage.ui.theme.KimiUsageTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 看板场景：屏幕常亮
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        setContent {
            KimiUsageTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DashboardApp()
                }
            }
        }
    }
}
