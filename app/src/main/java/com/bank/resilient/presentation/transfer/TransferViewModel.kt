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
    var balanceText by mutableStateOf("Carregando...")
    var accountText by mutableStateOf("")
    var statusMessage by mutableStateOf<String?>(null)
    var isSubmitting by mutableStateOf(false)

    init {
        refreshBalance() // Força a reconciliação e atualização de saldo no arranque do app

        // Observa o fluxo de transações: se o WorkManager concluir uma reconciliação em background,
        // atualiza o saldo da conta automaticamente.
        viewModelScope.launch {
            var previousHasPending = false
            repo.observeTransactions().collect { list ->
                val hasPending = list.any {
                    it.status == TransactionStatus.CREATED ||
                            it.status == TransactionStatus.PENDING_CONFIRMATION ||
                            it.status == TransactionStatus.PROCESSING
                }
                if (previousHasPending && !hasPending) {
                    refreshBalance()
                }
                previousHasPending = hasPending
            }
        }
    }

    fun refreshBalance() {
        viewModelScope.launch {
            // Tenta reconciliar qualquer pendência acumulada em 1º plano imediatamente!
            // Isso ignora o timer de Backoff Exponencial do WorkManager quando o usuário abre o app.
            repo.reconcilePendingTransactions()
            // Sincroniza o histórico inicial do backend para popular a SSOT local (Room)
            repo.syncInitialHistory()
            repo.fetchAccountBalance().onSuccess { (acc, bal) ->
                accountText = acc
                balanceText = "R$ $bal"
            }
        }
    }

    fun executeTransfer(onSuccess: () -> Unit = {}) {
        val parsed = amount.toBigDecimalOrNull() ?: return
        if (parsed <= BigDecimal.ZERO || isSubmitting) return

        viewModelScope.launch {
            isSubmitting = true
            statusMessage = null
            repo.initiateTransfer(destAccount, parsed).fold(
                onSuccess = { tx ->
                    isSubmitting = false
                    statusMessage = if (tx.status == TransactionStatus.PENDING_CONFIRMATION) {
                        "⚠️ Conexão caiu! WorkManager agendado para reconciliar."
                    } else {
                        "✅ Transferência efetivada!"
                    }
                    refreshBalance()
                    onSuccess()
                },
                onFailure = {
                    isSubmitting = false
                    statusMessage = "❌ ${it.message}"
                }
            )
        }
    }
}