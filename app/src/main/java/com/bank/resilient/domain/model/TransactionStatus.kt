package com.bank.resilient.domain.model

// Representa todos os estados possíveis do ciclo de vida de uma transferência
enum class TransactionStatus {
    CREATED,              // Autorizada por biometria e salva no Room, aguardando envio HTTP
    PENDING_CONFIRMATION, // Enviada, mas a rede caiu antes da resposta HTTP (exige reconciliação)
    PROCESSING,           // O servidor recebeu a requisição e está processando
    COMPLETED,            // Efetivada com sucesso no PostgreSQL do banco
    FAILED                // Recusada (ex: saldo insuficiente) ou bloqueada por falha de SSL
}
