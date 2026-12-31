package com.bank.resilient.data.local.dao

import androidx.paging.PagingSource
import androidx.room.*
import com.bank.resilient.data.local.entity.TransactionEntity
import com.bank.resilient.data.remote.dto.TransferResponseDto
import com.bank.resilient.data.remote.dto.toEntity
import com.bank.resilient.domain.model.TransactionStatus
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * TransactionDao: Interface de acesso aos dados locais (Room + SQLCipher).
 * Opera como a "Fonte Única da Verdade" (Single Source of Truth) do aplicativo,
 * garantindo persistência criptografada, suporte a paginação (Paging 3) e expurgo de dados.
 */
@Dao
interface TransactionDao {

    /**
     * Insere ou atualiza uma transação única no disco local (com OnConflictStrategy.REPLACE).
     * Usado no momento em que o usuário inicia uma transferência.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(transaction: TransactionEntity)

    /**
     * Insere ou atualiza uma lista em lote de transações (usado pelo TransactionRemoteMediator
     * ao carregar páginas vindas do backend).
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(transactions: List<TransactionEntity>)

    /**
     * Retorna os 50 registros mais recentes em tempo real via Flow (reativo).
     */
    @Query("SELECT * FROM transactions ORDER BY createdAt DESC LIMIT 50")
    fun observeAll(): Flow<List<TransactionEntity>>

    /**
     * Retorna a fonte de dados paginada PagingSource para o Jetpack Paging 3.
     */
    @Query("SELECT * FROM transactions ORDER BY createdAt DESC")
    fun observePaged(): PagingSource<Int, TransactionEntity>

    /**
     * Busca todas as transações que ficaram em estados pendentes/incertos
     * para que o ReconciliationWorker realize a reconciliação automática.
     *
     * GARANTIA CRÍTICA FIFO (First-In, First-Out):
     * Inclui obrigatoriamente 'ORDER BY createdAt ASC' para que a reconciliação
     * processe sempre a transação mais antiga PRIMEIRO, preservando a consistência
     * do saldo contábil e a ordem causal dos lançamentos.
     */
    @Query("SELECT * FROM transactions WHERE status IN (:statuses) ORDER BY createdAt ASC")
    suspend fun getTransactionsByStatuses(statuses: List<TransactionStatus>): List<TransactionEntity>

    /**
     * Atualiza o status, o timestamp de modificação e o motivo de falha de uma transação específica via UUID (idempotencyKey).
     * Inclui guarda de concorrência (AND status NOT IN ('COMPLETED', 'FAILED')) para garantir que
     * estados finais nunca sejam sobrescritos por processos lentos ou concorrentes em segundo plano.
     */
    @Query("""
        UPDATE transactions 
        SET status = :status, updatedAt = :updatedAt, failureReason = :reason 
        WHERE idempotencyKey = :key 
          AND status NOT IN ('COMPLETED', 'FAILED')
    """)
    suspend fun updateStatus(
        key: UUID,
        status: TransactionStatus,
        updatedAt: Long = System.currentTimeMillis(),
        reason: String? = null
    ): Int

    /**
     * Expurgo por tempo: Remove do disco local transações concluídas ou falhas mais antigas que 30 dias.
     * Transações pendentes nunca são afetadas por esta regra.
     */
    @Query("DELETE FROM transactions WHERE status IN ('COMPLETED', 'FAILED') AND createdAt < :cutoffTimestamp")
    suspend fun pruneOldTransactions(cutoffTimestamp: Long): Int

    /**
     * Expurgo por volume (Trava de Teto): Garante que o Room local mantenha no máximo
     * os N registros mais recentes (ex: padrão 100 itens), removendo os excedentes antigos.
     */
    @Query("DELETE FROM transactions WHERE status IN ('COMPLETED', 'FAILED') AND idempotencyKey NOT IN (SELECT idempotencyKey FROM transactions ORDER BY createdAt DESC LIMIT :maxKeepCount)")
    suspend fun pruneExcessTransactions(maxKeepCount: Int = 100): Int

    /**
     * Busca um lote de transações existentes pelas chaves de idempotência.
     */
    @Query("SELECT * FROM transactions WHERE idempotencyKey IN (:keys)")
    suspend fun getTransactionsByKeys(keys: List<UUID>): List<TransactionEntity>
}

/**
 * Insere ou atualiza um lote de DTOs salvaguardando a data de criação (`createdAt`).
 * Se a transação já existir localmente ou o backend trouxer `created_at`, preserva a data original.
 */
suspend fun TransactionDao.upsertSmart(dtos: List<TransferResponseDto>) {
    if (dtos.isEmpty()) return
    val keys = dtos.mapNotNull {
        try { UUID.fromString(it.idempotencyKey) } catch (_: Exception) { null }
    }
    val existingMap = getTransactionsByKeys(keys).associateBy { it.idempotencyKey }

    val entities = dtos.map { dto ->
        val key = try { UUID.fromString(dto.idempotencyKey) } catch (_: Exception) { null }
        val existing = key?.let { existingMap[it] }
        dto.toEntity(existingCreatedAt = existing?.createdAt)
    }
    upsertAll(entities)
}
