package com.bank.resilient.data.repository

import com.bank.resilient.data.local.dao.TransactionDao
import com.bank.resilient.data.local.entity.TransactionEntity
import com.bank.resilient.data.local.security.TokenManager
import com.bank.resilient.data.remote.BankApiService
import com.bank.resilient.data.remote.dto.LoginRequestDto
import com.bank.resilient.data.remote.dto.TransferRequestDto
import com.bank.resilient.data.worker.ReconciliationScheduler
import com.bank.resilient.domain.model.Transaction
import com.bank.resilient.domain.model.TransactionStatus
import com.bank.resilient.domain.repository.TransferRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import androidx.paging.ExperimentalPagingApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.bank.resilient.data.local.AppDatabase
import com.bank.resilient.data.remote.mediator.TransactionRemoteMediator
import javax.net.ssl.SSLPeerUnverifiedException

@Singleton
class TransferRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val dao: TransactionDao,
    private val api: BankApiService,
    private val tokenManager: TokenManager,
    private val scheduler: ReconciliationScheduler
) : TransferRepository {

    override fun observeTransactions(): Flow<List<Transaction>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    @OptIn(ExperimentalPagingApi::class)
    override fun observePagedTransactions(): Flow<PagingData<Transaction>> {
        return Pager(
            config = PagingConfig(
                pageSize = 20,
                enablePlaceholders = false,
                prefetchDistance = 5
            ),
            remoteMediator = TransactionRemoteMediator(db, api),
            pagingSourceFactory = { dao.observePaged() }
        ).flow.map { pagingData ->
            pagingData.map { it.toDomain() }
        }
    }

    override suspend fun login(cpf: String, password: String): Result<Unit> {
        return try {
            val res = api.login(LoginRequestDto(cpf, password))
            if (res.isSuccessful && res.body() != null) {
                val body = res.body()!!
                tokenManager.saveSession(body.accessToken, body.refreshToken, body.accountNumber)
                Result.success(Unit)
            } else {
                Result.failure(Exception("CPF ou senha inválidos"))
            }
        } catch (e: Exception) {
            Result.failure(Exception("Erro ao conectar no servidor: ${e.message}"))
        }
    }

    override suspend fun fetchAccountBalance(): Result<Pair<String, String>> {
        return try {
            val res = api.getBalance()
            if (res.isSuccessful && res.body() != null) {
                val body = res.body()!!
                Result.success(Pair(body.accountNumber, body.balance))
            } else {
                Result.failure(Exception("Falha ao buscar saldo"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun initiateTransfer(
        destinationAccount: String,
        amount: BigDecimal,
        simulateDrop: Boolean
    ): Result<Transaction> {
        // PASSO 1: Gera um UUID único no celular ANTES de tocar na rede
        val idempotencyKey = UUID.randomUUID()
        val now = System.currentTimeMillis()
        val entity = TransactionEntity(
            idempotencyKey = idempotencyKey,
            destinationAccount = destinationAccount,
            amount = amount,
            status = TransactionStatus.CREATED,
            createdAt = now,
            updatedAt = now
        )

        // PASSO 2: Persiste imediatamente no Room criptografado (Single Source of Truth)
        dao.upsert(entity)

        // PASSO 3: Tenta enviar ao servidor
        return try {
            val response = api.createTransfer(
                idempotencyKey = idempotencyKey.toString(),
                simulateDrop = if (simulateDrop) "true" else null,
                request = TransferRequestDto(destinationAccount, amount.toPlainString())
            )

            if (response.isSuccessful && response.body() != null) {
                // O servidor respondeu normalmente (COMPLETED ou FAILED por saldo insuficiente)
                val body = response.body()!!
                val finalStatus = mapStatus(body.status)
                dao.updateStatus(idempotencyKey, finalStatus, reason = body.failureReason)
                Result.success(entity.copy(status = finalStatus, failureReason = body.failureReason).toDomain())
            } else {
                val reason = "Recusada pelo banco (HTTP ${response.code()})"
                dao.updateStatus(idempotencyKey, TransactionStatus.FAILED, reason = reason)
                Result.failure(Exception(reason))
            }
        } catch (sslEx: SSLPeerUnverifiedException) {
            // Falha de Certificate Pinning (possível ataque Man-in-the-Middle) -> bloqueia imediatamente
            dao.updateStatus(idempotencyKey, TransactionStatus.FAILED, reason = "Bloqueio de segurança SSL.")
            Result.failure(sslEx)
        } catch (netEx: IOException) {
            // PASSO 4 (CENÁRIO CRÍTICO): A rede caiu ou deu timeout!
            // Não sabemos se o servidor processou antes da queda. Marcamos como PENDING_CONFIRMATION
            // e acionamos o WorkManager para reconciliar assim que a internet voltar.
            val msg = "Sem resposta do servidor. Reconciliando assim que a internet voltar."
            dao.updateStatus(idempotencyKey, TransactionStatus.PENDING_CONFIRMATION, reason = msg)
            scheduler.scheduleReconciliation()
            Result.success(entity.copy(status = TransactionStatus.PENDING_CONFIRMATION, failureReason = msg).toDomain())
        }
    }

    override suspend fun reconcilePendingTransactions(): Result<Unit> {
        // Busca todas as transações locais que ficaram em estado incerto
        val pending = dao.getTransactionsByStatuses(
            listOf(TransactionStatus.CREATED, TransactionStatus.PENDING_CONFIRMATION, TransactionStatus.PROCESSING)
        )
        if (pending.isEmpty()) return Result.success(Unit)

        var anyNetworkError = false
        for (tx in pending) {
            try {
                // Pergunta ao servidor qual o status real daquela Idempotency-Key
                val res = api.getTransferStatus(tx.idempotencyKey.toString())

                if (res.isSuccessful && res.body() != null) {
                    // O servidor JÁ havia processado! Apenas atualizamos o banco local sem duplicar!
                    val body = res.body()!!
                    dao.updateStatus(tx.idempotencyKey, mapStatus(body.status), reason = body.failureReason)
                } else if (res.code() == 404) {
                    // A queda aconteceu ANTES da requisição chegar ao servidor (404 Not Found).
                    // Agora é 100% seguro reenviar usando a MESMA Idempotency-Key!
                    val retry = api.createTransfer(
                        idempotencyKey = tx.idempotencyKey.toString(),
                        request = TransferRequestDto(tx.destinationAccount, tx.amount.toPlainString())
                    )
                    if (retry.isSuccessful && retry.body() != null) {
                        val body = retry.body()!!
                        dao.updateStatus(tx.idempotencyKey, mapStatus(body.status), reason = body.failureReason)
                    }
                }
            } catch (e: IOException) {
                anyNetworkError = true
            }
        }
        return if (anyNetworkError) Result.failure(IOException("Rede ainda instável")) else Result.success(Unit)
    }

    private fun mapStatus(s: String): TransactionStatus = when (s.uppercase()) {
        "COMPLETED" -> TransactionStatus.COMPLETED
        "PROCESSING" -> TransactionStatus.PROCESSING
        "FAILED" -> TransactionStatus.FAILED
        else -> TransactionStatus.PENDING_CONFIRMATION
    }
}
