package com.bank.resilient.presentation.extrato

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.bank.resilient.domain.model.TransactionStatus
import com.bank.resilient.presentation.transfer.TransferViewModel

/**
 * ExtratoScreen: Tela dedicada exclusivamente ao histórico/extrato de transferências.
 * Utiliza Jetpack Paging 3 para renderização de alta performance e consumo eficiente de memória.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtratoScreen(
    onBack: () -> Unit,
    vm: TransferViewModel = hiltViewModel()
) {
    val pagedTxList = vm.pagedTransactions.collectAsLazyPagingItems()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Extrato de Transferências") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Voltar")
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
            Text(
                text = "Histórico Local Criptografado (Room + Paging 3)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Destino: ${it.destinationAccount}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Valor: R$ ${it.amount.toPlainString()}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Status: ${it.status.name}",
                                    color = statusColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                                it.failureReason?.let { reason ->
                                    Text(
                                        text = reason,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
