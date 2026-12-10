package com.bank.resilient.data.local.security

import android.content.Context
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DatabasePassphraseManager @Inject constructor(
    @ApplicationContext context: Context
) {
    // Cria ou recupera a chave mestra AES-256 protegida pelo hardware (Android Keystore)
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    // Arquivo de preferências onde tanto as chaves quanto os valores são criptografados
    private val encryptedPrefs = EncryptedSharedPreferences.create(
        context,
        "secure_bank_db_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    // Retorna a senha de 256 bits do SQLCipher (gera uma nova aleatória no primeiro uso)
    fun getPassphrase(): ByteArray {
        val existing = encryptedPrefs.getString(KEY_DB_PASSPHRASE, null)
        if (existing != null) {
            return Base64.decode(existing, Base64.NO_WRAP)
        }

        // Gera 32 bytes (256 bits) criptograficamente seguros
        val randomBytes = ByteArray(32)
        SecureRandom().nextBytes(randomBytes)

        // Salva no cofre criptografado para reabrir o banco nas próximas execuções
        val encoded = Base64.encodeToString(randomBytes, Base64.NO_WRAP)
        encryptedPrefs.edit().putString(KEY_DB_PASSPHRASE, encoded).apply()
        return randomBytes
    }

    companion object {
        private const val KEY_DB_PASSPHRASE = "sqlcipher_passphrase_v1"
    }
}
