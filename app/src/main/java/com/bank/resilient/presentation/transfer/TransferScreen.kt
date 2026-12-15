package com.bank.resilient.presentation.transfer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bank.resilient.domain.model.TransactionStatus

import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferScreen(
    onLogout: () -> Unit,
    vm: TransferViewModel = hiltViewModel()
) {
    val txList by vm.transactions.collectAsStateWithLifecycle()
    val pagedTxList = vm.pagedTransactions.collectAsLazyPagingItems()
    // Verifica se existe alguma transação pendente de confirmação para exibir o banner amarelo
    val hasPending = txList.any { it.status == TransactionStatus.PENDING_CONFIRMATION }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Conta: ${vm.accountText} | Saldo: ${vm.balanceText}",
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                actions = {
                    IconButton(onClick = { vm.refreshBalance() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Atualizar Saldo")
                    }
                    IconButton(onClick = onLogout) {
                        Icon(Icons.Default.ExitToApp, contentDescription = "Sair")
                    }
                }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Banner de aviso que aparece automaticamente se houver transação aguardando internet
            AnimatedVisibility(visible = hasPending) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3CD))) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.WifiOff, contentDescription = null, tint = Color(0xFF856404))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Conexão perdida! Reconciliando automaticamente assim que a internet voltar.",
                            color = Color(0xFF856404),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            OutlinedTextField(
                value = vm.destAccount,
                onValueChange = { vm.destAccount = it },
                label = { Text("Conta Destino") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = vm.amount,
                onValueChange = { vm.amount = it },
                label = { Text("Valor (R$)") },
                modifier = Modifier.fillMaxWidth()
            )

            // Switch para simular queda de conexão logo após o servidor gravar no banco
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = vm.simulateNetworkDrop,
                    onCheckedChange = { vm.simulateNetworkDrop = it }
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Simular queda de internet após envio",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            vm.statusMessage?.let {
                Text(it, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }

            // Executa a transferência diretamente sem exigir biometria
            Button(
                onClick = { vm.executeTransfer() },
                enabled = !vm.isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(if (vm.isSubmitting) "Processando..." else "Transferir")
            }

            HorizontalDivider()
            Text("Extrato Local (Paginado Paging 3 + Room)", fontWeight = FontWeight.Bold)

            // Lista paginada de alta performance do Room via Jetpack Paging 3
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(
                    count = pagedTxList.itemCount,
                    key = pagedTxList.itemKey { it.idempotencyKey }
                ) { index ->
                    val tx = pagedTxList[index]
                    tx?.let {
                        val statusColor = when (it.status) {
                            TransactionStatus.COMPLETED -> Color(0xFF16A34A)            // Verde
                            TransactionStatus.PENDING_CONFIRMATION -> Color(0xFFD97706) // Amarelo/Laranja
                            TransactionStatus.FAILED -> Color(0xFFDC2626)               // Vermelho
                            else -> Color.Gray
                        }

                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    text = "Destino: ${it.destinationAccount} — R$ ${it.amount.toPlainString()}",
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Status: ${it.status.name}",
                                    color = statusColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                                it.failureReason?.let { reason ->
                                    Text(reason, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}