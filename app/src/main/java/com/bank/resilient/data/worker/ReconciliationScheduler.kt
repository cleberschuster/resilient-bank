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

        // ExistingWorkPolicy.KEEP evita agendar trabalhadores duplicados ao mesmo tempo
        WorkManager.getInstance(context).enqueueUniqueWork(
            "bank_reconciliation_work",
            ExistingWorkPolicy.KEEP,
            request
        )
    }
}
