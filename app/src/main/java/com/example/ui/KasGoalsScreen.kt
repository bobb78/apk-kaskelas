package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.GoalContributionEntity
import com.example.data.GoalEntity
import com.example.data.GoalPresetCategory
import com.example.data.formatRupiah
import com.example.ui.theme.GeoBrandBlue
import com.example.ui.theme.GeoNavy
import com.example.ui.theme.GeoSoftBlueContainer
import com.example.ui.theme.LocalKasIsDark
import com.example.ui.theme.kasExpenseColor
import com.example.ui.theme.kasIncomeColor
import com.example.ui.theme.kasIncomeContainer

@Composable
fun KasGoalsScreen(
    viewModel: KasViewModel,
    onNavigateBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onNavigateBack() }

    val goals by viewModel.allGoals.collectAsStateWithLifecycle()
    val contributions by viewModel.allGoalContributions.collectAsStateWithLifecycle()
    val totalCollected by viewModel.totalGoalsCollected.collectAsStateWithLifecycle()
    val isArchived by viewModel.isActiveClassArchived.collectAsStateWithLifecycle()

    KasGoalsContent(
        goals = goals,
        contributions = contributions,
        totalCollected = totalCollected,
        isReadOnly = isArchived,
        onNavigateBack = onNavigateBack,
        onSaveGoal = { existing, title, target, iconKey, catLabel, notes ->
            viewModel.addOrUpdateGoal(
                existingGoal = existing,
                title = title,
                targetAmount = target,
                iconKey = iconKey,
                categoryLabel = catLabel,
                notes = notes
            )
            onShowMessage(
                if (existing != null) "Kantong target '$title' diperbarui!"
                else "Kantong target '$title' dibuat!"
            )
        },
        onDeleteGoal = { goal ->
            viewModel.deleteGoal(goal)
            onShowMessage("Kantong target '${goal.title}' dihapus.")
        },
        onRecordContribution = { goalId, name, amount, isWithdraw, notes ->
            viewModel.recordGoalContribution(
                goalId = goalId,
                contributorName = name,
                amount = amount,
                isWithdrawal = isWithdraw,
                notes = notes
            ) { ok, msg ->
                if (ok) {
                    onShowMessage(
                        if (isWithdraw) "Penarikan dana ${formatRupiah(amount)} dicatat."
                        else "Setoran target dana ${formatRupiah(amount)} tercatat!"
                    )
                } else {
                    onShowMessage(msg)
                }
            }
        },
        modifier = modifier
    )
}

