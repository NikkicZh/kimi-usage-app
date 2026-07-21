package com.nikkiczh.kimiusage.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** device_authorization 接口响应（RFC 8628） */
@Serializable
data class DeviceCodeResponse(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_uri") val verificationUri: String,
    @SerialName("verification_uri_complete") val verificationUriComplete: String? = null,
    @SerialName("expires_in") val expiresIn: Long = 900,
    val interval: Long = 5,
)

/**
 * token 接口响应。
 * 注意：Kimi 的 token 端点在出错时也返回 HTTP 200，必须解析 body 中的 error 字段。
 */
@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("token_type") val tokenType: String? = null,
    @SerialName("expires_in") val expiresIn: Long = 0,
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
)
