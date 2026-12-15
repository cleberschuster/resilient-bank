package com.bank.resilient.presentation.transfer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bank.resilient.domain.model.TransactionStatus

/**
 * TransferScreen: Tela principal de transferências bancárias.
 * Permite preencher a conta destino, valor, simular quedas de rede e iniciar o envio.
 * Ao finalizar a transferência com sucesso, navega automaticamente para a tela de Extrato.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferScreen(
    onLogout: () -> Unit,
    onNavigateToExtrato: () -> Unit,
    vm: TransferViewModel = hiltViewModel()
) {
    val txList by vm.transactions.collectAsStateWithLifecycle()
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
                    // Botão para navegar manualmente para o Extrato
                    IconButton(onClick = onNavigateToExtrato) {
                        Icon(Icons.Default.List, contentDescription = "Ver Extrato")
                    }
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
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

            vm.statusMessage?.let {
                Text(it, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }

            // Executa a transferência e navega automaticamente para o extrato ao finalizar com sucesso
            Button(
                onClick = {
                    vm.executeTransfer(onSuccess = onNavigateToExtrato)
                },
                enabled = !vm.isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(if (vm.isSubmitting) "Processando..." else "Transferir e Ver Extrato")
            }
        }
    }
}