@Composable
fun KasGoalsContent(
    goals: List<GoalEntity>,
    contributions: List<GoalContributionEntity>,
    totalCollected: Long,
    onNavigateBack: () -> Unit,
    onSaveGoal: (
        existing: GoalEntity?,
        title: String,
        targetAmount: Long,
        iconKey: String,
        categoryLabel: String,
        notes: String
    ) -> Unit,
    onDeleteGoal: (GoalEntity) -> Unit,
    onRecordContribution: (
        goalId: Long,
        contributorName: String,
        amount: Long,
        isWithdrawal: Boolean,
        notes: String
    ) -> Unit,
    isReadOnly: Boolean = false,
    modifier: Modifier = Modifier
) {
    var showCreateEditDialog by remember { mutableStateOf(false) }
    var editingGoal by remember { mutableStateOf<GoalEntity?>(null) }
    var activeContributionGoal by remember { mutableStateOf<Pair<GoalEntity, Boolean>?>(null) } // Goal + isWithdrawal
    var deletingGoal by remember { mutableStateOf<GoalEntity?>(null) }

    val heroBg = if (LocalKasIsDark.current) Color(0xFF0E233B) else GeoNavy
    val incomeClr = kasIncomeColor()
    val incomeBg = kasIncomeContainer()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("kas_goals_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Back Row + Action Button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.testTag("goals_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Kembali ke Beranda",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Kembali ke Beranda", fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        editingGoal = null
                        showCreateEditDialog = true
                    },
                    enabled = !isReadOnly,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("add_goal_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Buat Kantong", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (isReadOnly) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("goals_readonly_banner")
                ) {
                    Text(
                        text = "Mode Arsip (Baca-Saja): Kantong Target Dana & setor/tarik tidak dapat diubah sebelum kelas dibuka kembali.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        // Hero Banner
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("goals_hero_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = heroBg),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(GeoBrandBlue),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Savings,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Kantong Target Dana (Goals)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = Color.White
                            )
                            Text(
                                text = "Dana terpisah di luar kas harian (Acara, Kado Guru, Study Tour)",
                                fontSize = 11.sp,
                                color = GeoSoftBlueContainer.copy(alpha = 0.9f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Total Dana Terkumpul (Semua Kantong)",
                        fontSize = 11.sp,
                        color = GeoSoftBlueContainer.copy(alpha = 0.85f)
                    )
                    Text(
                        text = formatRupiah(totalCollected),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    val completedCount = goals.count { it.isCompleted }
                    Text(
                        text = "${goals.size} kantong aktif • $completedCount target tercapai",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFBAE6FD)
                    )
                }
            }
        }

        if (goals.isEmpty()) {
            item {
                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("empty_goals_card"),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Savings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text(
                            text = "Belum Ada Kantong Target Dana",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Pisahkan pengumpulan dana khusus seperti acara kelas, kado wali kelas, atau study tour agar tidak tercampur kas harian.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = {
                                editingGoal = null
                                showCreateEditDialog = true
                            },
                            enabled = !isReadOnly,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("empty_create_goal_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Buat Kantong Pertama", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            items(goals, key = { it.id }) { goal ->
                val goalContributions = contributions.filter { it.goalId == goal.id }
                GoalBucketCard(
                    goal = goal,
                    contributions = goalContributions,
                    incomeClr = incomeClr,
                    incomeBg = incomeBg,
                    isReadOnly = isReadOnly,
                    onDeposit = { activeContributionGoal = goal to false },
                    onWithdraw = { activeContributionGoal = goal to true },
                    onEdit = {
                        editingGoal = goal
                        showCreateEditDialog = true
                    },
                    onDelete = { deletingGoal = goal }
                )
            }
        }
    }

    if (showCreateEditDialog) {
        AddEditGoalDialog(
            initialGoal = editingGoal,
            onDismiss = { showCreateEditDialog = false },
            onSave = { title, target, iconKey, catLabel, notes ->
                onSaveGoal(editingGoal, title, target, iconKey, catLabel, notes)
                showCreateEditDialog = false
            }
        )
    }

    activeContributionGoal?.let { (goal, isWithdraw) ->
        GoalContributionDialog(
            goal = goal,
            isWithdrawal = isWithdraw,
            onDismiss = { activeContributionGoal = null },
            onConfirm = { name, amount, notes ->
                onRecordContribution(goal.id, name, amount, isWithdraw, notes)
                activeContributionGoal = null
            }
        )
    }

    deletingGoal?.let { goal ->
        AlertDialog(
            onDismissRequest = { deletingGoal = null },
            title = { Text("Hapus Kantong Target?") },
            text = { Text("Hapus kantong \"${goal.title}\"? Riwayat setoran di kantong ini juga akan terhapus.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteGoal(goal)
                        deletingGoal = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kasExpenseColor())
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingGoal = null }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun GoalBucketCard(
    goal: GoalEntity,
    contributions: List<GoalContributionEntity>,
    incomeClr: Color,
    incomeBg: Color,
    onDeposit: () -> Unit,
    onWithdraw: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    isReadOnly: Boolean = false
) {
    val expenseClr = kasExpenseColor()
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("goal_card_${goal.id}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (goal.isCompleted) incomeClr.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(
                                if (goal.isCompleted) incomeBg
                                else MaterialTheme.colorScheme.primaryContainer
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = goalCategoryIcon(goal.iconKey),
                            contentDescription = goal.categoryLabel,
                            tint = if (goal.isCompleted) incomeClr else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = goal.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = goal.categoryLabel,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = if (goal.isCompleted) incomeBg else MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (goal.isCompleted) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = incomeClr,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text(
                                text = "${goal.percentInt}%",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (goal.isCompleted) incomeClr else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(
                        onClick = onEdit,
                        enabled = !isReadOnly,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("goal_edit_${goal.id}")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit target", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = onDelete,
                        enabled = !isReadOnly,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("goal_delete_${goal.id}")
                    ) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "Hapus target",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { goal.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp)),
                color = if (goal.isCompleted) incomeClr else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Terkumpul", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = formatRupiah(goal.currentAmount),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (goal.isCompleted) incomeClr else MaterialTheme.colorScheme.primary
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (goal.isCompleted) "Status" else "Target (${formatRupiah(goal.targetAmount)})",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (goal.isCompleted) "Target Tercapai!" else "Kurang ${formatRupiah(goal.remainingAmount)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (goal.isCompleted) incomeClr else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (goal.notes.isNotBlank()) {
                Text(
                    text = goal.notes,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (contributions.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Aktivitas Terakhir (${contributions.size})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        contributions.take(3).forEach { item ->
                            val sign = if (item.isWithdrawal) "- " else "+ "
                            val clr = if (item.isWithdrawal) expenseClr else incomeClr
                            val actor = item.contributorName.ifBlank { if (item.isWithdrawal) "Penarikan" else "Setoran" }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "$actor (${item.shortDateFormatted})",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "$sign${formatRupiah(item.amount)}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = clr
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onWithdraw,
                    enabled = !isReadOnly && goal.currentAmount > 0L,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("goal_withdraw_${goal.id}"),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Tarik Dana", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                FilledTonalButton(
                    onClick = onDeposit,
                    enabled = !isReadOnly,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("goal_deposit_${goal.id}"),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Setor Dana", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun AddEditGoalDialog(
    initialGoal: GoalEntity?,
    onDismiss: () -> Unit,
    onSave: (title: String, targetAmount: Long, iconKey: String, categoryLabel: String, notes: String) -> Unit
) {
    var title by remember(initialGoal) { mutableStateOf(initialGoal?.title ?: "") }
    var targetText by remember(initialGoal) { mutableStateOf(initialGoal?.targetAmount?.toString() ?: "") }
    var selectedPreset by remember(initialGoal) {
        mutableStateOf(
            initialGoal?.let { GoalPresetCategory.fromKey(it.iconKey) }
                ?: GoalPresetCategory.ACARA_KELAS
        )
    }
    var notes by remember(initialGoal) { mutableStateOf(initialGoal?.notes ?: "") }
    var err by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .testTag("add_edit_goal_dialog"),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (initialGoal != null) "Edit Kantong Target" else "Buat Kantong Target Dana",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; err = null },
                    label = { Text("Nama Target *") },
                    placeholder = { Text("Misal: Kado Hari Guru / Study Tour") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("goal_title_input")
                )

                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = it.filter { ch -> ch.isDigit() }; err = null },
                    label = { Text("Nominal Target (Rp) *") },
                    prefix = { Text("Rp ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("goal_target_input")
                )

                Text(
                    text = "Kategori Tujuan:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GoalPresetCategory.entries.forEach { preset ->
                        FilterChip(
                            selected = selectedPreset == preset,
                            onClick = { selectedPreset = preset },
                            label = { Text(preset.label, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan (Opsional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (err != null) {
                    Text(text = err!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Batal") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val amt = targetText.toLongOrNull()
                            if (title.isBlank()) {
                                err = "Nama target harus diisi"
                                return@Button
                            }
                            if (amt == null || amt <= 0L) {
                                err = "Nominal target harus lebih dari 0"
                                return@Button
                            }
                            onSave(title, amt, selectedPreset.key, selectedPreset.label, notes)
                        },
                        modifier = Modifier.testTag("save_goal_dialog_button")
                    ) {
                        Text("Simpan", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalContributionDialog(
    goal: GoalEntity,
    isWithdrawal: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (contributorName: String, amount: Long, notes: String) -> Unit
) {
    var contributor by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .testTag("goal_contribution_dialog"),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isWithdrawal) "Tarik Dana: ${goal.title}" else "Setor Dana: ${goal.title}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { ch -> ch.isDigit() }; err = null },
                    label = { Text("Nominal (Rp) *") },
                    prefix = { Text("Rp ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("goal_contrib_amount_input")
                )

                OutlinedTextField(
                    value = contributor,
                    onValueChange = { contributor = it },
                    label = {
                        Text(if (isWithdrawal) "Penerima / Penanggung Jawab" else "Nama Penyetor / Siswa")
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("goal_contrib_name_input")
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Keterangan (Opsional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (err != null) {
                    Text(text = err!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Batal") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val amt = amountText.toLongOrNull()
                            if (amt == null || amt <= 0L) {
                                err = "Masukkan nominal yang valid"
                                return@Button
                            }
                            if (isWithdrawal && amt > goal.currentAmount) {
                                err = "Saldo kantong tidak mencukupi (tersedia ${formatRupiah(goal.currentAmount)})"
                                return@Button
                            }
                            onConfirm(contributor, amt, notes)
                        },
                        modifier = Modifier.testTag("confirm_goal_contribution_button")
                    ) {
                        Text(if (isWithdrawal) "Tarik" else "Setor", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private fun goalCategoryIcon(key: String): ImageVector {
    return when (GoalPresetCategory.fromKey(key)) {
        GoalPresetCategory.ACARA_KELAS -> Icons.Rounded.Celebration
        GoalPresetCategory.KADO_WALI_KELAS -> Icons.Rounded.CardGiftcard
        GoalPresetCategory.STUDY_TOUR -> Icons.Rounded.DirectionsBus
        GoalPresetCategory.PERLENGKAPAN -> Icons.Rounded.Inventory2
        GoalPresetCategory.SOSIAL -> Icons.Rounded.Favorite
        GoalPresetCategory.LAINNYA -> Icons.Rounded.Savings
    }
}
