package com.bank.resilient.presentation.transfer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bank.resilient.domain.model.Transaction
import com.bank.resilient.domain.model.TransactionStatus
import com.bank.resilient.domain.repository.TransferRepository
import com.bank.resilient.presentation.security.BiometricAuthHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

@HiltViewModel
class TransferViewModel @Inject constructor(
    private val repo: TransferRepository
) : ViewModel() {

    // Observa o banco local Room em tempo real; qualquer mudança do WorkManager reflete aqui
    val transactions: StateFlow<List<Transaction>> = repo.observeTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    var destAccount by mutableStateOf("20002-2") // Conta destino cadastrada no PostgreSQL
    var amount by mutableStateOf("150.00")
    var simulateNetworkDrop by mutableStateOf(false) // Chave para testar queda de rede ao vivo
    var balanceText by mutableStateOf("Carregando...")
    var accountText by mutableStateOf("")
    var statusMessage by mutableStateOf<String?>(null)
    var isSubmitting by mutableStateOf(false)

    init {
        refreshBalance()
        // Sempre que o WorkManager reconciliar uma transação para COMPLETED, atualiza o saldo!
        viewModelScope.launch {
            transactions.collect { list ->
                if (list.any { it.status == TransactionStatus.COMPLETED }) {
                    refreshBalance()
                }
            }
        }
    }

    fun refreshBalance() {
        viewModelScope.launch {
            repo.fetchAccountBalance().onSuccess { (acc, bal) ->
                accountText = acc
                balanceText = "R$ $bal"
            }
        }
    }

    fun executeTransfer() {
        val parsed = amount.toBigDecimalOrNull() ?: return
        if (parsed <= BigDecimal.ZERO || isSubmitting) return

        viewModelScope.launch {
            isSubmitting = true
            statusMessage = null
            repo.initiateTransfer(destAccount, parsed, simulateNetworkDrop).fold(
                onSuccess = { tx ->
                    isSubmitting = false
                    statusMessage = if (tx.status == TransactionStatus.PENDING_CONFIRMATION) {
                        "⚠️ Conexão caiu! WorkManager agendado para reconciliar."
                    } else {
                        "✅ Transferência efetivada!"
                    }
                    refreshBalance()
                },
                onFailure = {
                    isSubmitting = false
                    statusMessage = "❌ ${it.message}"
                }
            )
        }
    }
}