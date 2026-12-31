package com.bank.resilient.domain.repository

import androidx.paging.PagingData
import com.bank.resilient.domain.model.Transaction
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal

// Contrato da camada de dados: a UI e o WorkManager conversam apenas com esta interface
interface TransferRepository {
    // Fluxo reativo do extrato local: atualiza a tela automaticamente quando o banco muda
    fun observeTransactions(): Flow<List<Transaction>>

    // Fluxo paginado de alta performance com Jetpack Paging 3
    fun observePagedTransactions(): Flow<PagingData<Transaction>>

    // Autentica o usuário e salva os tokens JWT
    suspend fun login(cpf: String, password: String): Result<Unit>

    // Busca número da conta e saldo atualizado no servidor
    suspend fun fetchAccountBalance(): Result<Pair<String, String>>

    // Inicia uma transferência com persistência local prévia e envio resiliente
    suspend fun initiateTransfer(
        destinationAccount: String,
        amount: BigDecimal
    ): Result<Transaction>

    // Varre transações pendentes e consulta o servidor para reconciliar o desfecho real
    suspend fun reconcilePendingTransactions(): Result<Unit>

    // Sincroniza o histórico de transações inicial do servidor para popular o Room local (SSOT)
    suspend fun syncInitialHistory(): Result<Unit>
}
