package com.bank.resilient.data.local.security

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * TokenManager: Cofre criptografado de alta segurança para tokens JWT de autenticação.
 * Utiliza o Android Keystore protegido por Hardware (AES-256-GCM e AES-256-SIV) com tratamento
 * contra exceções de corrupção de chaves.
 */
@Singleton
open class TokenManager @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val masterKey by lazy {
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
    }

    // Cofre criptografado exclusivo para armazenar Access Token e Refresh Token JWT
    private val prefs by lazy {
        try {
            createEncryptedPrefs()
        } catch (_: Exception) {
            // Em cenários raros de corrupção do Android Keystore (ex: restauração de backup do SO),
            // limpa as preferências corrompidas e recria o cofre com segurança sem crashar o app.
            context.getSharedPreferences("secure_bank_tokens", Context.MODE_PRIVATE).edit().clear().apply()
            createEncryptedPrefs()
        }
    }

    private fun createEncryptedPrefs() = EncryptedSharedPreferences.create(
        context,
        "secure_bank_tokens",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    open fun saveSession(accessToken: String, refreshToken: String, accountNumber: String) {
        prefs.edit()
            .putString("access_token", accessToken)
            .putString("refresh_token", refreshToken)
            .putString("account_number", accountNumber)
            .apply()
    }

    open fun getAccessToken(): String? = prefs.getString("access_token", null)
    open fun getRefreshToken(): String? = prefs.getString("refresh_token", null)
    open fun getAccountNumber(): String = prefs.getString("account_number", "") ?: ""
    open fun clearTokens() = prefs.edit().clear().apply()
}
