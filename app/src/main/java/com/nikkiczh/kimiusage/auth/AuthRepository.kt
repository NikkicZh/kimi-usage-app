package com.nikkiczh.kimiusage.auth

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 认证失败异常；fatal=true 表示凭据已失效，需要重新登录 */
class AuthException(message: String, val fatal: Boolean = false) : IOException(message)

/**
 * Kimi OAuth device-code 登录与 token 管理。
 * 流程与官方 kimi-cli / 参考实现 Kayuii/kimi-usage 一致。
 */
class AuthRepository(private val tokenStore: TokenStore) {

    companion object {
        private const val AUTH_BASE = "https://auth.kimi.com"

        /** kimi-cli 官方 client_id（与参考实现相同） */
        private const val CLIENT_ID = "17e5f671-d194-4dfb-9706-5516cb48c098"
        private const val GRANT_DEVICE_CODE = "urn:ietf:params:oauth:grant-type:device_code"

        /** token 剩余有效期不足该秒数时提前刷新（参考实现为 300 秒） */
        private const val REFRESH_THRESHOLD_SEC = 300L

        /** device code 轮询的硬上限（15 分钟） */
        private const val DEVICE_POLL_DEADLINE_SEC = 900L
    }

    private val client = OkHttpClient.Builder()
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    /** 构造 Kimi 要求的 X-Msh-* 请求头 */
    private suspend fun Request.Builder.kimiHeaders(): Request.Builder {
        header("Content-Type", "application/x-www-form-urlencoded")
        header("Accept", "application/json")
        header("X-Msh-Platform", "kimi-usage-android")
        header("X-Msh-Version", "0.1.0")
        header("X-Msh-Device-Name", Build.MODEL)
        header("X-Msh-Device-Model", "${Build.MANUFACTURER} ${Build.MODEL}")
        header("X-Msh-Device-Id", tokenStore.deviceId())
        return this
    }

    /** 第一步：请求 device code，展示给用户去浏览器确认 */
    suspend fun requestDeviceCode(): DeviceCodeResponse = withContext(Dispatchers.IO) {
        val body = FormBody.Builder().add("client_id", CLIENT_ID).build()
        val request = Request.Builder()
            .url("$AUTH_BASE/api/oauth/device_authorization")
            .post(body)
            .kimiHeaders()
            .build()
        client.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw AuthException("请求 device code 失败：HTTP ${resp.code}")
            json.decodeFromString<DeviceCodeResponse>(text)
        }
    }

    /**
     * 第二步：轮询等待用户在浏览器完成确认。
     * 挂起直到拿到 token、用户拒绝或超时。
     */
    suspend fun awaitToken(device: DeviceCodeResponse): TokenResponse = withContext(Dispatchers.IO) {
        val intervalMs = maxOf(5L, device.interval) * 1000
        val deadlineMs = System.currentTimeMillis() +
            minOf(device.expiresIn, DEVICE_POLL_DEADLINE_SEC) * 1000
        val deviceId = tokenStore.deviceId()

        while (System.currentTimeMillis() < deadlineMs) {
            delay(intervalMs)
            val resp = try {
                pollTokenOnce(device.deviceCode, deviceId)
            } catch (e: IOException) {
                // 轮询期间的网络异常不中断，等待下一轮（与参考实现一致）
                continue
            }
            when (resp.error) {
                null -> return@withContext resp
                // 用户尚未确认 / 服务器要求放慢：继续等
                "authorization_pending", "slow_down" -> Unit
                // 其他错误（expired_token、access_denied 等）：终止
                else -> throw AuthException(
                    "登录失败：${resp.error} ${resp.errorDescription.orEmpty()}".trim()
                )
            }
        }
        throw AuthException("登录超时，device code 已过期，请重试")
    }

    private fun pollTokenOnce(deviceCode: String, deviceId: String): TokenResponse {
        val body = FormBody.Builder()
            .add("client_id", CLIENT_ID)
            .add("device_code", deviceCode)
            .add("grant_type", GRANT_DEVICE_CODE)
            .build()
        val request = Request.Builder()
            .url("$AUTH_BASE/api/oauth/token")
            .post(body)
            // 同步上下文，直接内联 X-Msh-* 头
            .apply {
                header("Content-Type", "application/x-www-form-urlencoded")
                header("Accept", "application/json")
                header("X-Msh-Platform", "kimi-usage-android")
                header("X-Msh-Version", "0.1.0")
                header("X-Msh-Device-Name", Build.MODEL)
                header("X-Msh-Device-Model", "${Build.MANUFACTURER} ${Build.MODEL}")
                header("X-Msh-Device-Id", deviceId)
            }
            .build()
        return client.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            // token 端点出错也返回 200，以 body 为准
            json.decodeFromString<TokenResponse>(text)
        }
    }

    /** 刷新 access token；refresh_token 会轮换，需持久化新值。401/403 表示凭据失效 */
    suspend fun refreshAccessToken(refreshToken: String): TokenResponse = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("client_id", CLIENT_ID)
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .build()
        val request = Request.Builder()
            .url("$AUTH_BASE/api/oauth/token")
            .post(body)
            .kimiHeaders()
            .build()
        client.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code == 401 || resp.code == 403) {
                throw AuthException("refresh_token 已失效，请重新登录", fatal = true)
            }
            if (!resp.isSuccessful) throw AuthException("刷新 token 失败：HTTP ${resp.code}")
            val parsed = json.decodeFromString<TokenResponse>(text)
            if (parsed.error != null) {
                throw AuthException("刷新 token 失败：${parsed.error}", fatal = true)
            }
            parsed
        }
    }

    /**
     * 获取一个可用的 access token：
     * 优先 OAuth（临期自动刷新），无 OAuth 时回退 API key。
     * 返回 null 表示没有任何凭据。
     */
    suspend fun validAccessToken(): String? {
        val access = tokenStore.accessToken()
        if (access != null) {
            val expiresAt = tokenStore.expiresAt()
            val nowSec = System.currentTimeMillis() / 1000
            // expiresAt == 0 视为永不过期
            if (expiresAt == 0L || expiresAt - nowSec > REFRESH_THRESHOLD_SEC) return access

            val refresh = tokenStore.refreshToken()
                ?: throw AuthException("缺少 refresh_token，请重新登录", fatal = true)
            return try {
                val resp = refreshAccessToken(refresh)
                val newAccess = resp.accessToken
                    ?: throw AuthException("刷新响应缺少 access_token", fatal = true)
                // 响应缺 refresh_token 时沿用旧值（轮换是可选的）
                tokenStore.saveTokens(newAccess, resp.refreshToken, resp.expiresIn)
                newAccess
            } catch (e: AuthException) {
                if (e.fatal) tokenStore.clear()
                throw e
            }
        }
        // 无 OAuth，回退 API key（无过期概念）
        return tokenStore.apiKey()
    }
}
