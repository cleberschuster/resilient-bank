package com.bank.resilient.data.repository

import androidx.paging.ExperimentalPagingApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import androidx.room.withTransaction
import com.bank.resilient.data.local.AppDatabase
import com.bank.resilient.data.local.dao.TransactionDao
import com.bank.resilient.data.local.entity.TransactionEntity
import com.bank.resilient.data.local.security.TokenManager
import com.bank.resilient.data.remote.BankApiService
import com.bank.resilient.data.remote.dto.LoginRequestDto
import com.bank.resilient.data.remote.dto.TransferRequestDto
import com.bank.resilient.data.remote.dto.toEntity
import com.bank.resilient.data.remote.mediator.TransactionRemoteMediator
import com.bank.resilient.data.worker.ReconciliationScheduler
import com.bank.resilient.di.ApplicationScope
import com.bank.resilient.domain.model.Transaction
import com.bank.resilient.domain.model.TransactionStatus
import com.bank.resilient.domain.repository.TransferRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLPeerUnverifiedException

/**
 * TransferRepositoryImpl: Repositório com suporte a resiliência atômica e proteção contra cancelamento.
 * Utiliza o ApplicationScope e NonCancellable para garantir que, mesmo se o usuário fechar o aplicativo
 * 0,1s após o clique em Transferir, a gravação local e o agendamento preventivo do WorkManager nunca sejam cancelados.
 */
