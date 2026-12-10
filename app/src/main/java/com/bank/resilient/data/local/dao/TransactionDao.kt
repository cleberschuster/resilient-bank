package com.bank.resilient.data.local.dao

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

    // Retorna um Flow reativo: sempre que um registro muda, a UI recebe a nova lista na hora
    @Query("SELECT * FROM transactions ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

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
}
