package com.bank.resilient.presentation.transfer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.bank.resilient.domain.model.Transaction
import com.bank.resilient.domain.model.TransactionStatus
import com.bank.resilient.domain.repository.TransferRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

@HiltViewModel
class TransferViewModel @Inject constructor(
    private val repo: TransferRepository
) : ViewModel() {

    // Observa o banco local Room paginado de alta performance com Jetpack Paging 3
    val pagedTransactions: Flow<PagingData<Transaction>> = repo.observePagedTransactions()
        .cachedIn(viewModelScope)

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