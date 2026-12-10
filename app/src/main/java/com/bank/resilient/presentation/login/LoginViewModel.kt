package com.bank.resilient.presentation.login

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bank.resilient.domain.repository.TransferRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val repo: TransferRepository
) : ViewModel() {
    // Valores pré-preenchidos correspondentes à conta inicial do banco PostgreSQL
    var cpf by mutableStateOf("11122233344")
    var password by mutableStateOf("123456")
    var isLoading by mutableStateOf(false)
    var errorMsg by mutableStateOf<String?>(null)

    fun doLogin(onSuccess: () -> Unit) {
        viewModelScope.launch {
            isLoading = true
            errorMsg = null
            repo.login(cpf, password).fold(
                onSuccess = {
                    isLoading = false
                    onSuccess()
                },
                onFailure = {
                    isLoading = false
                    errorMsg = it.message
                }
            )
        }
    }
}