package com.example.ui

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ExportDataKind
import com.example.data.KasCategory
import com.example.data.TransactionEntity
import com.example.data.TransactionType
import com.example.data.formatRupiah
import com.example.reminder.CrossMonthDuesSummary
import com.example.ui.components.DataExportDialog
import com.example.ui.components.TransactionItemCard
import com.example.ui.components.getCategoryIcon
import com.example.ui.theme.BlueGradientEnd
import com.example.ui.theme.BlueGradientMid
import com.example.ui.theme.BlueGradientStart
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun KasHistoryScreen(
    transactionViewModel: TransactionViewModel? = null,
    kasViewModel: KasViewModel? = null,
    onAddTransactionClick: () -> Unit = {},
    onTransactionClick: (TransactionEntity) -> Unit = {},
    trashedCount: Int = 0,
    onOpenTrashClick: (() -> Unit)? = null,
    onShowMessage: (String) -> Unit = {},
    activeClassTitle: String = "",
    isReadOnly: Boolean = false,
    modifier: Modifier = Modifier
) {
    val allTransactions by (transactionViewModel?.transactions ?: kasViewModel!!.allTransactions)
        .collectAsStateWithLifecycle()
    val filteredTransactions by (transactionViewModel?.filteredTransactions ?: kasViewModel!!.filteredTransactions)
        .collectAsStateWithLifecycle()
    val currentFilterType by (transactionViewModel?.selectedFilterType ?: kasViewModel!!.selectedFilterType)
        .collectAsStateWithLifecycle()
    val selectedCategoryFilter by (transactionViewModel?.selectedCategoryFilter ?: kasViewModel!!.selectedCategoryFilter)
        .collectAsStateWithLifecycle()
    val searchQuery by (transactionViewModel?.searchQuery ?: kasViewModel!!.searchQuery)
        .collectAsStateWithLifecycle()
    val vmTrashedList = kasViewModel?.trashedTransactions?.collectAsStateWithLifecycle()?.value
    val effectiveTrashedCount = vmTrashedList?.size ?: trashedCount
    val matrixSummary = kasViewModel?.crossMonthDuesSummary?.collectAsStateWithLifecycle()?.value
    val vmActiveClass = kasViewModel?.activeClass?.collectAsStateWithLifecycle()?.value
    val effectiveClassTitle = activeClassTitle.ifBlank { vmActiveClass?.displayTitle.orEmpty() }
    val effectiveReadOnly = isReadOnly || (vmActiveClass?.isArchived == true)

    val filteredSummary = remember(filteredTransactions) {
        com.example.data.KasDomainCalculator.computeSummary(filteredTransactions)
    }

    KasHistoryContent(
        allTransactions = allTransactions,
        transactions = filteredTransactions,
        filteredSummary = filteredSummary,
        currentFilterType = currentFilterType,
        selectedCategoryFilter = selectedCategoryFilter,
        searchQuery = searchQuery,
        onSearchQueryChange = { q ->
            transactionViewModel?.setSearchQuery(q) ?: kasViewModel?.setSearchQuery(q)
        },
        onFilterTypeChange = { type ->
            transactionViewModel?.setFilterType(type) ?: kasViewModel?.setFilterType(type)
        },
        onCategoryFilterChange = { category ->
            transactionViewModel?.setCategoryFilter(category) ?: kasViewModel?.setCategoryFilter(category)
        },
        onResetFilters = {
            transactionViewModel?.resetFilters() ?: kasViewModel?.resetFilters()
        },
        onAddTransactionClick = onAddTransactionClick,
        onTransactionClick = onTransactionClick,
        trashedCount = effectiveTrashedCount,
        onOpenTrashClick = onOpenTrashClick,
        matrixSummary = matrixSummary,
        onShowMessage = onShowMessage,
        activeClassTitle = effectiveClassTitle,
        isReadOnly = effectiveReadOnly,
        modifier = modifier
    )
}

