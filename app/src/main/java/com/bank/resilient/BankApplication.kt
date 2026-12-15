package com.bank.resilient

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.bank.resilient.data.worker.ReconciliationScheduler
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

// @HiltAndroidApp inicializa o container de injeção de dependência de todo o app
@HiltAndroidApp
class BankApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var scheduler: ReconciliationScheduler

    override fun onCreate() {
        super.onCreate()
        scheduler.schedulePeriodicPruning()
    }

    // Sobrescreve a configuração padrão do WorkManager para usar o HiltWorkerFactory
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
