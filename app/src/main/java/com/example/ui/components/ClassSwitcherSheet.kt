package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ClassSettingsEntity
import com.example.data.KelasEntity
import com.example.data.defaultAcademicYear
import com.example.data.formatRupiah
import com.example.ui.theme.kasGoldColor
import com.example.ui.theme.kasGoldContainer
import com.example.ui.theme.kasIncomeColor
import com.example.ui.theme.kasIncomeContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClassSwitcherSheet(
    sheetState: SheetState,
    classes: List<KelasEntity>,
    activeClass: KelasEntity?,
    activeClassSettings: ClassSettingsEntity?,
    activeMemberCount: Int,
    projectedClosingBalance: Long,
    onDismiss: () -> Unit,
    onSelectClass: (Long) -> Unit,
    onCreateClass: (
        nama: String,
        tahunAjaran: String,
        saldoAwal: Long,
        namaSekolah: String,
        monthlyTargetAmount: Long
    ) -> Unit,
    onUpdateActiveClass: (
        nama: String,
        tahunAjaran: String,
        saldoAwal: Long,
        namaSekolah: String,
        monthlyTargetAmount: Long,
        treasurerName: String,
        presidentName: String
    ) -> Unit,
    onArchiveActiveClass: () -> Unit,
    onUnarchiveActiveClass: () -> Unit,
    onCreateNextYearClass: (
        newName: String,
        newTahunAjaran: String,
        archiveSource: Boolean
    ) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showNextYearDialog by remember { mutableStateOf(false) }
    var showArchiveConfirm by remember { mutableStateOf(false) }

    val sortedClasses = remember(classes) {
        classes.sortedWith(compareBy<KelasEntity> { it.isArchived }.thenBy { it.id })
    }
    val isCurrentArchived = activeClass?.isArchived == true
    val incomeClr = kasIncomeColor()
    val incomeBg = kasIncomeContainer()
    val goldClr = kasGoldColor()
    val goldBg = kasGoldContainer()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("class_switcher_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.School,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Pilih Kelas & Tahun Ajaran",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${classes.count { !it.isArchived }} kelas aktif • ${classes.count { it.isArchived }} arsip",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(imageVector = Icons.Rounded.Close, contentDescription = "Tutup")
                }
            }

            // Class List
            sortedClasses.forEach { cls ->
                val isSelected = cls.id == activeClass?.id
                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            onSelectClass(cls.id)
                            onDismiss()
                        }
                        .testTag("class_item_${cls.id}"),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.8.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = cls.nama,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (cls.tahunAjaran.isNotBlank()) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = cls.tahunAjaran,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            if (cls.saldoAwal != 0L) {
                                Text(
                                    text = "Saldo Awal: ${formatRupiah(cls.saldoAwal)}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (cls.isArchived) {
                                Surface(
                                    color = goldBg,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "Arsip",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = goldClr,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            } else if (isSelected) {
                                Surface(
                                    color = incomeBg,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = incomeClr,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Aktif",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = incomeClr
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            // Primary Actions for Multi-Kelas & Tutup Tahun Ajaran
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("create_class_button"),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Buat Kelas Baru", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                OutlinedButton(
                    onClick = { showEditDialog = true },
                    enabled = activeClass != null && !isCurrentArchived,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("edit_class_profile_button"),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Edit Profil Kelas", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }

            if (activeClass != null) {
                FilledTonalButton(
                    onClick = { showNextYearDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("next_year_class_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Tutup Tahun Ajaran • Buat kelas baru dari kelas ini",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = {
                        if (isCurrentArchived) {
                            onUnarchiveActiveClass()
                            onDismiss()
                        } else {
                            showArchiveConfirm = true
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("archive_class_toggle_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = if (isCurrentArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isCurrentArchived) {
                            "Buka Kembali Arsip Kelas Ini"
                        } else {
                            "Arsipkan Kelas Ini (Mode Baca-Saja)"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        var nameInput by remember { mutableStateOf("") }
        var tahunInput by remember { mutableStateOf(defaultAcademicYear()) }
        var schoolInput by remember { mutableStateOf(activeClassSettings?.namaSekolah.orEmpty()) }
        var saldoAwalInput by remember { mutableStateOf("0") }
        var targetInput by remember {
            mutableStateOf((activeClassSettings?.monthlyTargetAmount ?: 20_000L).toString())
        }
        var errMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            modifier = Modifier.testTag("create_class_dialog"),
            title = { Text("Buat Kelas Baru", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = {
                            nameInput = it
                            errMsg = null
                        },
                        label = { Text("Nama Kelas *") },
                        placeholder = { Text("Misal: X IPA 1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("class_name_input")
                    )
                    OutlinedTextField(
                        value = tahunInput,
                        onValueChange = { tahunInput = it },
                        label = { Text("Tahun Ajaran") },
                        placeholder = { Text("Misal: 2026/2027") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("class_year_input")
                    )
                    OutlinedTextField(
                        value = schoolInput,
                        onValueChange = { schoolInput = it },
                        label = { Text("Nama Sekolah (Opsional)") },
                        placeholder = { Text("Misal: SMA Negeri 1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("class_school_input")
                    )
                    OutlinedTextField(
                        value = saldoAwalInput,
                        onValueChange = { saldoAwalInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Saldo Awal (Rp)") },
                        prefix = { Text("Rp ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("class_opening_saldo_input")
                    )
                    OutlinedTextField(
                        value = targetInput,
                        onValueChange = { targetInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Target Iuran Bulanan (Rp)") },
                        prefix = { Text("Rp ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("class_target_dues_input")
                    )
                    errMsg?.let {
                        Text(text = it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (nameInput.isBlank()) {
                            errMsg = "Nama kelas wajib diisi."
                        } else {
                            onCreateClass(
                                nameInput.trim(),
                                tahunInput.trim().ifBlank { defaultAcademicYear() },
                                saldoAwalInput.toLongOrNull() ?: 0L,
                                schoolInput.trim(),
                                (targetInput.toLongOrNull() ?: 20_000L).coerceAtLeast(1_000L)
                            )
                            showCreateDialog = false
                            onDismiss()
                        }
                    },
                    modifier = Modifier.testTag("confirm_create_class_button")
                ) {
                    Text("Simpan Kelas", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Batal") }
            }
        )
    }

    if (showEditDialog && activeClass != null) {
        var nameInput by remember(activeClass) { mutableStateOf(activeClass.nama) }
        var tahunInput by remember(activeClass) { mutableStateOf(activeClass.tahunAjaran) }
        var schoolInput by remember(activeClassSettings) { mutableStateOf(activeClassSettings?.namaSekolah.orEmpty()) }
        var saldoAwalInput by remember(activeClass) { mutableStateOf(activeClass.saldoAwal.toString()) }
        var targetInput by remember(activeClassSettings) {
            mutableStateOf((activeClassSettings?.monthlyTargetAmount ?: 20_000L).toString())
        }
        var treasurerInput by remember(activeClassSettings) {
            mutableStateOf(activeClassSettings?.treasurerNameLabel ?: "Bendahara Kelas")
        }
        var presidentInput by remember(activeClassSettings) {
            mutableStateOf(activeClassSettings?.presidentNameLabel ?: "Ketua Kelas")
        }
        var errMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            modifier = Modifier.testTag("edit_class_dialog"),
            title = { Text("Edit Profil Kelas", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = {
                            nameInput = it
                            errMsg = null
                        },
                        label = { Text("Nama Kelas *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_class_name_input")
                    )
                    OutlinedTextField(
                        value = tahunInput,
                        onValueChange = { tahunInput = it },
                        label = { Text("Tahun Ajaran") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_class_year_input")
                    )
                    OutlinedTextField(
                        value = schoolInput,
                        onValueChange = { schoolInput = it },
                        label = { Text("Nama Sekolah (Opsional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_class_school_input")
                    )
                    OutlinedTextField(
                        value = saldoAwalInput,
                        onValueChange = { saldoAwalInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Saldo Awal (bukan Pemasukan)") },
                        prefix = { Text("Rp ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_class_saldo_awal_input")
                    )
                    OutlinedTextField(
                        value = targetInput,
                        onValueChange = { targetInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Target Iuran Bulanan (Rp)") },
                        prefix = { Text("Rp ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_class_target_input")
                    )
                    OutlinedTextField(
                        value = treasurerInput,
                        onValueChange = { treasurerInput = it },
                        label = { Text("Nama Bendahara") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = presidentInput,
                        onValueChange = { presidentInput = it },
                        label = { Text("Nama Ketua Kelas") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    errMsg?.let {
                        Text(text = it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (nameInput.isBlank()) {
                            errMsg = "Nama kelas tidak boleh kosong."
                        } else {
                            onUpdateActiveClass(
                                nameInput.trim(),
                                tahunInput.trim().ifBlank { defaultAcademicYear() },
                                saldoAwalInput.toLongOrNull() ?: 0L,
                                schoolInput.trim(),
                                (targetInput.toLongOrNull() ?: 20_000L).coerceAtLeast(1_000L),
                                treasurerInput.trim(),
                                presidentInput.trim()
                            )
                            showEditDialog = false
                        }
                    },
                    modifier = Modifier.testTag("confirm_edit_class_button")
                ) {
                    Text("Simpan Perubahan", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) { Text("Batal") }
            }
        )
    }

    if (showNextYearDialog && activeClass != null) {
        val suggestedYear = remember(activeClass.tahunAjaran) {
            suggestNextAcademicYear(activeClass.tahunAjaran)
        }
        var newNameInput by remember(activeClass) { mutableStateOf(activeClass.nama) }
        var newYearInput by remember(suggestedYear) { mutableStateOf(suggestedYear) }
        var archiveOld by remember { mutableStateOf(true) }
        var errMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showNextYearDialog = false },
            modifier = Modifier.testTag("next_year_class_dialog"),
            title = { Text("Tutup Tahun Ajaran", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Salin otomatis dari ${activeClass.displayTitle}:",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Text(
                                text = "• $activeMemberCount anggota berstatus Aktif (+ kontak WA wali & TTD)\n" +
                                    "• Saldo Awal baru: ${formatRupiah(projectedClosingBalance)}\n" +
                                    "• Riwayat transaksi & log audit lama TIDAK disalin",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = newNameInput,
                        onValueChange = {
                            newNameInput = it
                            errMsg = null
                        },
                        label = { Text("Nama Kelas Baru *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("next_year_name_input")
                    )
                    OutlinedTextField(
                        value = newYearInput,
                        onValueChange = {
                            newYearInput = it
                            errMsg = null
                        },
                        label = { Text("Tahun Ajaran Baru *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("next_year_tahun_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Arsipkan kelas lama",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Kelas lama menjadi mode baca-saja (bisa dibuka kembali)",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = archiveOld,
                            onCheckedChange = { archiveOld = it },
                            modifier = Modifier.testTag("next_year_archive_switch")
                        )
                    }
                    errMsg?.let {
                        Text(text = it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newNameInput.isBlank() || newYearInput.isBlank()) {
                            errMsg = "Nama kelas & tahun ajaran baru wajib diisi."
                        } else {
                            onCreateNextYearClass(newNameInput.trim(), newYearInput.trim(), archiveOld)
                            showNextYearDialog = false
                            onDismiss()
                        }
                    },
                    modifier = Modifier.testTag("confirm_next_year_button")
                ) {
                    Text("Buat Kelas Baru", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNextYearDialog = false }) { Text("Batal") }
            }
        )
    }

    if (showArchiveConfirm && activeClass != null) {
        AlertDialog(
            onDismissRequest = { showArchiveConfirm = false },
            title = { Text("Arsipkan ${activeClass.displayTitle}?") },
            text = {
                Text(
                    "Kelas yang diarsipkan berubah ke mode baca-saja: transaksi, Target Dana, opname, " +
                        "dan daftar anggota tidak dapat diubah, tetapi laporan PDF/PNG/HTML tetap dapat dibuka dan diekspor. Anda bisa membukanya kembali kapan saja."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showArchiveConfirm = false
                        onArchiveActiveClass()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.testTag("confirm_archive_class_button")
                ) {
                    Text("Arsipkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showArchiveConfirm = false }) { Text("Batal") }
            }
        )
    }
}

private fun suggestNextAcademicYear(currentYear: String): String {
    val match = Regex("""(\d{4})\s*/\s*(\d{4})""").find(currentYear.trim())
    return if (match != null) {
        val y1 = match.groupValues[1].toIntOrNull()
        val y2 = match.groupValues[2].toIntOrNull()
        if (y1 != null && y2 != null) "${y1 + 1}/${y2 + 1}" else defaultAcademicYear()
    } else {
        defaultAcademicYear()
    }
}
