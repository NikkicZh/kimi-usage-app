package com.nikkiczh.kimiusage.auth

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.util.UUID

private val Context.authDataStore by preferencesDataStore(name = "kimi_auth")

/**
 * 凭据存储（OAuth token / API key）。
 * 存放在应用私有 DataStore 中，绝不写入配置文件或日志。
 */
class TokenStore(private val context: Context) {

    private object Keys {
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val EXPIRES_AT = longPreferencesKey("expires_at_epoch_sec")
        val API_KEY = stringPreferencesKey("api_key")
        val DEVICE_ID = stringPreferencesKey("device_id")
    }

    /** 设备唯一 ID，用于 OAuth 请求头 X-Msh-Device-Id，首次生成后保持不变 */
    suspend fun deviceId(): String {
        val prefs = context.authDataStore.data.first()
        prefs[Keys.DEVICE_ID]?.let { return it }
        val id = UUID.randomUUID().toString()
        context.authDataStore.edit { it[Keys.DEVICE_ID] = id }
        return id
    }

    suspend fun saveTokens(accessToken: String, refreshToken: String?, expiresInSec: Long) {
        context.authDataStore.edit { prefs ->
            prefs[Keys.ACCESS_TOKEN] = accessToken
            if (refreshToken != null) prefs[Keys.REFRESH_TOKEN] = refreshToken
            // expires_in 为 0 时视为永不过期（与参考实现一致）
            prefs[Keys.EXPIRES_AT] =
                if (expiresInSec > 0) System.currentTimeMillis() / 1000 + expiresInSec else 0L
        }
    }

    suspend fun saveApiKey(apiKey: String) {
        context.authDataStore.edit { it[Keys.API_KEY] = apiKey }
    }

    suspend fun apiKey(): String? = context.authDataStore.data.first()[Keys.API_KEY]

    suspend fun accessToken(): String? = context.authDataStore.data.first()[Keys.ACCESS_TOKEN]

    suspend fun refreshToken(): String? = context.authDataStore.data.first()[Keys.REFRESH_TOKEN]

    /** access token 过期的 epoch 秒；0 表示永不过期 */
    suspend fun expiresAt(): Long = context.authDataStore.data.first()[Keys.EXPIRES_AT] ?: 0L

    /** 是否有任何可用凭据 */
    suspend fun hasCredentials(): Boolean =
        accessToken() != null || apiKey() != null

    /** 清除全部凭据（退出登录 / 凭据失效时调用） */
    suspend fun clear() {
        context.authDataStore.edit { prefs ->
            prefs.remove(Keys.ACCESS_TOKEN)
            prefs.remove(Keys.REFRESH_TOKEN)
            prefs.remove(Keys.EXPIRES_AT)
            prefs.remove(Keys.API_KEY)
        }
    }
}
