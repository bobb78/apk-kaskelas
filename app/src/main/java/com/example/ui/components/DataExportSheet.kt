package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ExportDataKind
import com.example.data.ExportFileFormat
import com.example.data.KasDataExporter
import com.example.data.TransactionEntity
import com.example.reminder.CrossMonthDuesSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DataExportDialog(
    allTransactions: List<TransactionEntity>,
    filteredTransactions: List<TransactionEntity>,
    hasActiveFilter: Boolean,
    matrixSummary: CrossMonthDuesSummary,
    initialKind: ExportDataKind = ExportDataKind.TRANSACTIONS,
    onDismiss: () -> Unit,
    onShowMessage: (String) -> Unit,
    classTitle: String = ""
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedKind by remember { mutableStateOf(initialKind) }
    var selectedFormat by remember { mutableStateOf(ExportFileFormat.XLSX) }
    var useFilteredScope by remember(hasActiveFilter) { mutableStateOf(hasActiveFilter) }
    var isExporting by remember { mutableStateOf(false) }
    var pendingSavePayload by remember { mutableStateOf<Pair<ExportDataKind, ByteArray>?>(null) }

    fun buildRowsAndBytes(kind: ExportDataKind, format: ExportFileFormat): Pair<Int, ByteArray> {
        val rows = when (kind) {
            ExportDataKind.TRANSACTIONS -> {
                val txSource = if (useFilteredScope && hasActiveFilter) filteredTransactions else allTransactions
                KasDataExporter.buildTransactionsRows(txSource)
            }
            ExportDataKind.MEMBERS_DUES -> KasDataExporter.buildMemberDuesRows(matrixSummary)
            ExportDataKind.DUES_MATRIX -> KasDataExporter.buildDuesMatrixRows(matrixSummary)
        }
        val bytes = when (format) {
            ExportFileFormat.CSV -> KasDataExporter.encodeCsvBytes(rows)
            ExportFileFormat.XLSX -> KasDataExporter.encodeXlsxBytes(kind.label, rows)
        }
        return (rows.size - 1).coerceAtLeast(0) to bytes
    }

    fun handleSaveUri(uri: android.net.Uri?, format: ExportFileFormat) {
        val payload = pendingSavePayload
        pendingSavePayload = null
        if (uri == null || payload == null) return
        scope.launch {
            isExporting = true
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        KasDataExporter.writeExportBytes(out, payload.second)
                    } ?: error("Gagal membuka berkas tujuan")
                }.isSuccess
            }
            isExporting = false
            if (ok) {
                onShowMessage("${payload.first.label} (${format.label}) berhasil disimpan!")
                onDismiss()
            } else {
                onShowMessage("Gagal menyimpan file ${format.label}.")
            }
        }
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFileFormat.CSV.mimeType)
    ) { uri ->
        handleSaveUri(uri, ExportFileFormat.CSV)
    }

    val saveXlsxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFileFormat.XLSX.mimeType)
    ) { uri ->
        handleSaveUri(uri, ExportFileFormat.XLSX)
    }

    val previewCount = when (selectedKind) {
        ExportDataKind.TRANSACTIONS -> if (useFilteredScope && hasActiveFilter) filteredTransactions.size else allTransactions.size
        ExportDataKind.MEMBERS_DUES -> matrixSummary.rows.size
        ExportDataKind.DUES_MATRIX -> matrixSummary.rows.size
    }

    AlertDialog(
        onDismissRequest = { if (!isExporting) onDismiss() },
        modifier = Modifier.testTag("data_export_dialog"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.TableChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Ekspor Data (CSV / Excel)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Pilih jenis data yang ingin diekspor:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ExportDataKind.entries.forEach { kind ->
                        FilterChip(
                            selected = selectedKind == kind,
                            onClick = { selectedKind = kind },
                            label = {
                                Text(
                                    text = kind.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (selectedKind == kind) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.testTag("export_kind_${kind.name.lowercase()}")
                        )
                    }
                }

                if (selectedKind == ExportDataKind.TRANSACTIONS && hasActiveFilter) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = useFilteredScope,
                            onClick = { useFilteredScope = true },
                            label = { Text("Sesuai Filter (${filteredTransactions.size})", fontSize = 11.sp) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = !useFilteredScope,
                            onClick = { useFilteredScope = false },
                            label = { Text("Semua (${allTransactions.size})", fontSize = 11.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Format File:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExportFileFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = selectedFormat == fmt,
                            onClick = { selectedFormat = fmt },
                            label = {
                                Text(
                                    text = fmt.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (selectedFormat == fmt) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_format_${fmt.extension}")
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "Siap ekspor: $previewCount baris data (${selectedFormat.label})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "CSV memakai UTF-8 BOM & pemisah ';' agar langsung rapi di Excel. Nomor WA wali tidak pernah disertakan dalam ekspor.",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isExporting = true
                                val (_, bytes) = withContext(Dispatchers.Default) {
                                    buildRowsAndBytes(selectedKind, selectedFormat)
                                }
                                pendingSavePayload = selectedKind to bytes
                                isExporting = false
                                val fileName = KasDataExporter.defaultFileName(selectedKind, selectedFormat, classTitle)
                                runCatching {
                                    when (selectedFormat) {
                                        ExportFileFormat.CSV -> saveCsvLauncher.launch(fileName)
                                        ExportFileFormat.XLSX -> saveXlsxLauncher.launch(fileName)
                                    }
                                }.onFailure {
                                    pendingSavePayload = null
                                    onShowMessage("Tidak dapat membuka pemilih folder perangkat.")
                                }
                            }
                        },
                        enabled = !isExporting,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("export_save_device_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SaveAlt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Simpan",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = {
                            scope.launch {
                                isExporting = true
                                val ok = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val (_, bytes) = buildRowsAndBytes(selectedKind, selectedFormat)
                                        KasDataExporter.exportToCacheAndShare(
                                            context = context,
                                            kind = selectedKind,
                                            format = selectedFormat,
                                            bytes = bytes,
                                            classTitle = classTitle
                                        )
                                    }.isSuccess
                                }
                                isExporting = false
                                if (ok) {
                                    onDismiss()
                                } else {
                                    onShowMessage("Gagal membagikan file ${selectedFormat.label}.")
                                }
                            }
                        },
                        enabled = !isExporting,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("export_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Bagikan",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isExporting
            ) {
                Text("Tutup")
            }
        }
    )
}
