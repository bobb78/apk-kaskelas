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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CashOpnameDenominations
import com.example.data.CashOpnameEntity
import com.example.data.formatRupiah
import com.example.ui.theme.GeoBrandBlue
import com.example.ui.theme.GeoNavy
import com.example.ui.theme.GeoSoftBlueContainer
import com.example.ui.theme.LocalKasIsDark
import com.example.ui.theme.kasExpenseColor
import com.example.ui.theme.kasExpenseContainer
import com.example.ui.theme.kasIncomeColor
import com.example.ui.theme.kasIncomeContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun KasOpnameScreen(
    viewModel: KasViewModel,
    onNavigateBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onNavigateBack() }
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val goalsTotal by viewModel.totalGoalsCollected.collectAsStateWithLifecycle()
    val opnames by viewModel.cashOpnames.collectAsStateWithLifecycle()
    val isArchived by viewModel.isActiveClassArchived.collectAsStateWithLifecycle()

    KasOpnameContent(
        cashBalance = summary.balance,
        goalsBalance = goalsTotal,
        opnameHistory = opnames,
        isReadOnly = isArchived,
        onNavigateBack = onNavigateBack,
        onSaveOpname = { counted, includeGoals, denoms, isManual, notes ->
            viewModel.saveCashOpname(
                countedAmount = counted,
                includeGoals = includeGoals,
                denominations = denoms,
                isManualTotal = isManual,
                notes = notes
            ) { _, msg -> onShowMessage(msg) }
        },
        onCreateAdjustment = { diff, notes ->
            viewModel.createOpnameAdjustmentTransaction(
                differenceAmount = diff,
                notes = notes
            ) { _, msg -> onShowMessage(msg) }
        },
        modifier = modifier
    )
}