@Singleton
class TransferRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val dao: TransactionDao,
    private val api: BankApiService,
    private val tokenManager: TokenManager,
    private val scheduler: ReconciliationScheduler,
    @param:ApplicationScope private val externalScope: CoroutineScope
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
                syncInitialHistory()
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

    /**
     * Inicia a transferência com proteção anticorrupção de escopo (Padrão Recomendado pelo Google Android).
     *
     * 1. Usa externalScope.async: Associa a coroutine ao tempo de vida da Application.
     *    Se a ViewModel for destruída (ex: usuário fechar a tela), a coroutine CONTINUA executando no background.
     * 2. Usa withContext(NonCancellable): Garante que as operações de escrita no Room sejam atômicas
     *    e ininterrompíveis, eliminando qualquer risco de corrupção do estado local.
     * 3. Termina com .await(): Permite que a ViewModel/UI aguarde o retorno assíncrono caso a tela continue aberta.
     */
    override suspend fun initiateTransfer(
        destinationAccount: String,
        amount: BigDecimal
    ): Result<Transaction> = externalScope.async {
        // PASSO 1.1 (VALIDAÇÃO DE UX/BLOQUEIO):
        // Se o usuário já possui alguma transação pendente de confirmação no banco local,
        // bloqueia a criação de uma nova transferência para garantir transparência e evitar saldo imprevisível.
        val existingPending = dao.getTransactionsByStatuses(
            listOf(TransactionStatus.CREATED, TransactionStatus.PENDING_CONFIRMATION, TransactionStatus.PROCESSING)
        )
        if (existingPending.isNotEmpty()) {
            return@async Result.failure(
                Exception("Você possui uma transferência pendente de confirmação. Aguarde a reconciliação para realizar uma nova transferência.")
            )
        }

        // PASSO 1.2: Se NÃO houver pendências, gera a chave de idempotência e a entidade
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

        // PASSO 2: Persiste imediatamente no Room criptografado (Single Source of Truth).
        withContext(NonCancellable) {
            dao.upsert(entity)
        }

        // PASSO 3: Tenta o envio direto em tempo real para obter resposta instantânea da API Retrofit.
        try {
            val response = api.createTransfer(
                idempotencyKey = idempotencyKey.toString(),
                request = TransferRequestDto(destinationAccount, amount.toPlainString())
            )

            if (response.isSuccessful && response.body() != null) {
                // Sucesso na resposta HTTP: Mapeia o status final retornado pelo banco (COMPLETED / FAILED)
                val body = response.body()!!
                val finalStatus = mapStatus(body.status)
                
                // Grava o status final no Room com NonCancellable (ininterrompível)
                withContext(NonCancellable) {
                    dao.updateStatus(idempotencyKey, finalStatus, reason = body.failureReason)
                }
                Result.success(entity.copy(status = finalStatus, failureReason = body.failureReason).toDomain())
            } else {
                // Servidor recusou a transação (ex: saldo insuficiente, HTTP 400/500)
                val reason = "Recusada pelo banco (HTTP ${response.code()})"
                withContext(NonCancellable) {
                    dao.updateStatus(idempotencyKey, TransactionStatus.FAILED, reason = reason)
                }
                Result.failure(Exception(reason))
            }
        } catch (sslEx: SSLPeerUnverifiedException) {
            // Ataque MITM ou falha de Certificate Pinning: Bloqueia imediatamente
            withContext(NonCancellable) {
                dao.updateStatus(idempotencyKey, TransactionStatus.FAILED, reason = "Bloqueio de segurança SSL.")
            }
            Result.failure(sslEx)
        } catch (_: IOException) {
            // CENÁRIO CRÍTICO OFFLINE: A internet caiu ou deu timeout.
            // O status muda para PENDING_CONFIRMATION e o WorkManager assumirá assim que a rede voltar.
            val msg = "Sem resposta do servidor. Reconciliando assim que a internet voltar."
            withContext(NonCancellable) {
                dao.updateStatus(idempotencyKey, TransactionStatus.PENDING_CONFIRMATION, reason = msg)
            }

            // Agenda o WorkManager reativamente apenas quando a rede comprovadamente falhar
            scheduler.scheduleReconciliation()

            Result.success(entity.copy(status = TransactionStatus.PENDING_CONFIRMATION, failureReason = msg).toDomain())
        }
    }.await() // Suspende a ViewModel para obter a resposta se a UI ainda estiver aberta

    override suspend fun reconcilePendingTransactions(): Result<Unit> {
        // PASSO CRÍTICO: Busca todas as transações pendentes ordenadas estritamente pela data de criação (createdAt ASC / FIFO).
        // A transação mais antiga criada pelo usuário estará SEMPRE na primeira posição (pending[0]).
        val pending = dao.getTransactionsByStatuses(
            listOf(TransactionStatus.CREATED, TransactionStatus.PENDING_CONFIRMATION, TransactionStatus.PROCESSING)
        )
        if (pending.isEmpty()) return Result.success(Unit)

        // Processamento sequencial estrito da primeira (mais antiga) à última (mais recente)
        for (tx in pending) {
            try {
                // Atualiza o status local para PROCESSING para notificar a UI de que a reconciliação está em andamento
                withContext(NonCancellable) {
                    dao.updateStatus(tx.idempotencyKey, TransactionStatus.PROCESSING)
                }

                // 1. Consulta o status da transação no backend usando a chave de idempotência original
                val res = api.getTransferStatus(tx.idempotencyKey.toString())

                if (res.isSuccessful && res.body() != null) {
                    // O servidor JÁ havia processado a transação antes da queda de conexão.
                    // Atualiza o status local sem duplicar o lançamento no banco.
                    val body = res.body()!!
                    val finalStatus = mapStatus(body.status)
                    withContext(NonCancellable) {
                        dao.updateStatus(tx.idempotencyKey, finalStatus, reason = body.failureReason)
                    }
                } else if (res.code() == 404) {
                    // HTTP 404 Not Found: A requisição original nunca chegou ao backend.
                    // Reenvia a transação de forma segura usando a MESMA Idempotency-Key original!
                    val retry = api.createTransfer(
                        idempotencyKey = tx.idempotencyKey.toString(),
                        request = TransferRequestDto(tx.destinationAccount, tx.amount.toPlainString())
                    )
                    if (retry.isSuccessful && retry.body() != null) {
                        val body = retry.body()!!
                        val finalStatus = mapStatus(body.status)
                        withContext(NonCancellable) {
                            dao.updateStatus(tx.idempotencyKey, finalStatus, reason = body.failureReason)
                        }
                    } else {
                        // Rejeição por regra de negócio (ex: Saldo Insuficiente, HTTP 400/422)
                        val reason = "Recusada pelo banco (HTTP ${retry.code()})"
                        withContext(NonCancellable) {
                            dao.updateStatus(tx.idempotencyKey, TransactionStatus.FAILED, reason = reason)
                        }
                    }
                } else {
                    // Servidor respondeu com erro temporário (ex: HTTP 500/503)
                    withContext(NonCancellable) {
                        dao.updateStatus(tx.idempotencyKey, TransactionStatus.PENDING_CONFIRMATION, reason = "Servidor temporariamente indisponível (HTTP ${res.code()})")
                    }
                    // Aborta o lote para tentar novamente via WorkManager sem furar a fila FIFO
                    return Result.failure(Exception("Erro temporário no servidor durante a reconciliação da transação ${tx.idempotencyKey}"))
                }
            } catch (e: IOException) {
                // REGRA CRÍTICA FIFO (STOP-ON-FIRST-FAILURE):
                // Se a conexão de rede falhar durante o envio da transação mais antiga,
                // redefinimos seu status para PENDING_CONFIRMATION e ABORTAMOS o lote imediatamente!
                // NUNCA prosseguimos para as transações mais recentes da lista enquanto a mais antiga estiver pendente.
                withContext(NonCancellable) {
                    dao.updateStatus(tx.idempotencyKey, TransactionStatus.PENDING_CONFIRMATION, reason = "Rede instável durante reconciliação.")
                }
                return Result.failure(
                    IOException("Rede instável durante o processamento da transação mais antiga (${tx.idempotencyKey}). Abortando lote FIFO.", e)
                )
            }
        }
        return Result.success(Unit)
    }

    /**
     * Sincronização Inicial (Initial Sync): Busca o histórico de transações mais recente do backend
     * e o persiste no Room local (SSOT). Isso garante que, caso o app seja instalado em um novo dispositivo
     * ou seja reaberto do zero, o banco de dados local seja adequadamente hidratado.
     */
    override suspend fun syncInitialHistory(): Result<Unit> {
        return try {
            val response = api.getTransferHistory(page = 1, size = 50)
            if (response.isSuccessful && response.body() != null) {
                val dtos = response.body()!!
                val entities = dtos.map { it.toEntity() }
                db.withTransaction {
                    dao.upsertAll(entities)
                }
                Result.success(Unit)
            } else {
                Result.failure(Exception("Falha ao sincronizar histórico: HTTP ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun mapStatus(s: String): TransactionStatus = when (s.uppercase()) {
        "COMPLETED" -> TransactionStatus.COMPLETED
        "PROCESSING" -> TransactionStatus.PROCESSING
        "FAILED" -> TransactionStatus.FAILED
        else -> TransactionStatus.PENDING_CONFIRMATION
    }
}
