package com.bank.resilient.data.remote.dto

import com.bank.resilient.data.local.entity.TransactionEntity
import com.bank.resilient.domain.model.TransactionStatus
import com.google.gson.annotations.SerializedName
import java.math.BigDecimal
import java.util.UUID

// Objetos de transferência de dados (JSON) que espelham exatamente a API Ktor do backend
data class LoginRequestDto(val cpf: String, val password: String)

data class RefreshRequestDto(@SerializedName("refresh_token") val refreshToken: String)

data class TokenResponseDto(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("refresh_token") val refreshToken: String,
    @SerializedName("account_number") val accountNumber: String,
    @SerializedName("owner_name") val ownerName: String
)

data class BalanceResponseDto(
    @SerializedName("account_number") val accountNumber: String,
    @SerializedName("owner_name") val ownerName: String,
    val balance: String
)

data class TransferRequestDto(
    @SerializedName("destination_account") val destinationAccount: String,
    val amount: String
)

data class TransferResponseDto(
    @SerializedName("idempotency_key") val idempotencyKey: String,
    @SerializedName("destination_account") val destinationAccount: String? = null,
    val amount: String? = null,
    val status: String,
    @SerializedName("failure_reason") val failureReason: String? = null,
    @SerializedName("created_at") val createdAt: Long? = null
)

fun TransferResponseDto.toEntity(): TransactionEntity {
    return TransactionEntity(
        idempotencyKey = try {
            UUID.fromString(idempotencyKey)
        } catch (_: Exception) {
            UUID.randomUUID()
        },
        destinationAccount = destinationAccount ?: "",
        amount = amount?.toBigDecimalOrNull() ?: BigDecimal.ZERO,
        status = mapStatus(status),
        createdAt = createdAt ?: System.currentTimeMillis(),
        updatedAt = createdAt ?: System.currentTimeMillis(),
        failureReason = failureReason
    )
}

private fun mapStatus(s: String): TransactionStatus = when (s.uppercase()) {
    "COMPLETED" -> TransactionStatus.COMPLETED
    "PROCESSING" -> TransactionStatus.PROCESSING
    "FAILED" -> TransactionStatus.FAILED
    else -> TransactionStatus.PENDING_CONFIRMATION
}


