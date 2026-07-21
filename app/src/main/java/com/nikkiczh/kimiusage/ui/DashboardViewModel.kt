package com.nikkiczh.kimiusage.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nikkiczh.kimiusage.api.UsageRepository
import com.nikkiczh.kimiusage.api.UsageSnapshot
import com.nikkiczh.kimiusage.auth.AuthException
import com.nikkiczh.kimiusage.auth.AuthRepository
import com.nikkiczh.kimiusage.auth.TokenStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant

/** 界面状态机 */
sealed interface UiState {
    /** 启动中：恢复本地凭据 */
    data object Loading : UiState

    /** 未登录 */
    data object SignedOut : UiState

    /** OAuth 进行中：等待用户在浏览器确认 */
    data class AwaitingConfirmation(
        val userCode: String,
        val verificationUri: String,
        val verificationUriComplete: String?,
    ) : UiState

    /** 已登录，展示用量看板 */
    data class Dashboard(
        val snapshot: UsageSnapshot,
        val updatedAt: Instant,
    ) : UiState

    /** 出错（网络等）；hasCredentials 表示是否仍持有凭据可重试 */
    data class Error(val message: String, val hasCredentials: Boolean) : UiState
}

class DashboardViewModel(app: Application) : AndroidViewModel(app) {

    companion object {
        /** 用量自动刷新间隔（与参考实现默认值一致：60 秒） */
        private const val REFRESH_INTERVAL_MS = 60_000L

        /** 屏幕变暗所需的连续无变化轮询次数（约 3 分钟无用量变化即暗屏） */
        private const val IDLE_POLLS_TO_DIM = 3
    }

    private val tokenStore = TokenStore(app)
    private val authRepository = AuthRepository(tokenStore)
    private val usageRepository = UsageRepository()

    private val _state = MutableStateFlow<UiState>(UiState.Loading)
    val state: StateFlow<UiState> = _state

    private val _screenDimmed = MutableStateFlow(false)

    /** 屏幕是否应进入暗屏：连续多次轮询用量无变化时为 true，用量一旦有变化立即恢复 */
    val screenDimmed: StateFlow<Boolean> = _screenDimmed

    /** 上一次成功拉取的用量签名（仅取真正的用量数值，不含时间字段） */
    private var lastUsageSignature: Pair<Long, Long>? = null

    /** 连续用量无变化的轮询次数 */
    private var idlePollCount = 0

    private var refreshJob: Job? = null
    private var loginJob: Job? = null

    init {
        viewModelScope.launch {
            if (tokenStore.hasCredentials()) {
                refreshUsage()
            } else {
                _state.value = UiState.SignedOut
            }
        }
    }

    /** 拉取一次用量，并（重新）启动 60 秒自动刷新循环 */
    fun refreshUsage() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            while (true) {
                try {
                    val token = authRepository.validAccessToken()
                    if (token == null) {
                        _state.value = UiState.SignedOut
                        return@launch
                    }
                    val snapshot = usageRepository.fetchUsage(token)
                    _state.value = UiState.Dashboard(snapshot, Instant.now())
                    updateScreenDim(snapshot)
                } catch (e: AuthException) {
                    if (e.fatal) {
                        // 凭据失效：清空回登录页
                        tokenStore.clear()
                        _state.value = UiState.SignedOut
                        return@launch
                    }
                    _state.value = UiState.Error(e.message ?: "认证失败", hasCredentials = true)
                } catch (e: Exception) {
                    _state.value = UiState.Error(e.message ?: "网络异常", hasCredentials = true)
                }
                delay(REFRESH_INTERVAL_MS)
            }
        }
    }

    /**
     * 根据本次快照更新暗屏状态：
     * 只对比真正的用量数值（周用量 + 窗口用量），不含 resetTime 等时间字段——
     * 否则时间字段每次都在变，屏幕会永远亮着。
     * 用量有变化（或首次拉取）→ 点亮；连续 [IDLE_POLLS_TO_DIM] 次无变化 → 暗屏。
     */
    private fun updateScreenDim(snapshot: UsageSnapshot) {
        val signature = snapshot.weeklyUsed to snapshot.windowUsed
        val last = lastUsageSignature
        lastUsageSignature = signature
        if (last == null || signature != last) {
            idlePollCount = 0
            _screenDimmed.value = false
        } else if (++idlePollCount >= IDLE_POLLS_TO_DIM) {
            _screenDimmed.value = true
        }
    }

    /** 开始 OAuth device-code 登录 */
    fun startOAuthLogin() {
        loginJob?.cancel()
        loginJob = viewModelScope.launch {
            try {
                val device = authRepository.requestDeviceCode()
                _state.value = UiState.AwaitingConfirmation(
                    userCode = device.userCode,
                    verificationUri = device.verificationUri,
                    verificationUriComplete = device.verificationUriComplete,
                )
                val token = authRepository.awaitToken(device)
                val access = token.accessToken
                    ?: throw AuthException("登录响应缺少 access_token")
                tokenStore.saveTokens(access, token.refreshToken, token.expiresIn)
                refreshUsage()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = UiState.SignedOut
            }
        }
    }

    /** 取消进行中的 OAuth 登录 */
    fun cancelLogin() {
        loginJob?.cancel()
        _state.value = UiState.SignedOut
    }

    /** 使用 API key（sk-...）登录 */
    fun loginWithApiKey(apiKey: String) {
        viewModelScope.launch {
            tokenStore.saveApiKey(apiKey.trim())
            refreshUsage()
        }
    }

    /** 退出登录：清除凭据 */
    fun signOut() {
        refreshJob?.cancel()
        loginJob?.cancel()
        viewModelScope.launch {
            tokenStore.clear()
            _state.value = UiState.SignedOut
        }
    }
}
