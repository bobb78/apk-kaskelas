package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.KasCategory
import com.example.data.TransactionEntity
import com.example.ui.theme.ExpenseRed
import com.example.ui.theme.GeoBrandBlue
import com.example.ui.theme.GeoNavy
import com.example.ui.theme.GeoSoftBlueContainer
import com.example.ui.theme.LocalKasIsDark
import com.example.ui.theme.kasExpenseColor
import com.example.ui.theme.kasIncomeColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun KasTrashScreen(
    viewModel: KasViewModel,
    onNavigateBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onNavigateBack() }
    val trashed by viewModel.trashedTransactions.collectAsStateWithLifecycle()
    val isArchived by viewModel.isActiveClassArchived.collectAsStateWithLifecycle()

    KasTrashContent(
        trashedTransactions = trashed,
        isReadOnly = isArchived,
        onNavigateBack = onNavigateBack,
        onRestore = { tx ->
            viewModel.restoreFromTrash(tx.id) { _, msg -> onShowMessage(msg) }
        },
        onPermanentDelete = { tx ->
            viewModel.permanentlyDeleteFromTrash(tx.id) { _, msg -> onShowMessage(msg) }
        },
        modifier = modifier
    )
}

@Composable
fun KasTrashContent(
    trashedTransactions: List<TransactionEntity>,
    onNavigateBack: () -> Unit,
    onRestore: (TransactionEntity) -> Unit,
    onPermanentDelete: (TransactionEntity) -> Unit,
    modifier: Modifier = Modifier,
    isReadOnly: Boolean = false
) {
    var pendingDeleteConfirm by remember { mutableStateOf<TransactionEntity?>(null) }
    val heroBg = if (LocalKasIsDark.current) Color(0xFF0E233B) else GeoNavy
    val idLocale = remember { Locale.forLanguageTag("id-ID") }
    val dateFmt = remember(idLocale) { SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale) }

    pendingDeleteConfirm?.let { targetTx ->
        AlertDialog(
            onDismissRequest = { pendingDeleteConfirm = null },
            title = { Text("Hapus Permanen?") },
            text = {
                Text(
                    "Transaksi \"${targetTx.title}\" akan dihapus selamanya" +
                        if (targetTx.hasReceipt) " beserta foto bukti notanya." else "."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteConfirm = null
                        onPermanentDelete(targetTx)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ExpenseRed),
                    modifier = Modifier.testTag("confirm_permanent_delete_button")
                ) {
                    Text("Hapus Permanen")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteConfirm = null }) {
                    Text("Batal")
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("kas_trash_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = heroBg)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("trash_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Kembali",
                            tint = Color.White
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(GeoBrandBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Tong Sampah",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = Color.White
                        )
                        Text(
                            text = "${trashedTransactions.size} transaksi terhapus • Auto-hapus setelah 30 hari",
                            fontSize = 11.sp,
                            color = GeoSoftBlueContainer
                        )
                    }
                }
            }
        }

        if (isReadOnly) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("trash_readonly_banner")
                ) {
                    Text(
                        text = "Mode Arsip (Baca-Saja): Pemulihan dan penghapusan permanen dinonaktifkan.",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Transaksi di Tong Sampah tidak dihitung dalam saldo, laporan, grafik, PDF, maupun Matriks Iuran.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (trashedTransactions.isEmpty()) {
            item {
                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("trash_empty_card"),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Tong Sampah kosong",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Transaksi yang dihapus sementara akan muncul di sini hingga 30 hari.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(trashedTransactions, key = { it.id }) { tx ->
                val deletedAt = tx.deletedAt ?: System.currentTimeMillis()
                val daysElapsed = ((System.currentTimeMillis() - deletedAt).coerceAtLeast(0L) / 86_400_000L).toInt()
                val daysLeft = (30 - daysElapsed).coerceIn(0, 30)
                val amtColor = if (tx.isIncome) kasIncomeColor() else kasExpenseColor()
                val prefix = if (tx.isIncome) "+ " else "- "

                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("trash_item_${tx.id}"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = tx.title,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${KasCategory.fromString(tx.category).displayName} • ${tx.shortDateFormatted}" +
                                        if (tx.personName.isNotBlank()) " • ${tx.personName}" else "",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Dihapus ${dateFmt.format(Date(deletedAt))} • Sisa $daysLeft hari",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            Text(
                                text = "$prefix${tx.formattedAmount}",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                color = amtColor
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { onRestore(tx) },
                                enabled = !isReadOnly,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("trash_restore_${tx.id}"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RestoreFromTrash,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pulihkan", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = { pendingDeleteConfirm = tx },
                                enabled = !isReadOnly,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("trash_delete_forever_${tx.id}"),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpenseRed),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteForever,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Hapus Permanen", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
