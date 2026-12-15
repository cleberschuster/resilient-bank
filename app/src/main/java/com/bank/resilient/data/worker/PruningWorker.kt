package com.bank.resilient.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bank.resilient.data.local.dao.TransactionDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

// Worker de segundo plano encarregado de expurgar registros antigos do banco local Room
@HiltWorker
class PruningWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val dao: TransactionDao
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            // 1. Expurgar registros concluídos/falhas com mais de 30 dias de idade
            val thirtyDaysInMillis = TimeUnit.DAYS.toMillis(30)
            val cutoffTimestamp = System.currentTimeMillis() - thirtyDaysInMillis
            dao.pruneOldTransactions(cutoffTimestamp)

            // 2. Trava de segurança: garante que o Room local mantenha no máximo os 100 registros mais recentes
            dao.pruneExcessTransactions(maxKeepCount = 100)

            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
