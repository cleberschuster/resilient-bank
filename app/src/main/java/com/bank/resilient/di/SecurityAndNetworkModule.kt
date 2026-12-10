package com.bank.resilient.di

import android.content.Context
import androidx.room.Room
import com.bank.resilient.BuildConfig
import com.bank.resilient.data.local.AppDatabase
import com.bank.resilient.data.local.dao.TransactionDao
import com.bank.resilient.data.local.security.DatabasePassphraseManager
import com.bank.resilient.data.remote.BankApiService
import com.bank.resilient.data.remote.security.AuthInterceptor
import com.bank.resilient.data.remote.security.TokenAuthenticator
import com.bank.resilient.data.repository.TransferRepositoryImpl
import com.bank.resilient.domain.repository.TransferRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SecurityAndNetworkModule {

    // Constrói o banco de dados Room protegido por criptografia AES-256 (SQLCipher)
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        passManager: DatabasePassphraseManager
    ): AppDatabase {
        System.loadLibrary("sqlcipher") // Carrega a biblioteca nativa C++ do SQLCipher
        val factory = SupportOpenHelperFactory(passManager.getPassphrase())
        return Room.databaseBuilder(context, AppDatabase::class.java, "resilient_bank.db")
            .openHelperFactory(factory)
            .build()
    }

    @Provides
    fun provideDao(db: AppDatabase): TransactionDao = db.transactionDao()

    // Configura o cliente HTTP com Timeouts, Interceptores JWT e Certificate Pinning
    @Provides
    @Singleton
    fun provideOkHttpClient(
        authInterceptor: AuthInterceptor,
        tokenAuthenticator: TokenAuthenticator
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .addInterceptor(authInterceptor)
            .authenticator(tokenAuthenticator)

        // Em produção, valida a assinatura SHA-256 do certificado TLS do servidor (Certificate Pinning)
        if (!BuildConfig.DEBUG) {
            val pinner = CertificatePinner.Builder()
                .add("bancoresiliente.com.br", "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
                .build()
            builder.certificatePinner(pinner)
        } else {
            // Em modo DEBUG, exibe logs das requisições HTTP no Logcat para facilitar seus testes
            builder.addInterceptor(HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BODY
            })
        }
        return builder.build()
    }

    @Provides
    @Singleton
    fun provideApiService(client: OkHttpClient): BankApiService {
        // IMPORTANTE: No Emulador Android, o IP 10.0.2.2 aponta para o localhost (127.0.0.1) do seu PC!
        //val baseUrl = if (BuildConfig.DEBUG) "10.0.2" else "bancoresiliente.com.br" da erro assim
        val baseUrl = if (BuildConfig.DEBUG) "http://10.0.2.2:8080/" else "https://bancoresiliente.com.br/"
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(BankApiService::class.java)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepoModule {
    @Binds
    @Singleton
    abstract fun bindRepo(impl: TransferRepositoryImpl): TransferRepository
}
