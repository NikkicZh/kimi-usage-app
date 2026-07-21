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
    }

    private val tokenStore = TokenStore(app)
    private val authRepository = AuthRepository(tokenStore)
    private val usageRepository = UsageRepository()

    private val _state = MutableStateFlow<UiState>(UiState.Loading)
    val state: StateFlow<UiState> = _state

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
