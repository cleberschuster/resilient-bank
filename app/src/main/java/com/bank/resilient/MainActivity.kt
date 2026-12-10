package com.bank.resilient

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.fragment.app.FragmentActivity
import com.bank.resilient.data.local.security.TokenManager
import com.bank.resilient.presentation.login.LoginScreen
import com.bank.resilient.presentation.transfer.TransferScreen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

// IMPORTANTE: Herda de FragmentActivity (e não ComponentActivity) porque a API
// oficial do BiometricPrompt exige uma FragmentActivity para exibir o diálogo biométrico.
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var tokenManager: TokenManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                // Verifica no cofre criptografado se o usuário já possui um Access Token salvo
                var isLoggedIn by remember { mutableStateOf(tokenManager.getAccessToken() != null) }

                if (isLoggedIn) {
                    // Se estiver logado, abre diretamente a tela de transferências
                    TransferScreen(
                        onLogout = {
                            tokenManager.clearTokens() // Limpa tokens ao sair
                            isLoggedIn = false
                        }
                    )
                } else {
                    // Caso contrário, exibe a tela de login
                    LoginScreen(onLoginSuccess = { isLoggedIn = true })
                }
            }
        }
    }
}
