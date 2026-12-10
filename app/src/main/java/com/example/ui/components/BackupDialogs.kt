package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.backup.ModePreviewCounts
import com.example.backup.RestoreMode
import com.example.backup.RestorePreviewSummary
import com.example.data.formatRupiah
import com.example.ui.theme.kasExpenseColor
import com.example.ui.theme.kasGoldColor
import com.example.ui.theme.kasGoldContainer
import com.example.ui.theme.kasIncomeColor
import com.example.ui.theme.kasIncomeContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupExportOptionsDialog(
    title: String = "Buat Arsip Backup (.zip)",
    confirmLabel: String = "Lanjutkan & Simpan",
    onDismiss: () -> Unit,
    onConfirm: (password: String?) -> Unit
) {
    var encryptEnabled by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val goldColor = kasGoldColor()
    val goldContainer = kasGoldContainer()
    val expenseColor = kasExpenseColor()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("backup_export_options_dialog"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Archive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Arsip .zip berisi data.json (transaksi, anggota, target dana & setoran), foto bukti nota (JPEG terkompresi), serta manifest.json dengan checksum SHA-256.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Enkripsi Password (AES-256-GCM)",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Opsional: kunci file backup dengan PBKDF2 600.000 iterasi",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = encryptEnabled,
                            onCheckedChange = {
                                encryptEnabled = it
                                validationError = null
                            },
                            modifier = Modifier.testTag("backup_encrypt_switch")
                        )
                    }
                }

                if (encryptEnabled) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            validationError = null
                        },
                        label = { Text("Password Enkripsi") },
                        singleLine = true,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (passwordVisible) "Sembunyikan password" else "Tampilkan password"
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_password_input")
                    )

                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = {
                            confirmPassword = it
                            validationError = null
                        },
                        label = { Text("Konfirmasi Password") },
                        singleLine = true,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_password_confirm_input")
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = goldContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, goldColor.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = goldColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Penting: Password tidak disimpan di perangkat. Lupa password = backup tak bisa dibuka.",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (validationError != null) {
                        Text(
                            text = validationError!!,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = expenseColor
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (encryptEnabled) {
                        when {
                            password.length < 4 -> {
                                validationError = "Password minimal 4 karakter."
                                return@Button
                            }
                            password != confirmPassword -> {
                                validationError = "Konfirmasi password tidak cocok."
                                return@Button
                            }
                            else -> onConfirm(password)
                        }
                    } else {
                        onConfirm(null)
                    }
                },
                modifier = Modifier.testTag("confirm_backup_export_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun RestorePasswordDialog(
    sourceLabel: String,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (password: String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val expenseColor = kasExpenseColor()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("restore_password_dialog"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Backup Terenkripsi",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "File '$sourceLabel' dilindungi enkripsi AES-256-GCM. Masukkan password untuk memverifikasi dan membuka pratinjau.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password Backup") },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (visible) "Sembunyikan password" else "Tampilkan password"
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("restore_password_input")
                )

                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = expenseColor.copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("restore_password_error")
                    ) {
                        Text(
                            text = errorMessage,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = expenseColor,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (password.isNotEmpty()) {
                        onConfirm(password)
                    }
                },
                enabled = password.isNotEmpty(),
                modifier = Modifier.testTag("confirm_restore_password_button")
            ) {
                Text("Buka & Verifikasi")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun RestorePreviewDialog(
    preview: RestorePreviewSummary,
    isBusy: Boolean = false,
    onDismiss: () -> Unit,
    onConfirmRestore: (RestoreMode) -> Unit
) {
    var selectedMode by remember { mutableStateOf(RestoreMode.MERGE_MISSING) }
    val activeCounts: ModePreviewCounts = if (selectedMode == RestoreMode.MERGE_MISSING) {
        preview.mergePreview
    } else {
        preview.replacePreview
    }

    val idLocale = remember { Locale.forLanguageTag("id-ID") }
    val dateFmt = remember(idLocale) { SimpleDateFormat("dd MMM yyyy", idLocale) }
    val dateTimeFmt = remember(idLocale) { SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale) }

    val incomeColor = kasIncomeColor()
    val incomeContainer = kasIncomeContainer()
    val expenseColor = kasExpenseColor()

    val rangeText = if (preview.dateRangeStartMillis != null && preview.dateRangeEndMillis != null) {
        "${dateFmt.format(Date(preview.dateRangeStartMillis))} – ${dateFmt.format(Date(preview.dateRangeEndMillis))}"
    } else {
        "Tidak ada transaksi"
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        modifier = Modifier.testTag("restore_preview_dialog"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = incomeColor
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Pratinjau Pemulihan Data",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Verified metadata summary
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = incomeContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, incomeColor.copy(alpha = 0.32f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "Checksum & Skema Terverifikasi",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = incomeColor
                        )
                        Text(
                            text = "Sumber: ${preview.sourceLabel}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val formatLabel = buildString {
                            append(if (preview.isZipArchive) "Arsip .zip" else "JSON v2.0/v2.1")
                            if (preview.isEncrypted) append(" (Terenkripsi)")
                            if (!preview.backupAppVersion.isNullOrBlank()) append(" • v${preview.backupAppVersion}")
                            append(" • Skema #${preview.backupSchemaVersion}")
                        }
                        Text(
                            text = formatLabel,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Dibuat: ${dateTimeFmt.format(Date(preview.backupCreatedAtMillis))}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Rentang Tanggal: $rangeText",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Lampiran: ${preview.photosCount} foto nota • ${preview.classesCount.coerceAtLeast(1)} kelas • ${preview.signaturesCount} TTD",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Mode selection cards
                Text(
                    text = "Pilih Mode Pemulihan:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                OutlinedCard(
                    onClick = { selectedMode = RestoreMode.MERGE_MISSING },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("preview_mode_merge"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        width = if (selectedMode == RestoreMode.MERGE_MISSING) 2.dp else 1.dp,
                        color = if (selectedMode == RestoreMode.MERGE_MISSING) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    )
                ) {
                    Column(modifier = Modifier.padding(11.dp)) {
                        Text(
                            text = RestoreMode.MERGE_MISSING.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = RestoreMode.MERGE_MISSING.description,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedCard(
                    onClick = { selectedMode = RestoreMode.REPLACE_ALL },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("preview_mode_replace"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        width = if (selectedMode == RestoreMode.REPLACE_ALL) 2.dp else 1.dp,
                        color = if (selectedMode == RestoreMode.REPLACE_ALL) {
                            expenseColor
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    )
                ) {
                    Column(modifier = Modifier.padding(11.dp)) {
                        Text(
                            text = RestoreMode.REPLACE_ALL.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = expenseColor
                        )
                        Text(
                            text = RestoreMode.REPLACE_ALL.description,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Detailed counts & resulting balance preview
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Dampak Perubahan Data:",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        PreviewCountRow(
                            label = "Transaksi Kas",
                            added = activeCounts.transactionsAdded,
                            replaced = activeCounts.transactionsReplaced,
                            skipped = activeCounts.transactionsSkipped
                        )
                        PreviewCountRow(
                            label = "Target Dana (Goals)",
                            added = activeCounts.goalsAdded,
                            replaced = activeCounts.goalsReplaced,
                            skipped = activeCounts.goalsSkipped
                        )
                        PreviewCountRow(
                            label = "Setoran Target",
                            added = activeCounts.contributionsAdded,
                            replaced = activeCounts.contributionsReplaced,
                            skipped = activeCounts.contributionsSkipped
                        )
                        PreviewCountRow(
                            label = "Anggota Kelas",
                            added = activeCounts.rosterAdded,
                            replaced = activeCounts.rosterReplaced,
                            skipped = activeCounts.rosterSkipped
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Saldo Kas Hasil",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = formatRupiah(activeCounts.resultingBalance),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                color = if (activeCounts.resultingBalance >= 0L) incomeColor else expenseColor,
                                modifier = Modifier.testTag("preview_resulting_balance")
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Auto-backup pre_restore dibuat otomatis & pemulihan berjalan dalam 1 transaksi atomik Room (gagal = rollback total).",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmRestore(selectedMode) },
                enabled = !isBusy,
                colors = if (selectedMode == RestoreMode.REPLACE_ALL) {
                    ButtonDefaults.buttonColors(containerColor = expenseColor)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.testTag("confirm_execute_restore_button")
            ) {
                Text(if (isBusy) "Memulihkan..." else "Pulihkan Sekarang")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBusy
            ) {
                Text("Batal")
            }
        }
    )
}

@Composable
private fun PreviewCountRow(
    label: String,
    added: Int,
    replaced: Int,
    skipped: Int
) {
    val summaryText = buildList {
        if (added > 0) add("+$added ditambah")
        if (replaced > 0) add("$replaced diganti")
        if (skipped > 0) add("$skipped dilewati")
        if (isEmpty()) add("0 berubah")
    }.joinToString(" • ")

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = summaryText,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