@Composable
fun KasOpnameContent(
    cashBalance: Long,
    goalsBalance: Long,
    opnameHistory: List<CashOpnameEntity>,
    onNavigateBack: () -> Unit,
    onSaveOpname: (
        countedAmount: Long,
        includeGoals: Boolean,
        denominations: CashOpnameDenominations,
        isManualTotal: Boolean,
        notes: String
    ) -> Unit,
    onCreateAdjustment: (differenceAmount: Long, notes: String) -> Unit,
    modifier: Modifier = Modifier,
    isReadOnly: Boolean = false
) {
    var includeGoals by remember { mutableStateOf(true) }
    var isManualMode by remember { mutableStateOf(false) }
    var denominations by remember { mutableStateOf(CashOpnameDenominations()) }
    var manualTotalText by remember { mutableStateOf("") }
    var notesText by remember { mutableStateOf("") }
    var showAdjustConfirm by remember { mutableStateOf(false) }

    val expectedAmount = cashBalance + if (includeGoals) goalsBalance else 0L
    val countedAmount = if (isManualMode) {
        manualTotalText.toLongOrNull() ?: 0L
    } else {
        denominations.totalAmount
    }
    val difference = countedAmount - expectedAmount

    val heroBg = if (LocalKasIsDark.current) Color(0xFF0E233B) else GeoNavy
    val incomeClr = kasIncomeColor()
    val incomeBg = kasIncomeContainer()
    val expenseClr = kasExpenseColor()
    val expenseBg = kasExpenseContainer()
    val idLocale = remember { Locale.forLanguageTag("id-ID") }
    val dateFmt = remember(idLocale) { SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale) }

    if (showAdjustConfirm && difference != 0L) {
        val isSurplus = difference > 0L
        AlertDialog(
            onDismissRequest = { showAdjustConfirm = false },
            title = { Text("Buat Transaksi Penyesuaian?") },
            text = {
                Text(
                    "Sistem akan mencatat transaksi ${if (isSurplus) "Pemasukan" else "Pengeluaran"} " +
                        "sebesar ${formatRupiah(kotlin.math.abs(difference))} pada kategori \"Penyesuaian Opname\" " +
                        "agar saldo buku sesuai dengan uang fisik."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAdjustConfirm = false
                        onCreateAdjustment(difference, notesText)
                    },
                    modifier = Modifier.testTag("confirm_opname_adjustment_button")
                ) {
                    Text("Catat Penyesuaian")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAdjustConfirm = false }) {
                    Text("Batal")
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("kas_opname_screen"),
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
                        modifier = Modifier.testTag("opname_back_button")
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
                            imageVector = Icons.Rounded.Balance,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Opname Kas (Hitung Fisik)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = Color.White
                        )
                        Text(
                            text = "Cocokkan uang tunai nyata dengan saldo aplikasi",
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
                        .testTag("opname_readonly_banner")
                ) {
                    Text(
                        text = "Mode Arsip (Baca-Saja): Opname kas baru dan transaksi penyesuaian dinonaktifkan.",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        item {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Sertakan Target Dana",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "Kas Harian (${formatRupiah(cashBalance)}) + Target Dana (${formatRupiah(goalsBalance)})",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = includeGoals,
                            onCheckedChange = { includeGoals = it },
                            modifier = Modifier.testTag("opname_include_goals_switch")
                        )
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Kas Seharusnya", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = formatRupiah(expectedAmount),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("opname_expected_amount")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Kas Fisik Terhitung", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = formatRupiah(countedAmount),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("opname_counted_amount")
                        )
                    }

                    val (diffBg, diffColor, diffLabel) = when {
                        difference > 0L -> Triple(incomeBg, incomeClr, "Lebih +${formatRupiah(difference)}")
                        difference < 0L -> Triple(expenseBg, expenseClr, "Kurang -${formatRupiah(-difference)}")
                        else -> Triple(incomeBg, incomeClr, "Cocok (Rp 0)")
                    }
                    Surface(
                        color = diffBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("opname_difference_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Selisih",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = diffColor
                            )
                            Text(
                                text = diffLabel,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                color = diffColor
                            )
                        }
                    }
                }
            }
        }

        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !isManualMode,
                    onClick = { isManualMode = false },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("opname_mode_denomination")
                ) {
                    Text("Per Pecahan", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                SegmentedButton(
                    selected = isManualMode,
                    onClick = { isManualMode = true },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("opname_mode_manual")
                ) {
                    Text("Input Total Manual", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (isManualMode) {
            item {
                OutlinedTextField(
                    value = manualTotalText,
                    onValueChange = { manualTotalText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Total Uang Fisik (Rp)") },
                    prefix = { Text("Rp ", fontWeight = FontWeight.Bold) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("opname_manual_total_input")
                )
            }
        } else {
            item {
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Pecahan Uang Kertas & Koin",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        DenominationStepperRow("Rp 100.000", 100_000L, denominations.d100000, "denom_100000") {
                            denominations = denominations.copy(d100000 = it)
                        }
                        DenominationStepperRow("Rp 50.000", 50_000L, denominations.d50000, "denom_50000") {
                            denominations = denominations.copy(d50000 = it)
                        }
                        DenominationStepperRow("Rp 20.000", 20_000L, denominations.d20000, "denom_20000") {
                            denominations = denominations.copy(d20000 = it)
                        }
                        DenominationStepperRow("Rp 10.000", 10_000L, denominations.d10000, "denom_10000") {
                            denominations = denominations.copy(d10000 = it)
                        }
                        DenominationStepperRow("Rp 5.000", 5_000L, denominations.d5000, "denom_5000") {
                            denominations = denominations.copy(d5000 = it)
                        }
                        DenominationStepperRow("Rp 2.000", 2_000L, denominations.d2000, "denom_2000") {
                            denominations = denominations.copy(d2000 = it)
                        }
                        DenominationStepperRow("Rp 1.000 (Kertas)", 1_000L, denominations.d1000, "denom_1000") {
                            denominations = denominations.copy(d1000 = it)
                        }
                        HorizontalDivider()
                        DenominationStepperRow("Koin Rp 1.000", 1_000L, denominations.c1000, "coin_1000") {
                            denominations = denominations.copy(c1000 = it)
                        }
                        DenominationStepperRow("Koin Rp 500", 500L, denominations.c500, "coin_500") {
                            denominations = denominations.copy(c500 = it)
                        }
                        DenominationStepperRow("Koin Rp 200", 200L, denominations.c200, "coin_200") {
                            denominations = denominations.copy(c200 = it)
                        }
                        DenominationStepperRow("Koin Rp 100", 100L, denominations.c100, "coin_100") {
                            denominations = denominations.copy(c100 = it)
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = notesText,
                    onValueChange = { notesText = it },
                    label = { Text("Catatan Opname (Opsional)") },
                    placeholder = { Text("Misal: Dihitung bersama ketua kelas") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("opname_notes_input")
                )

                Button(
                    onClick = {
                        onSaveOpname(countedAmount, includeGoals, denominations, isManualMode, notesText)
                    },
                    enabled = !isReadOnly,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_opname_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Simpan Catatan Opname (Saldo Tetap)", fontWeight = FontWeight.Bold)
                }

                if (difference != 0L) {
                    OutlinedButton(
                        onClick = { showAdjustConfirm = true },
                        enabled = !isReadOnly,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("create_opname_adjustment_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Buat Transaksi Penyesuaian (${formatRupiah(kotlin.math.abs(difference))})",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        if (opnameHistory.isNotEmpty()) {
            item {
                Text(
                    text = "Riwayat Catatan Opname (${opnameHistory.size})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(opnameHistory, key = { it.id }) { item ->
                val diffColor = when {
                    item.differenceAmount > 0L -> incomeClr
                    item.differenceAmount < 0L -> expenseClr
                    else -> incomeClr
                }
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = dateFmt.format(Date(item.opnameDateMillis)),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = when {
                                    item.differenceAmount > 0L -> "Lebih +${formatRupiah(item.differenceAmount)}"
                                    item.differenceAmount < 0L -> "Kurang -${formatRupiah(-item.differenceAmount)}"
                                    else -> "Cocok"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = diffColor
                            )
                        }
                        Text(
                            text = "Fisik: ${formatRupiah(item.countedAmount)} • Seharusnya: ${formatRupiah(item.expectedAmount)}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (item.notes.isNotBlank()) {
                            Text(
                                text = item.notes,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DenominationStepperRow(
    label: String,
    unitValue: Long,
    count: Int,
    tagPrefix: String,
    onCountChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (count > 0) {
                Text(
                    text = "= ${formatRupiah(count * unitValue)}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilledTonalIconButton(
                onClick = { onCountChange((count - 1).coerceAtLeast(0)) },
                enabled = count > 0,
                modifier = Modifier
                    .size(38.dp)
                    .testTag("${tagPrefix}_minus")
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "Kurang $label", modifier = Modifier.size(16.dp))
            }
            Text(
                text = "$count",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
            FilledTonalIconButton(
                onClick = { onCountChange(count + 1) },
                modifier = Modifier
                    .size(38.dp)
                    .testTag("${tagPrefix}_plus")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Tambah $label", modifier = Modifier.size(16.dp))
            }
        }
    }
}
