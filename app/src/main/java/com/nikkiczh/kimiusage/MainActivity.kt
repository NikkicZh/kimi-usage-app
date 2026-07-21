package com.nikkiczh.kimiusage

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.nikkiczh.kimiusage.ui.DashboardApp
import com.nikkiczh.kimiusage.ui.DashboardViewModel
import com.nikkiczh.kimiusage.ui.theme.KimiUsageTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        /** 暗屏时的窗口亮度（0-1，0 为全黑）；屏幕保持常亮但看起来是暗的，不触发息屏/锁屏 */
        private const val DIM_BRIGHTNESS = 0.01f
    }

    private val viewModel: DashboardViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 看板场景：屏幕常亮（永不息屏），空闲时通过调暗窗口亮度实现「变暗」
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        // 用量无变化时调暗亮度，有变化时恢复正常亮度（相当于点亮）
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.screenDimmed.collect { dimmed ->
                    val attrs = window.attributes
                    attrs.screenBrightness = if (dimmed) {
                        DIM_BRIGHTNESS
                    } else {
                        WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    }
                    window.attributes = attrs
                }
            }
        }
        setContent {
            KimiUsageTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DashboardApp(viewModel)
                }
            }
        }
    }
}
