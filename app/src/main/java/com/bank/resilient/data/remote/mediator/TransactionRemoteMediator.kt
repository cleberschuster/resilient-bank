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

/**
 * TransactionRemoteMediator: Orquestrador oficial do Jetpack Paging 3 (Padrão Google).
 * Atua como ponte inteligente entre a API Backend (Nuvem) e o Banco Local Room (Cache Offline-First).
 * Quando o usuário rola o extrato até o fim, ele busca automaticamente a próxima página na rede
 * e a persiste localmente sem duplicar dados.
 */
@OptIn(ExperimentalPagingApi::class)
class TransactionRemoteMediator(
    private val db: AppDatabase,
    private val api: BankApiService
) : RemoteMediator<Int, TransactionEntity>() {

    /**
     * Método chamado pelo Paging 3 sempre que mais dados precisam ser carregados.
     * @param loadType Define o gatilho: REFRESH (recarregar do início), PREPEND (itens no topo) ou APPEND (próxima página no fim).
     * @param state Estado atual da paginação (tamanho da página, último item carregado, etc.).
     */
    override suspend fun load(
        loadType: LoadType,
        state: PagingState<Int, TransactionEntity>
    ): MediatorResult {
        return try {
            // 1. Determina o número da página a ser solicitada com base no tipo de carregamento
            val page = when (loadType) {
                LoadType.REFRESH -> 1 // Recarregamento completo (página 1)
                LoadType.PREPEND -> return MediatorResult.Success(endOfPaginationReached = true) // Não usamos prepend
                LoadType.APPEND -> {
                    // Se chegou ao fim da lista atual, calcula a próxima página com base nas páginas já carregadas
                    val lastItem = state.lastItemOrNull()
                    if (lastItem == null) {
                        1
                    } else {
                        (state.pages.size) + 1
                    }
                }
            }

            // 2. Faz a chamada HTTP paginada para o backend (ex: page=2, size=20)
            val response = api.getTransferHistory(page = page, size = state.config.pageSize)

            if (response.isSuccessful && response.body() != null) {
                val dtos = response.body()!!
                // Se a lista vier vazia, significa que o servidor não tem mais registros (fim da paginação)
                val endOfPaginationReached = dtos.isEmpty()

                // 3. Executa a gravação no banco local dentro de uma transação atômica do Room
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
                    // Gravação em lote com substituição automática em caso de duplicidade (@Insert(OnConflictStrategy.REPLACE))
                    db.transactionDao().upsertAll(entities)
                }

                // Retorna sucesso informando se a paginação chegou ao fim ou não
                MediatorResult.Success(endOfPaginationReached = endOfPaginationReached)
            } else {
                MediatorResult.Success(endOfPaginationReached = true)
            }
        } catch (_: IOException) {
            // RESILIÊNCIA OFFLINE: Se estiver sem internet ou o backend estiver fora do ar,
            // o RemoteMediator intercepta o erro de rede e retorna sucesso.
            // Isso permite que o Paging 3 continue exibindo perfeitamente os dados já salvos no Room local.
            MediatorResult.Success(endOfPaginationReached = true)
        } catch (e: Exception) {
            MediatorResult.Error(e)
        }
    }

    /**
     * Mapeia os status textuais vindos da API para o enum de domínio da aplicação.
     */
    private fun mapStatus(s: String): TransactionStatus = when (s.uppercase()) {
        "COMPLETED" -> TransactionStatus.COMPLETED
        "PROCESSING" -> TransactionStatus.PROCESSING
        "FAILED" -> TransactionStatus.FAILED
        else -> TransactionStatus.PENDING_CONFIRMATION
    }
}
