package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.security.AppLockSettings
import com.example.security.KasSecurityManager
import com.example.ui.theme.kasExpenseColor
import com.example.ui.theme.kasIncomeColor
import com.example.ui.theme.kasIncomeContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecuritySettingsSheet(
    sheetState: SheetState,
    lockSettings: AppLockSettings,
    onDismiss: () -> Unit,
    onSetupPin: (pin: String, enableImmediately: Boolean) -> Boolean,
    onToggleLockEnabled: (Boolean) -> Unit,
    onToggleBiometricEnabled: (Boolean) -> Unit,
    onToggleLockOnBackground: (Boolean) -> Unit,
    onClearSecurity: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val biometricSupported = remember(context) {
        KasSecurityManager.isBiometricAvailable(context)
    }
    var showPinSetupDialog by remember { mutableStateOf(false) }

    val incomeClr = kasIncomeColor()
    val incomeBg = kasIncomeContainer()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("security_settings_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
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
                            .background(
                                if (lockSettings.lockEnabled) incomeBg
                                else MaterialTheme.colorScheme.primaryContainer
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = if (lockSettings.lockEnabled) incomeClr else MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Kunci Keamanan Aplikasi",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Lindungi catatan kas dengan Sidik Jari atau PIN",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup")
                }
            }

            // Status Banner
            Surface(
                color = if (lockSettings.lockEnabled) incomeBg else MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (lockSettings.lockEnabled) incomeClr.copy(alpha = 0.35f)
                    else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (lockSettings.lockEnabled) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = null,
                        tint = if (lockSettings.lockEnabled) incomeClr else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (lockSettings.lockEnabled) {
                            "Aktif • Catatan kas dilindungi PIN ${lockSettings.pinLength} digit" +
                                if (lockSettings.biometricEnabled && biometricSupported) " & Sidik Jari" else ""
                        } else {
                            "Belum aktif • Aktifkan kunci agar kas tidak diubah saat HP dipinjam"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (lockSettings.lockEnabled) incomeClr else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Switch 1: Enable App Lock
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Aktifkan Kunci Aplikasi",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "Minta PIN/Sidik Jari setiap kali membuka aplikasi",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = lockSettings.lockEnabled,
                    onCheckedChange = { wantEnable ->
                        if (wantEnable && !lockSettings.hasPin) {
                            showPinSetupDialog = true
                        } else {
                            onToggleLockEnabled(wantEnable)
                            onShowMessage(
                                if (wantEnable) "Kunci keamanan aplikasi diaktifkan."
                                else "Kunci keamanan aplikasi dinonaktifkan."
                            )
                        }
                    },
                    modifier = Modifier.testTag("toggle_app_lock_switch")
                )
            }

            // Switch 2: Biometric Unlock
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fingerprint,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Buka dengan Sidik Jari",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = if (biometricSupported) {
                                "Sensor biometrik tersedia di perangkat ini"
                            } else {
                                "Biometrik belum terdaftar di perangkat, gunakan PIN"
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = lockSettings.biometricEnabled,
                    enabled = lockSettings.hasPin,
                    onCheckedChange = { onToggleBiometricEnabled(it) },
                    modifier = Modifier.testTag("toggle_biometric_switch")
                )
            }

            // Switch 3: Auto-lock on background
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Kunci Otomatis Saat Keluar",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Otomatis terkunci ketika berpindah ke aplikasi lain",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = lockSettings.lockOnBackground,
                    enabled = lockSettings.lockEnabled,
                    onCheckedChange = { onToggleLockOnBackground(it) },
                    modifier = Modifier.testTag("toggle_lock_background_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = { showPinSetupDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("setup_pin_button"),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (lockSettings.hasPin) "Ubah PIN" else "Buat PIN",
                        fontWeight = FontWeight.Bold
                    )
                }

                if (lockSettings.hasPin) {
                    OutlinedButton(
                        onClick = {
                            onClearSecurity()
                            onShowMessage("PIN & kunci aplikasi dihapus.")
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("clear_pin_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = kasExpenseColor())
                    ) {
                        Text("Hapus PIN", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showPinSetupDialog) {
        PinSetupDialog(
            onDismiss = { showPinSetupDialog = false },
            onConfirmPin = { newPin ->
                val ok = onSetupPin(newPin, true)
                if (ok) {
                    showPinSetupDialog = false
                    onShowMessage("PIN ${newPin.length} digit disimpan & Kunci Aplikasi aktif!")
                }
            }
        )
    }
}

@Composable
private fun PinSetupDialog(
    onDismiss: () -> Unit,
    onConfirmPin: (String) -> Unit
) {
    var pin1 by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("pin_setup_dialog"),
        title = { Text("Atur PIN Keamanan", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Masukkan 4 hingga 6 angka PIN untuk membuka aplikasi Kas Kelas.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pin1,
                    onValueChange = { input ->
                        pin1 = input.filter { it.isDigit() }.take(6)
                        err = null
                    },
                    label = { Text("PIN Baru (4–6 digit)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pin_new_input")
                )
                OutlinedTextField(
                    value = pin2,
                    onValueChange = { input ->
                        pin2 = input.filter { it.isDigit() }.take(6)
                        err = null
                    },
                    label = { Text("Konfirmasi PIN Baru") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pin_confirm_input")
                )
                if (err != null) {
                    Text(text = err!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (pin1.length !in 4..6) {
                        err = "PIN harus terdiri dari 4 sampai 6 angka"
                        return@Button
                    }
                    if (pin1 != pin2) {
                        err = "Konfirmasi PIN tidak cocok"
                        return@Button
                    }
                    onConfirmPin(pin1)
                },
                modifier = Modifier.testTag("save_pin_dialog_button")
            ) {
                Text("Simpan PIN", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
