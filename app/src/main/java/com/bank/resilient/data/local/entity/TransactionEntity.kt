package com.bank.resilient.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.bank.resilient.domain.model.Transaction
import com.bank.resilient.domain.model.TransactionStatus
import java.math.BigDecimal
import java.util.UUID

// Tabela física no banco SQLCipher. A idempotencyKey é a chave primária (impede duplicatas locais)
@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey val idempotencyKey: UUID,
    val destinationAccount: String,
    val amount: BigDecimal,
    val status: TransactionStatus,
    val createdAt: Long,
    val updatedAt: Long,
    val failureReason: String? = null
) {
    // Converte a entidade de banco para o modelo limpo da camada de domínio
    fun toDomain() = Transaction(
        idempotencyKey = idempotencyKey,
        destinationAccount = destinationAccount,
        amount = amount,
        status = status,
        createdAt = createdAt,
        updatedAt = updatedAt,
        failureReason = failureReason
    )
}

