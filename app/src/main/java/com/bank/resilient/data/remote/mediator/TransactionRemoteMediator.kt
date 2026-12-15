package com.bank.resilient.data.remote.mediator

import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import androidx.room.withTransaction
import com.bank.resilient.data.local.AppDatabase
import com.bank.resilient.data.local.entity.TransactionEntity
import com.bank.resilient.data.remote.BankApiService
import com.bank.resilient.domain.model.TransactionStatus
import java.io.IOException
import java.math.BigDecimal
import java.util.UUID

// RemoteMediator: Orquestrador da Google entre a API Backend e o banco local Room
@OptIn(ExperimentalPagingApi::class)
class TransactionRemoteMediator(
    private val db: AppDatabase,
    private val api: BankApiService
) : RemoteMediator<Int, TransactionEntity>() {

    override suspend fun load(
        loadType: LoadType,
        state: PagingState<Int, TransactionEntity>
    ): MediatorResult {
        return try {
            val page = when (loadType) {
                LoadType.REFRESH -> 1
                LoadType.PREPEND -> return MediatorResult.Success(endOfPaginationReached = true)
                LoadType.APPEND -> {
                    val lastItem = state.lastItemOrNull()
                    if (lastItem == null) {
                        1
                    } else {
                        (state.pages.size) + 1
                    }
                }
            }

            val response = api.getTransferHistory(page = page, size = state.config.pageSize)

            if (response.isSuccessful && response.body() != null) {
                val dtos = response.body()!!
                val endOfPaginationReached = dtos.isEmpty()

                db.withTransaction {
                    val entities = dtos.map { dto ->
                        TransactionEntity(
                            idempotencyKey = try {
                                UUID.fromString(dto.idempotencyKey)
                            } catch (_: Exception) {
                                UUID.randomUUID()
                            },
                            destinationAccount = dto.destinationAccount ?: "",
                            amount = dto.amount?.toBigDecimalOrNull() ?: BigDecimal.ZERO,
                            status = mapStatus(dto.status),
                            createdAt = dto.createdAt ?: System.currentTimeMillis(),
                            updatedAt = dto.createdAt ?: System.currentTimeMillis(),
                            failureReason = dto.failureReason
                        )
                    }
                    db.transactionDao().upsertAll(entities)
                }

                MediatorResult.Success(endOfPaginationReached = endOfPaginationReached)
            } else {
                MediatorResult.Success(endOfPaginationReached = true)
            }
        } catch (_: IOException) {
            // Se estiver sem internet ou o backend não responder, não trava o aplicativo!
            // O RemoteMediator avisa o Paging 3 para continuar exibindo os dados salvos no Room local.
            MediatorResult.Success(endOfPaginationReached = true)
        } catch (e: Exception) {
            MediatorResult.Error(e)
        }
    }

    private fun mapStatus(s: String): TransactionStatus = when (s.uppercase()) {
        "COMPLETED" -> TransactionStatus.COMPLETED
        "PROCESSING" -> TransactionStatus.PROCESSING
        "FAILED" -> TransactionStatus.FAILED
        else -> TransactionStatus.PENDING_CONFIRMATION
    }
}
