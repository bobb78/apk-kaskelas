package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.FileSafetyUtils
import com.example.data.KasCategory
import com.example.data.KasRepository
import com.example.data.ReceiptImageStorage
import com.example.data.TransactionEntity
import com.example.data.TransactionType
import com.example.data.formatRupiah
import com.example.ui.theme.kasExpenseColor
import com.example.ui.theme.kasExpenseContainer
import com.example.ui.theme.kasIncomeColor
import com.example.ui.theme.kasIncomeContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditTransactionSheet(
    sheetState: SheetState,
    initialTransaction: TransactionEntity? = null,
    lockedUntilMillis: Long? = null,
    onDismiss: () -> Unit,
    onSave: (
        type: TransactionType,
        title: String,
        amount: Long,
        category: String,
        dateMillis: Long,
        personName: String,
        notes: String
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onSaveWithReceipt: ((
        type: TransactionType,
        title: String,
        amount: Long,
        category: String,
        dateMillis: Long,
        personName: String,
        notes: String,
        receiptUri: String
    ) -> Unit)? = null
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.imePadding()
    ) {
        AddTransactionFormContent(
            initialTransaction = initialTransaction,
            lockedUntilMillis = lockedUntilMillis,
            showHeader = true,
            onDismiss = onDismiss,
            onSave = onSave,
            onSaveWithReceipt = onSaveWithReceipt,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        )
    }
}

