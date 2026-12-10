package com.bank.resilient.presentation.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

// Encapsula a chamada ao diálogo nativo de Biometria / PIN do Android
class BiometricAuthHelper(private val activity: FragmentActivity) {

    fun authenticate(onSuccess: () -> Unit, onError: (String) -> Unit) {
        // Aceita biometria forte (digital/facial) OU senha/PIN do aparelho como fallback
        val authenticators = BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        val manager = BiometricManager.from(activity)

        if (manager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS) {
            val prompt = BiometricPrompt(
                activity,
                ContextCompat.getMainExecutor(activity),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onSuccess() // Autorizado! Libera o disparo da transferência
                    }

                    override fun onAuthenticationError(code: Int, err: CharSequence) {
                        onError(err.toString())
                    }
                }
            )

            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Autorizar Transferência")
                .setSubtitle("Confirme sua identidade para efetivar a transação")
                .setAllowedAuthenticators(authenticators)
                .build()

            prompt.authenticate(info)
        } else {
            onError("Configure uma senha ou biometria nas configurações do aparelho/emulador.")
        }
    }
}
