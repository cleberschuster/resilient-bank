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
        // 1. Falta de Internet no Celular: É tratada pela Constraint (NetworkType.CONNECTED),
        // que pausa a execução e roda IMEDIATAMENTE assim que o Wi-Fi/4G volta.
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED) // Exige internet ativa
            .build()

        // 2. Backoff Exponencial (setBackoffCriteria): É ativado quando o celular TEM internet,
        // mas a execução falha por outro motivo (IP incorreto, servidor fora do ar, erro 500 ou timeout HTTP).
        // Nesses casos, re-tenta em intervalos crescentes exponenciais (10s, 20s, 40s, 80s...).
        val request = OneTimeWorkRequestBuilder<ReconciliationWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .build()

        // ExistingWorkPolicy.KEEP:
        // Evita agendar múltiplos trabalhadores duplicados no SO.
        // Se o usuário fizer 5 transferências seguidas offline, o WorkManager mantém APENAS 1 job único
        // pendente na fila (descarta as chamadas duplicadas).
        // Quando a internet voltar, essa tarefa única executará o ReconciliationWorker, que lerá
        // TODAS as N transações pendentes salvas no Room de uma só vez, em lote e na ordem FIFO estrita (createdAt ASC).
        WorkManager.getInstance(context).enqueueUniqueWork(
            "bank_reconciliation_work",
            ExistingWorkPolicy.KEEP,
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