/**
 * Full-screen Composable wrapper for adding or editing a cash transaction.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionScreen(
    initialTransaction: TransactionEntity? = null,
    lockedUntilMillis: Long? = null,
    onNavigateBack: () -> Unit,
    onSave: (
        type: TransactionType,
        title: String,
        amount: Long,
        category: String,
        dateMillis: Long,
        personName: String,
        notes: String
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("add_transaction_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (initialTransaction != null) "Edit Catatan Kas" else "Catat Kas Baru",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Kembali"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        AddTransactionFormContent(
            initialTransaction = initialTransaction,
            lockedUntilMillis = lockedUntilMillis,
            showHeader = false,
            onDismiss = onNavigateBack,
            onSave = onSave,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 12.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddTransactionFormContent(
    initialTransaction: TransactionEntity? = null,
    lockedUntilMillis: Long? = null,
    showHeader: Boolean = true,
    onDismiss: () -> Unit = {},
    onSave: (
        type: TransactionType,
        title: String,
        amount: Long,
        category: String,
        dateMillis: Long,
        personName: String,
        notes: String
    ) -> Unit,
    modifier: Modifier = Modifier,
    onSaveWithReceipt: ((
        type: TransactionType,
        title: String,
        amount: Long,
        category: String,
        dateMillis: Long,
        personName: String,
        notes: String,
        receiptUri: String
    ) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEditMode = initialTransaction != null

    val initKey = initialTransaction?.id ?: -1L
    var selectedType by rememberSaveable(initKey) {
        mutableStateOf(
            if (initialTransaction != null) {
                if (initialTransaction.isIncome) TransactionType.PEMASUKAN else TransactionType.PENGELUARAN
            } else {
                TransactionType.PEMASUKAN
            }
        )
    }

    var amountText by rememberSaveable(initKey) {
        mutableStateOf(initialTransaction?.amount?.toString() ?: "")
    }

    var titleText by rememberSaveable(initKey) {
        mutableStateOf(initialTransaction?.title ?: "")
    }

    var personNameText by rememberSaveable(initKey) {
        mutableStateOf(initialTransaction?.personName ?: "")
    }

    var notesText by rememberSaveable(initKey) {
        mutableStateOf(initialTransaction?.notes ?: "")
    }

    var receiptUri by rememberSaveable(initKey) {
        mutableStateOf(initialTransaction?.receiptUri ?: "")
    }
    var receiptPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var receiptLoadAttempted by remember(receiptUri) { mutableStateOf(false) }
    var pendingCameraFilePath by rememberSaveable(initKey) { mutableStateOf<String?>(null) }
    var mediaErrorNote by rememberSaveable(initKey) { mutableStateOf<String?>(null) }

    LaunchedEffect(receiptUri) {
        receiptLoadAttempted = false
        receiptPreviewBitmap = if (receiptUri.isNotBlank()) {
            withContext(Dispatchers.IO) {
                ReceiptImageStorage.loadBitmap(context, receiptUri, 540)
            }
        } else {
            null
        }
        receiptLoadAttempted = true
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            mediaErrorNote = null
            scope.launch {
                val saveRes = withContext(Dispatchers.IO) {
                    ReceiptImageStorage.saveReceiptFromUriResult(context, uri)
                }
                saveRes.onSuccess { savedPath ->
                    receiptUri = savedPath
                }.onFailure { err ->
                    mediaErrorNote = FileSafetyUtils.toFriendlyStorageMessage(
                        err,
                        "Gagal memproses foto dari galeri."
                    )
                }
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val filePath = pendingCameraFilePath
        pendingCameraFilePath = null
        val file = filePath?.let { File(it) }
        if (success && file != null && file.exists()) {
            mediaErrorNote = null
            scope.launch {
                val saveRes = withContext(Dispatchers.IO) {
                    ReceiptImageStorage.saveReceiptFromFileResult(context, file)
                        .also { runCatching { file.delete() } }
                }
                saveRes.onSuccess { savedPath ->
                    receiptUri = savedPath
                }.onFailure { err ->
                    mediaErrorNote = FileSafetyUtils.toFriendlyStorageMessage(
                        err,
                        "Gagal menyimpan foto struk dari kamera."
                    )
                }
            }
        } else {
            runCatching { file?.delete() }
        }
    }

    fun launchCameraCapture() {
        runCatching {
            val file = ReceiptImageStorage.createCameraCaptureTempFile(context)
            val uri = ReceiptImageStorage.getCameraCaptureUri(context, file)
            pendingCameraFilePath = file.absolutePath
            takePictureLauncher.launch(uri)
        }.onFailure { err ->
            pendingCameraFilePath?.let { runCatching { File(it).delete() } }
            pendingCameraFilePath = null
            mediaErrorNote = FileSafetyUtils.toFriendlyStorageMessage(
                err,
                "Kamera tidak tersedia di perangkat ini."
            )
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            mediaErrorNote = null
            launchCameraCapture()
        } else {
            mediaErrorNote = "Izin kamera ditolak. Anda tetap dapat melampirkan foto dari Galeri."
        }
    }

    var selectedDateMillis by rememberSaveable(initKey) {
        mutableLongStateOf(initialTransaction?.dateMillis ?: System.currentTimeMillis())
    }
    var showDatePickerDialog by rememberSaveable(initKey) { mutableStateOf(false) }

    var selectedCategory by rememberSaveable(initKey) {
        mutableStateOf(
            if (initialTransaction != null && initialTransaction.type == selectedType.name) {
                KasCategory.fromString(initialTransaction.category).name
            } else {
                if (selectedType == TransactionType.PEMASUKAN) {
                    KasCategory.IURAN_MINGGUAN.name
                } else {
                    KasCategory.ATK_KELAS.name
                }
            }
        )
    }

    var errorMessage by rememberSaveable(initKey) { mutableStateOf<String?>(null) }

    val categories = remember(selectedType) {
        KasCategory.entries.filter { it.defaultType == selectedType }
    }

    val quickAmounts = listOf(2000L, 5000L, 10000L, 20000L, 50000L, 100000L)

    val quickTitleSuggestions = remember(selectedType) {
        if (selectedType == TransactionType.PEMASUKAN) {
            listOf(
                "Uang Kas Mingguan",
                "Uang Kas Bulanan",
                "Donasi Sukarela Kelas",
                "Denda Keterlambatan Piket",
                "Sisa Dana Acara"
            )
        } else {
            listOf(
                "Pembelian Alat Tulis (Spidol/Kertas)",
                "Dana Acara Kelas",
                "Alat Kebersihan Kelas",
                "Fotokopi Materi / Soal",
                "Konsumsi & Snack",
                "Dana Sosial / Jenguk"
            )
        }
    }

    val idLocale = remember { Locale.forLanguageTag("id-ID") }
    val dateFormatter = remember(idLocale) {
        SimpleDateFormat("EEEE, dd MMMM yyyy", idLocale)
    }

    val incomeClr = kasIncomeColor()
    val incomeBg = kasIncomeContainer()
    val expenseClr = kasExpenseColor()
    val expenseBg = kasExpenseContainer()

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        focusedLabelColor = MaterialTheme.colorScheme.primary,
        cursorColor = MaterialTheme.colorScheme.primary
    )

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .testTag("add_transaction_form")
    ) {
        if (showHeader) {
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
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isEditMode) Icons.Default.Description else Icons.Default.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (isEditMode) "Edit Catatan Kas" else "Catat Kas Baru",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Tutup",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }

        // 1. RadioButton Selector for Income / Expense
        Text(
            text = "Jenis Transaksi *",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .testTag("transaction_type_radio_group"),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val isIncomeSelected = selectedType == TransactionType.PEMASUKAN
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .selectable(
                        selected = isIncomeSelected,
                        role = Role.RadioButton,
                        onClick = {
                            selectedType = TransactionType.PEMASUKAN
                            selectedCategory = KasCategory.IURAN_MINGGUAN.name
                        }
                    )
                    .testTag("type_income_button"),
                color = if (isIncomeSelected) incomeBg else MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    width = if (isIncomeSelected) 1.6.dp else 1.dp,
                    color = if (isIncomeSelected) incomeClr else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isIncomeSelected,
                        onClick = null,
                        modifier = Modifier.testTag("radio_income"),
                        colors = RadioButtonDefaults.colors(
                            selectedColor = incomeClr,
                            unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Pemasukan",
                        fontWeight = FontWeight.Bold,
                        color = if (isIncomeSelected) incomeClr else MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val isExpenseSelected = selectedType == TransactionType.PENGELUARAN
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .selectable(
                        selected = isExpenseSelected,
                        role = Role.RadioButton,
                        onClick = {
                            selectedType = TransactionType.PENGELUARAN
                            selectedCategory = KasCategory.ATK_KELAS.name
                        }
                    )
                    .testTag("type_expense_button"),
                color = if (isExpenseSelected) expenseBg else MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    width = if (isExpenseSelected) 1.6.dp else 1.dp,
                    color = if (isExpenseSelected) expenseClr else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isExpenseSelected,
                        onClick = null,
                        modifier = Modifier.testTag("radio_expense"),
                        colors = RadioButtonDefaults.colors(
                            selectedColor = expenseClr,
                            unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Pengeluaran",
                        fontWeight = FontWeight.Bold,
                        color = if (isExpenseSelected) expenseClr else MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 2. Amount Input Field
        OutlinedTextField(
            value = amountText,
            onValueChange = { input ->
                val clean = input.filter { it.isDigit() }
                amountText = clean
                errorMessage = null
            },
            label = { Text("Nominal / Jumlah Uang (Rp) *") },
            prefix = {
                Text(
                    "Rp ",
                    fontWeight = FontWeight.Bold,
                    color = if (selectedType == TransactionType.PEMASUKAN) incomeClr else expenseClr
                )
            },
            placeholder = { Text("0") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("amount_input_field"),
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Quick Nominal Buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickAmounts.forEach { amt ->
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            val current = amountText.toLongOrNull() ?: 0L
                            amountText = (current + amt).toString()
                            errorMessage = null
                        },
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "+${formatRupiah(amt)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 3. Description Input Field
        OutlinedTextField(
            value = titleText,
            onValueChange = {
                titleText = it
                errorMessage = null
            },
            label = { Text("Deskripsi / Keterangan Transaksi *") },
            placeholder = { Text("Contoh: Uang Kas / Pembelian Alat Tulis") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("title_input_field"),
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors
        )

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickTitleSuggestions.forEach { suggestion ->
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            titleText = suggestion
                            errorMessage = null
                        },
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = suggestion,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 4. Date Picker Field + Quick Date Shortcuts
        Text(
            text = "Tanggal Transaksi *",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))

        OutlinedCard(
            onClick = { showDatePickerDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .testTag("date_picker_field"),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarToday,
                        contentDescription = "Pilih tanggal transaksi",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = dateFormatter.format(Date(selectedDateMillis)),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "Pilih Tanggal",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val todayMillis = System.currentTimeMillis()
            val yesterdayMillis = todayMillis - 24L * 60L * 60L * 1000L
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { selectedDateMillis = System.currentTimeMillis() }
                    .testTag("quick_date_today"),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = "Hari Ini",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { selectedDateMillis = yesterdayMillis }
                    .testTag("quick_date_yesterday"),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = "Kemarin",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        val isDateLocked = lockedUntilMillis != null && (
            selectedDateMillis <= lockedUntilMillis ||
                (initialTransaction != null && initialTransaction.dateMillis <= lockedUntilMillis)
            )
        if (isDateLocked && lockedUntilMillis != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("form_book_lock_warning")
            ) {
                Text(
                    text = "Periode dikunci s.d. ${KasRepository.formatLockDate(lockedUntilMillis)}. Pilih tanggal setelah tanggal kunci atau buka kunci terlebih dahulu di Laporan > Tutup Buku.",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 5. Person / Student Name Field
        OutlinedTextField(
            value = personNameText,
            onValueChange = { personNameText = it },
            label = {
                Text(
                    if (selectedType == TransactionType.PEMASUKAN) "Nama Pembayar / Siswa"
                    else "Penanggung Jawab / Toko (Opsional)"
                )
            },
            placeholder = {
                Text(
                    if (selectedType == TransactionType.PEMASUKAN) "Contoh: Budi (muncul di laporan share)"
                    else "Contoh: Siti (Bendahara) / Toko Makmur"
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("person_input_field"),
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 6. Category Assignment Section
        Text(
            text = if (selectedType == TransactionType.PEMASUKAN) {
                "Label Kategori Pemasukan:"
            } else {
                "Label Kategori Pengeluaran:"
            },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(8.dp))

        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("category_selection_flow"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { cat ->
                val isSelected = selectedCategory == cat.name
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedCategory = cat.name },
                    modifier = Modifier.testTag("category_chip_${cat.name}"),
                    label = {
                        Text(
                            text = cat.displayName,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = getCategoryIcon(cat.name),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        labelColor = MaterialTheme.colorScheme.onSurface,
                        iconColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 7. Optional Notes
        OutlinedTextField(
            value = notesText,
            onValueChange = { notesText = it },
            label = { Text("Catatan Tambahan (Opsional)") },
            placeholder = { Text("Detail barang, bukti nota, atau keterangan lain...") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Notes,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            maxLines = 3,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("notes_input_field"),
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 8. Receipt Photo Attachment (Camera / Gallery Photo Picker)
        Text(
            text = "Foto Bukti Nota / Struk (Opsional)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))

        OutlinedCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("receipt_attachment_card"),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val previewBmp = receiptPreviewBitmap
                if (receiptUri.isNotBlank() && previewBmp != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(RoundedCornerShape(12.dp))
                    ) {
                        Image(
                            bitmap = previewBmp.asImageBitmap(),
                            contentDescription = "Pratinjau Foto Bukti Nota",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            onClick = { receiptUri = "" },
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .testTag("remove_receipt_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Hapus Foto Nota",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(18.dp)
                            )
                        }
                    }
                } else if (receiptUri.isNotBlank()) {
                    val isMissing = receiptLoadAttempted
                    Surface(
                        color = if (isMissing) {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(if (isMissing) "edit_receipt_missing_notice" else "edit_receipt_loading_notice")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isMissing) Icons.Rounded.Info else Icons.Rounded.Receipt,
                                    contentDescription = null,
                                    tint = if (isMissing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isMissing) {
                                        "File foto struk (${receiptUri.substringAfterLast('/')}) tidak ada di perangkat ini. Unggah ulang atau hapus tautan."
                                    } else {
                                        "Memeriksa foto nota..."
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            TextButton(onClick = { receiptUri = "" }) {
                                Text("Hapus", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) {
                                launchCameraCapture()
                            } else {
                                runCatching {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }.onFailure {
                                    mediaErrorNote = "Gagal meminta izin kamera."
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("attach_receipt_camera_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Kamera",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            runCatching {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }.onFailure {
                                mediaErrorNote = "Pemilih galeri tidak tersedia pada perangkat ini."
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("attach_receipt_gallery_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Galeri",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (mediaErrorNote != null) {
                    Text(
                        text = mediaErrorNote ?: "",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        if (errorMessage != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = errorMessage ?: "",
                color = MaterialTheme.colorScheme.error,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // 9. Submit Button
        Button(
            onClick = {
                val amount = amountText.toLongOrNull()
                if (amount == null || amount <= 0) {
                    errorMessage = "Mohon masukkan nominal uang yang valid (lebih dari 0)"
                    return@Button
                }
                if (titleText.isBlank()) {
                    errorMessage = "Mohon isi deskripsi transaksi"
                    return@Button
                }

                if (onSaveWithReceipt != null) {
                    onSaveWithReceipt(
                        selectedType,
                        titleText.trim(),
                        amount,
                        selectedCategory,
                        selectedDateMillis,
                        personNameText.trim(),
                        notesText.trim(),
                        receiptUri
                    )
                } else {
                    onSave(
                        selectedType,
                        titleText.trim(),
                        amount,
                        selectedCategory,
                        selectedDateMillis,
                        personNameText.trim(),
                        notesText.trim()
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("save_transaction_button"),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(imageVector = Icons.Default.Check, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isEditMode) "Simpan Perubahan" else "Simpan Transaksi Kas",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }

    if (showDatePickerDialog) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = localMillisToUtcMidnight(selectedDateMillis)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePickerDialog = false },
            modifier = Modifier.testTag("date_picker_dialog"),
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { utcMillis ->
                            selectedDateMillis = mergeUtcDateWithLocalTime(utcMillis, selectedDateMillis)
                        }
                        showDatePickerDialog = false
                    },
                    modifier = Modifier.testTag("confirm_date_picker_button")
                ) {
                    Text("Pilih", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePickerDialog = false }) {
                    Text("Batal")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

private fun localMillisToUtcMidnight(localMillis: Long): Long {
    val localCal = Calendar.getInstance().apply { timeInMillis = localMillis }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(
            localCal.get(Calendar.YEAR),
            localCal.get(Calendar.MONTH),
            localCal.get(Calendar.DAY_OF_MONTH),
            0,
            0,
            0
        )
    }.timeInMillis
}

private fun mergeUtcDateWithLocalTime(utcDateMillis: Long, referenceLocalMillis: Long): Long {
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        timeInMillis = utcDateMillis
    }
    val refCal = Calendar.getInstance().apply {
        timeInMillis = referenceLocalMillis
    }
    return Calendar.getInstance().apply {
        set(
            utcCal.get(Calendar.YEAR),
            utcCal.get(Calendar.MONTH),
            utcCal.get(Calendar.DAY_OF_MONTH),
            refCal.get(Calendar.HOUR_OF_DAY),
            refCal.get(Calendar.MINUTE),
            refCal.get(Calendar.SECOND)
        )
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
