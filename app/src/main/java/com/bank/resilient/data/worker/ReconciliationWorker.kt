package com.bank.resilient.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bank.resilient.domain.repository.TransferRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

// @HiltWorker permite injetar o TransferRepository diretamente no Worker de segundo plano
@HiltWorker
class ReconciliationWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val repository: TransferRepository
) : CoroutineWorker(appContext, workerParams) {

    // Executado automaticamente pelo Android assim que a internet voltar
    override suspend fun doWork(): Result {
        return if (repository.reconcilePendingTransactions().isSuccess) {
            Result.success() // Tudo reconciliado com sucesso!
        } else {
            Result.retry()   // A rede falhou de novo; o WorkManager tentará novamente mais tarde
        }
    }
}
