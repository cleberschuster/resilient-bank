package com.bank.resilient.data.remote

import com.bank.resilient.data.remote.dto.*
import retrofit2.Response
import retrofit2.http.*

interface BankApiService {
    @POST("v1/auth/login")
    suspend fun login(@Body request: LoginRequestDto): Response<TokenResponseDto>

    @POST("v1/auth/refresh")
    suspend fun refreshToken(@Body request: RefreshRequestDto): Response<TokenResponseDto>

    @GET("v1/account/balance")
    suspend fun getBalance(): Response<BalanceResponseDto>

    // Envia a chave de idempotência no cabeçalho HTTP para blindar contra retentativas
    @POST("v1/transfers")
    suspend fun createTransfer(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Header("X-Simulate-Drop") simulateDrop: String? = null, // Header opcional para simular queda de rede
        @Body request: TransferRequestDto
    ): Response<TransferResponseDto>

    // Endpoint de reconciliação: descobre se uma transferência sem resposta foi concluída ou não
    @GET("v1/transfers/status/{idempotencyKey}")
    suspend fun getTransferStatus(@Path("idempotencyKey") idempotencyKey: String): Response<TransferResponseDto>

    // Endpoint de histórico paginado do servidor para o RemoteMediator
    @GET("v1/transfers/history")
    suspend fun getTransferHistory(
        @Query("page") page: Int,
        @Query("size") size: Int
    ): Response<List<TransferResponseDto>>
}
