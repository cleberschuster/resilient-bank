package com.bank.resilient.data.local.dao

import androidx.paging.PagingSource
import androidx.room.*
import com.bank.resilient.data.local.entity.TransactionEntity
import com.bank.resilient.domain.model.TransactionStatus
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Dao
interface TransactionDao {
    // Insere ou atualiza a transação no disco antes mesmo de tentar chamar a rede
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(transaction: TransactionEntity)

    // Insere ou atualiza uma lista de transações retornadas pelo RemoteMediator
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(transactions: List<TransactionEntity>)

    // Retorna os 50 registros mais recentes em tempo real para evitar sobrecarga de memória na UI
    @Query("SELECT * FROM transactions ORDER BY createdAt DESC LIMIT 50")
    fun observeAll(): Flow<List<TransactionEntity>>

    // Retorna a fonte de dados paginada para o Jetpack Paging 3
    @Query("SELECT * FROM transactions ORDER BY createdAt DESC")
    fun observePaged(): PagingSource<Int, TransactionEntity>

    // Busca todas as transações que ficaram presas por falta de rede para o WorkManager reconciliar
    @Query("SELECT * FROM transactions WHERE status IN (:statuses)")
    suspend fun getTransactionsByStatuses(statuses: List<TransactionStatus>): List<TransactionEntity>

    // Atualiza o estado da transação e o horário da modificação
    @Query("UPDATE transactions SET status = :status, updatedAt = :updatedAt, failureReason = :reason WHERE idempotencyKey = :key")
    suspend fun updateStatus(
        key: UUID,
        status: TransactionStatus,
        updatedAt: Long = System.currentTimeMillis(),
        reason: String? = null
    ): Int

    // Deleta do disco local transações concluídas ou falhas mais antigas que o tempo limite (ex: 30 dias)
    @Query("DELETE FROM transactions WHERE status IN ('COMPLETED', 'FAILED') AND createdAt < :cutoffTimestamp")
    suspend fun pruneOldTransactions(cutoffTimestamp: Long): Int

    // Trava de segurança: limita a quantidade total de transações concluídas armazenadas localmente no Room (ex: max 100)
    @Query("DELETE FROM transactions WHERE status IN ('COMPLETED', 'FAILED') AND idempotencyKey NOT IN (SELECT idempotencyKey FROM transactions ORDER BY createdAt DESC LIMIT :maxKeepCount)")
    suspend fun pruneExcessTransactions(maxKeepCount: Int = 100): Int
}
