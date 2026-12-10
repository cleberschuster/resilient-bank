package com.bank.resilient.domain.model

import java.math.BigDecimal
import java.util.UUID

// Modelo de domínio puro (não depende de bibliotecas de banco ou rede)
data class Transaction(
    val idempotencyKey: UUID,          // Chave única que impede cobrança duplicada
    val destinationAccount: String,    // Conta de destino
    val amount: BigDecimal,            // BigDecimal garante precisão financeira exata
    val status: TransactionStatus,     // Estado atual da máquina de estados
    val createdAt: Long,               // Timestamp de criação
    val updatedAt: Long,               // Timestamp da última atualização
    val failureReason: String? = null  // Motivo legível caso falhe ou esteja aguardando rede
)