@Composable
fun KasHistoryContent(
    allTransactions: List<TransactionEntity>,
    transactions: List<TransactionEntity>,
    filteredSummary: KasSummary,
    currentFilterType: FilterType,
    selectedCategoryFilter: String?,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onFilterTypeChange: (FilterType) -> Unit,
    onCategoryFilterChange: (String?) -> Unit,
    onResetFilters: () -> Unit,
    onAddTransactionClick: () -> Unit = {},
    onTransactionClick: (TransactionEntity) -> Unit = {},
    trashedCount: Int = 0,
    onOpenTrashClick: (() -> Unit)? = null,
    matrixSummary: CrossMonthDuesSummary? = null,
    onShowMessage: (String) -> Unit = {},
    activeClassTitle: String = "",
    isReadOnly: Boolean = false,
    modifier: Modifier = Modifier
) {
    var showExportDialog by remember { mutableStateOf(false) }

    val hasActiveFilter = searchQuery.isNotBlank() ||
        currentFilterType != FilterType.ALL ||
        selectedCategoryFilter != null

    val availableCategories = remember(currentFilterType) {
        when (currentFilterType) {
            FilterType.ALL -> KasCategory.entries
            FilterType.INCOME -> KasCategory.entriesFor(TransactionType.PEMASUKAN)
            FilterType.EXPENSE -> KasCategory.entriesFor(TransactionType.PENGELUARAN)
        }
    }

    val categoryCounts = remember(allTransactions, currentFilterType) {
        val typeFiltered = when (currentFilterType) {
            FilterType.ALL -> allTransactions
            FilterType.INCOME -> allTransactions.filter { it.isIncome }
            FilterType.EXPENSE -> allTransactions.filter { !it.isIncome }
        }
        typeFiltered.groupingBy { KasCategory.fromString(it.category).name }.eachCount()
    }

    val groupedByDate = remember(transactions) {
        groupTransactionsByDateHeader(transactions)
    }

    val activeCategoryDisplay = selectedCategoryFilter?.let {
        KasCategory.fromString(it).displayName
    } ?: "Semua Kategori"

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 680.dp)
            .testTag("kas_history_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Filtered History Summary Hero Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("history_summary_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = BlueGradientMid),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(BlueGradientStart, BlueGradientMid, BlueGradientEnd)
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Riwayat Transaksi Kas",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = Color.White
                                    )
                                    Text(
                                        text = "$activeCategoryDisplay • ${filteredSummary.totalCount} entri",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.testTag("history_active_filter_subtitle")
                                    )
                                }
                            }

                            if (hasActiveFilter) {
                                Surface(
                                    onClick = onResetFilters,
                                    color = Color.White.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("history_reset_filter_chip")
                                ) {
                                    Text(
                                        text = "Reset",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HistorySummaryTile(
                                label = "PEMASUKAN",
                                value = "+${formatRupiah(filteredSummary.totalIncome)}",
                                valueColor = Color(0xFF86EFAC),
                                modifier = Modifier.weight(1f)
                            )
                            HistorySummaryTile(
                                label = "PENGELUARAN",
                                value = "-${formatRupiah(filteredSummary.totalExpense)}",
                                valueColor = Color(0xFFFCA5A5),
                                modifier = Modifier.weight(1f)
                            )
                            HistorySummaryTile(
                                label = "SELISIH",
                                value = formatRupiah(filteredSummary.balance),
                                valueColor = Color(0xFFBAE6FD),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // 1b. Tong Sampah Quick Access Banner
        if (onOpenTrashClick != null) {
            item {
                OutlinedCard(
                    onClick = onOpenTrashClick,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("history_open_trash_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Tong Sampah ($trashedCount item)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Pulihkan atau hapus permanen • bersih otomatis 30 hari",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = onOpenTrashClick,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Buka", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 1c. Ekspor CSV / Excel (.xlsx) Quick Action
        if (matrixSummary != null) {
            item {
                OutlinedButton(
                    onClick = { showExportDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("history_export_csv_xlsx_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TableChart,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Ekspor CSV / Excel (.xlsx)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 2. Search Input Field
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        "Cari keterangan, nama siswa, atau kategori...",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = "Hapus pencarian"
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("history_search_input"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
            )
        }

        // 3. Filter Jenis Transaksi (Semua / Pemasukan / Pengeluaran)
        item {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("history_type_segmented_filter")
            ) {
                FilterType.entries.forEachIndexed { index, filter ->
                    val selected = currentFilterType == filter
                    SegmentedButton(
                        selected = selected,
                        onClick = { onFilterTypeChange(filter) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = FilterType.entries.size
                        ),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            activeBorderColor = MaterialTheme.colorScheme.primary,
                            inactiveContainerColor = MaterialTheme.colorScheme.surface,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Text(
                            text = filter.label,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 4. Filter Berdasarkan Kategori
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FilterList,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Filter Kategori",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                LazyRow(
                    modifier = Modifier.testTag("history_category_filter_row"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedCategoryFilter == null,
                            onClick = { onCategoryFilterChange(null) },
                            label = {
                                Text(
                                    text = "Semua (${categoryCounts.values.sum()})",
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("history_category_chip_ALL"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor = MaterialTheme.colorScheme.surface,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }

                    items(availableCategories, key = { it.name }) { cat ->
                        val count = categoryCounts[cat.name] ?: 0
                        val isSelected = selectedCategoryFilter.equals(cat.name, ignoreCase = true)
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                if (isSelected) {
                                    onCategoryFilterChange(null)
                                } else {
                                    onCategoryFilterChange(cat.name)
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = getCategoryIcon(cat.name),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = if (count > 0) "${cat.displayName} ($count)" else cat.displayName,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("history_category_chip_${cat.name}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.surface,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        }

        // 5. Date-Grouped Transaction History List or Empty State
        if (transactions.isEmpty()) {
            item {
                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp)
                        .testTag("history_empty_card"),
                    colors = CardDefaults.outlinedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = if (hasActiveFilter) "Tidak ada riwayat pada kategori/filter ini"
                            else "Belum ada riwayat transaksi",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (hasActiveFilter) {
                                "Ubah kategori atau tekan tombol di bawah untuk menampilkan seluruh riwayat transaksi."
                            } else {
                                "Catat pemasukan atau pengeluaran kelas untuk melihat riwayat lengkap berdasarkan tanggal dan kategori."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        if (hasActiveFilter) {
                            Button(
                                onClick = onResetFilters,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("history_empty_reset_button")
                            ) {
                                Icon(Icons.Rounded.Clear, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Tampilkan Semua Kategori")
                            }
                        } else if (!isReadOnly) {
                            Button(
                                onClick = onAddTransactionClick,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Catat Transaksi Pertama")
                            }
                        }
                    }
                }
            }
        } else {
            groupedByDate.forEach { group ->
                item(key = "header_${group.dateKey}") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarToday,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = group.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "${group.items.size} transaksi",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                items(
                    items = group.items,
                    key = { it.id }
                ) { tx ->
                    TransactionItemCard(
                        transaction = tx,
                        onClick = { onTransactionClick(tx) },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }

    if (showExportDialog && matrixSummary != null) {
        DataExportDialog(
            allTransactions = allTransactions,
            filteredTransactions = transactions,
            hasActiveFilter = hasActiveFilter,
            matrixSummary = matrixSummary,
            initialKind = ExportDataKind.TRANSACTIONS,
            onDismiss = { showExportDialog = false },
            onShowMessage = onShowMessage,
            classTitle = activeClassTitle
        )
    }
}

@Composable
private fun HistorySummaryTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFDBEAFE),
                letterSpacing = 0.4.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class DateTransactionGroup(
    val dateKey: String,
    val label: String,
    val items: List<TransactionEntity>
)

private fun groupTransactionsByDateHeader(transactions: List<TransactionEntity>): List<DateTransactionGroup> {
    if (transactions.isEmpty()) return emptyList()

    val idLocale = Locale.forLanguageTag("id-ID")
    val fullFmt = SimpleDateFormat("dd MMMM yyyy", idLocale)
    val cal = Calendar.getInstance()

    fun dayKeyOf(millis: Long): Int {
        cal.timeInMillis = millis
        return cal.get(Calendar.YEAR) * 10000 +
            (cal.get(Calendar.MONTH) + 1) * 100 +
            cal.get(Calendar.DAY_OF_MONTH)
    }

    val todayKey = dayKeyOf(System.currentTimeMillis())
    cal.add(Calendar.DAY_OF_YEAR, -1)
    val yesterdayKey = cal.get(Calendar.YEAR) * 10000 +
        (cal.get(Calendar.MONTH) + 1) * 100 +
        cal.get(Calendar.DAY_OF_MONTH)

    val sorted = transactions.sortedByDescending { it.dateMillis }
    val grouped = LinkedHashMap<Int, MutableList<TransactionEntity>>()
    for (tx in sorted) {
        val key = dayKeyOf(tx.dateMillis)
        grouped.getOrPut(key) { mutableListOf() }.add(tx)
    }

    return grouped.map { (dayKey, dayItems) ->
        val formattedDate = fullFmt.format(Date(dayItems.first().dateMillis))
        val label = when (dayKey) {
            todayKey -> "Hari Ini • $formattedDate"
            yesterdayKey -> "Kemarin • $formattedDate"
            else -> formattedDate
        }
        DateTransactionGroup(
            dateKey = dayKey.toString(),
            label = label,
            items = dayItems
        )
    }
}
