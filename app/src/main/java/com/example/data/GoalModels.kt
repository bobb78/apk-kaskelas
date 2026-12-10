package com.example.data

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val GOAL_ID_LOCALE: Locale = Locale.forLanguageTag("id-ID")

@Keep
enum class GoalPresetCategory(val key: String, val label: String) {
    ACARA_KELAS("EVENT", "Acara Kelas"),
    KADO_WALI_KELAS("GIFT", "Kado Wali Kelas"),
    STUDY_TOUR("TOUR", "Study Tour"),
    PERLENGKAPAN("SUPPLIES", "Perlengkapan Kelas"),
    SOSIAL("SOCIAL", "Dana Sosial"),
    LAINNYA("SAVINGS", "Target Lainnya");

    companion object {
        fun fromKey(key: String): GoalPresetCategory {
            return entries.find { it.key.equals(key, ignoreCase = true) }
                ?: entries.find { it.label.equals(key, ignoreCase = true) }
                ?: ACARA_KELAS
        }
    }
}

@Keep
@Entity(
    tableName = "goals",
    foreignKeys = [
        ForeignKey(
            entity = KelasEntity::class,
            parentColumns = ["id"],
            childColumns = ["kelasId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["kelasId"])
    ]
)
data class GoalEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val targetAmount: Long,
    val currentAmount: Long = 0L,
    val iconKey: String = GoalPresetCategory.ACARA_KELAS.key,
    val categoryLabel: String = GoalPresetCategory.ACARA_KELAS.label,
    val targetDateMillis: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val notes: String = "",
    val isCompleted: Boolean = false,
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString(),
    @ColumnInfo(defaultValue = "1")
    val kelasId: Long = 1L
) {
    val progressFraction: Float
        get() = if (targetAmount > 0L) {
            (currentAmount.toFloat() / targetAmount.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val percentInt: Int
        get() = when {
            targetAmount <= 0L || currentAmount <= 0L -> 0
            currentAmount >= targetAmount -> 100
            else -> ((currentAmount * 100L) / targetAmount).toInt().coerceIn(0, 100)
        }

    val remainingAmount: Long
        get() = (targetAmount - currentAmount).coerceAtLeast(0L)

    val formattedTargetDate: String?
        get() = targetDateMillis?.let {
            SimpleDateFormat("dd MMM yyyy", GOAL_ID_LOCALE).format(Date(it))
        }
}

@Keep
@Entity(
    tableName = "goal_contributions",
    foreignKeys = [
        ForeignKey(
            entity = GoalEntity::class,
            parentColumns = ["id"],
            childColumns = ["goalId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = KelasEntity::class,
            parentColumns = ["id"],
            childColumns = ["kelasId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["goalId"]),
        Index(value = ["uuid"], unique = true),
        Index(value = ["kelasId"])
    ]
)
data class GoalContributionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val goalId: Long,
    val contributorName: String = "",
    val amount: Long,
    val isWithdrawal: Boolean = false,
    val dateMillis: Long = System.currentTimeMillis(),
    val notes: String = "",
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString(),
    @ColumnInfo(defaultValue = "1")
    val kelasId: Long = 1L
) {
    val shortDateFormatted: String
        get() = SimpleDateFormat("dd MMM yyyy", GOAL_ID_LOCALE).format(Date(dateMillis))
}
