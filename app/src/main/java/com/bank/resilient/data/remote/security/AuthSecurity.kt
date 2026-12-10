package com.bank.resilient.data.remote.security

import com.bank.resilient.data.local.security.TokenManager
import com.bank.resilient.data.remote.BankApiService
import com.bank.resilient.data.remote.dto.RefreshRequestDto
import kotlinx.coroutines.runBlocking
import okhttp3.*
import javax.inject.Inject
import javax.inject.Provider

// 1. Interceptor: Injeta automaticamente o "Authorization: Bearer <token>" em toda chamada
class AuthInterceptor @Inject constructor(
    private val tokenManager: TokenManager
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        // Não envia token nas rotas públicas de login e refresh
        if (req.url.encodedPath.contains("/v1/auth/")) {
            return chain.proceed(req)
        }

        val token = tokenManager.getAccessToken()
        val authReq = if (!token.isNullOrBlank()) {
            req.newBuilder().header("Authorization", "Bearer $token").build()
        } else req

        return chain.proceed(authReq)
    }
}

// 2. Authenticator: Se o Access Token expirar (HTTP 401), renova silenciosamente usando o Refresh Token.
// Crucial para que o WorkManager consiga reconciliar transações horas depois com o app fechado!
class TokenAuthenticator @Inject constructor(
    private val tokenManager: TokenManager,
    private val apiProvider: Provider<BankApiService> // Provider evita dependência circular no Hilt
) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        val refreshToken = tokenManager.getRefreshToken() ?: return null

        // Solicita novo par de tokens de forma síncrona dentro da thread de rede do OkHttp
        val refreshRes = runBlocking {
            try {
                apiProvider.get().refreshToken(RefreshRequestDto(refreshToken))
            } catch (e: Exception) {
                null
            }
        }

        return if (refreshRes != null && refreshRes.isSuccessful && refreshRes.body() != null) {
            val body = refreshRes.body()!!
            tokenManager.saveSession(body.accessToken, body.refreshToken, tokenManager.getAccountNumber())
            // Refaz a requisição original que havia falhado com o novo Access Token
            response.request.newBuilder()
                .header("Authorization", "Bearer ${body.accessToken}")
                .build()
        } else {
            // Se o próprio Refresh Token expirou, limpa a sessão
            tokenManager.clearTokens()
            null
        }
    }
}
