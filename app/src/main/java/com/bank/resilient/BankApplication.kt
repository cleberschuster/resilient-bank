package com.bank.resilient

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

// @HiltAndroidApp inicializa o container de injeção de dependência de todo o app
@HiltAndroidApp
class BankApplication : Application(), Configuration.Provider {

    // Fábrica do Hilt que sabe construir Workers com dependências injetadas no construtor
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    // Sobrescreve a configuração padrão do WorkManager para usar o HiltWorkerFactory
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
