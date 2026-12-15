package com.bank.resilient.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bank.resilient.data.local.dao.TransactionDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * PruningWorker: Tarefa em segundo plano gerenciada pelo WorkManager.
 * Executa periodicamente (a cada 7 dias) para realizar a "faxina" inteligente no banco local Room,
 * garantindo que o dispositivo móvel não acumule dados obsoletos ou exceda limites de espaço.
 * Aplica duas regras de retenção:
 * 1. Expurgo por tempo (remove transações concluídas/falhas com mais de 30 dias).
 * 2. Trava de teto máximo (mantém no máximo os 100 registros mais recentes).
 */
@HiltWorker
class PruningWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val dao: TransactionDao
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            // 1. Calcula o timestamp limite de 30 dias atrás
            val thirtyDaysInMillis = TimeUnit.DAYS.toMillis(30)
            val cutoffTimestamp = System.currentTimeMillis() - thirtyDaysInMillis
            
            // Remove transações concluídas ou falhas antigas
            dao.pruneOldTransactions(cutoffTimestamp)

            // 2. Trava de segurança secundária: Garante um teto rígido de no máximo 100 registros no Room local
            dao.pruneExcessTransactions(maxKeepCount = 100)

            Result.success()
        } catch (_: Exception) {
            // Em caso de exceção imprevista, solicita re-tentativa posterior pelo WorkManager
            Result.retry()
        }
    }
}
