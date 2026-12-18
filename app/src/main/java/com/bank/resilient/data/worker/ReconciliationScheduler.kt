package com.bank.resilient.data.worker

import android.content.Context
import androidx.work.*
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReconciliationScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) {
    // Agenda uma tarefa garantida pelo sistema Android que só executa quando houver internet
    fun scheduleReconciliation() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED) // Exige rede ativa
            .build()

        val request = OneTimeWorkRequestBuilder<ReconciliationWorker>()
            .setConstraints(constraints)
            // Se a rede oscilar novamente, aguarda em intervalos crescentes (10s, 20s, 40s...)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .build()

        // ExistingWorkPolicy.REPLACE substitui tarefas antigas concluídas/falhas e garante que o novo job rode imediatamente ao reconectar
        WorkManager.getInstance(context).enqueueUniqueWork(
            "bank_reconciliation_work",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    // Agenda a limpeza automática periódica do Room a cada 7 dias
    fun schedulePeriodicPruning() {
        val request = PeriodicWorkRequestBuilder<PruningWorker>(7, TimeUnit.DAYS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true) // Só executa com bateria saudável
                    .build()
            )
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "bank_pruning_work",
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}
