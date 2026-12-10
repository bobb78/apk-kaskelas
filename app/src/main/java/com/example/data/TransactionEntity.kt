package com.example.data

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigInteger
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val INDONESIAN_LOCALE: Locale = Locale.forLanguageTag("id-ID")
private val RUPIAH_DECIMAL_SYMBOLS: DecimalFormatSymbols = DecimalFormatSymbols(Locale.US).apply {
    groupingSeparator = '.'
    decimalSeparator = ','
}

@Keep
enum class TransactionType(val displayName: String) {
    PEMASUKAN("Pemasukan"),
    PENGELUARAN("Pengeluaran")
}

@Keep
enum class KasCategory(val displayName: String, val iconName: String, val defaultType: TransactionType) {
    // Pemasukan categories
    IURAN_MINGGUAN("Uang Kas", "payments", TransactionType.PEMASUKAN),
    IURAN_BULANAN("Uang Kas Bulanan", "calendar_month", TransactionType.PEMASUKAN),
    DONASI("Donasi / Sukarela", "volunteer_activism", TransactionType.PEMASUKAN),
    DENDA("Denda / Keterlambatan", "gavel", TransactionType.PEMASUKAN),
    SISA_ACARA("Sisa Dana Acara", "savings", TransactionType.PEMASUKAN),
    PEMASUKAN_LAIN("Pemasukan Lainnya", "add_circle", TransactionType.PEMASUKAN),

    // Pengeluaran categories
    ATK_KELAS("Pembelian Alat Tulis", "edit", TransactionType.PENGELUARAN),
    ACARA_KELAS("Acara Kelas", "celebration", TransactionType.PENGELUARAN),
    KEBERSIHAN("Kebersihan Kelas", "cleaning_services", TransactionType.PENGELUARAN),
    FOTOKOPI("Fotokopi & Materi", "print", TransactionType.PENGELUARAN),
    KONSUMSI("Konsumsi & Snack", "restaurant", TransactionType.PENGELUARAN),
    SOSIAL("Dana Sosial / Jenguk", "favorite", TransactionType.PENGELUARAN),
    DEKORASI("Dekorasi & Mading", "brush", TransactionType.PENGELUARAN),
    PENGELUARAN_LAIN("Pengeluaran Lainnya", "remove_circle", TransactionType.PENGELUARAN),
    PENYESUAIAN_OPNAME("Penyesuaian Opname", "tune", TransactionType.PENGELUARAN);

    companion object {
        fun entriesFor(type: TransactionType?): List<KasCategory> {
            return when (type) {
                null -> entries
                TransactionType.PEMASUKAN -> entries.filter {
                    it.defaultType == TransactionType.PEMASUKAN || it == PENYESUAIAN_OPNAME
                }
                TransactionType.PENGELUARAN -> entries.filter { it.defaultType == TransactionType.PENGELUARAN }
            }
        }

        fun fromString(name: String): KasCategory {
            val trimmed = name.trim()
            return entries.find { it.name.equals(trimmed, ignoreCase = true) }
                ?: entries.find { it.displayName.equals(trimmed, ignoreCase = true) }
                ?: when {
                    trimmed.equals("Iuran Kas Mingguan", ignoreCase = true) -> IURAN_MINGGUAN
                    trimmed.equals("Iuran Kas Bulanan", ignoreCase = true) -> IURAN_BULANAN
                    trimmed.equals("Sisa Dana Kegiatan", ignoreCase = true) -> SISA_ACARA
                    trimmed.equals("Spidol & Alat Tulis", ignoreCase = true) -> ATK_KELAS
                    trimmed.equals("Sapu & Kebersihan", ignoreCase = true) -> KEBERSIHAN
                    trimmed.equals("Jenguk Teman / Sosial", ignoreCase = true) -> SOSIAL
                    trimmed.equals("Penyesuaian Opname", ignoreCase = true) -> PENYESUAIAN_OPNAME
                    else -> PEMASUKAN_LAIN
                }
        }
    }
}

@Keep
@Entity(
    tableName = "transactions",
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
        Index(value = ["kelasId"]),
        Index(value = ["kelasId", "deletedAt", "dateMillis"])
    ]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val type: String, // "PEMASUKAN" or "PENGELUARAN"
    val title: String,
    val amount: Long,
    val category: String,
    val dateMillis: Long = System.currentTimeMillis(),
    val personName: String = "", // Nama Siswa / Pengurus / PIC
    val notes: String = "",
    val receiptUri: String = "", // Path internal foto bukti nota / struk
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString(),
    @ColumnInfo(defaultValue = "NULL")
    val deletedAt: Long? = null,
    @ColumnInfo(defaultValue = "''")
    val receiptNumber: String = "",
    @ColumnInfo(defaultValue = "1")
    val kelasId: Long = 1L
) {
    val isIncome: Boolean
        get() = type.equals(TransactionType.PEMASUKAN.name, ignoreCase = true)

    val isDeleted: Boolean
        get() = deletedAt != null

    val transactionType: TransactionType
        get() = if (isIncome) TransactionType.PEMASUKAN else TransactionType.PENGELUARAN

    val hasReceipt: Boolean
        get() = receiptUri.isNotBlank()

    val formattedAmount: String
        get() = formatRupiah(amount)

    val formattedDate: String
        get() {
            val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", INDONESIAN_LOCALE)
            return sdf.format(Date(dateMillis))
        }

    val shortDateFormatted: String
        get() {
            val sdf = SimpleDateFormat("dd MMM yyyy", INDONESIAN_LOCALE)
            return sdf.format(Date(dateMillis))
        }

    val dateOnlyFormatted: String
        get() {
            val sdf = SimpleDateFormat("dd MMMM yyyy", INDONESIAN_LOCALE)
            return sdf.format(Date(dateMillis))
        }
}

fun formatRupiah(amount: Long): String {
    val decimalFormat = DecimalFormat("#,##0", RUPIAH_DECIMAL_SYMBOLS)
    val formattedNumber = if (amount == Long.MIN_VALUE) {
        decimalFormat.format(BigInteger.valueOf(amount).abs())
    } else {
        val absVal = if (amount < 0L) -amount else amount
        decimalFormat.format(absVal)
    }
    return if (amount < 0L) "-Rp $formattedNumber" else "Rp $formattedNumber"
}

fun formatRupiahCompact(amount: Long): String {
    val sign = if (amount < 0L) "-" else ""
    val abs = if (amount == Long.MIN_VALUE) Long.MAX_VALUE else if (amount < 0L) -amount else amount
    return when {
        abs >= 1_000_000_000L -> {
            val tenths = (abs + 50_000_000L) / 100_000_000L
            val whole = tenths / 10L
            val frac = tenths % 10L
            "${sign}Rp $whole,${frac}M"
        }
        abs >= 1_000_000L -> {
            if (abs % 1_000_000L == 0L) {
                "${sign}Rp ${abs / 1_000_000L}jt"
            } else {
                val tenths = (abs + 50_000L) / 100_000L
                val whole = tenths / 10L
                val frac = tenths % 10L
                "${sign}Rp $whole,${frac}jt"
            }
        }
        abs >= 1_000L -> {
            if (abs % 1_000L == 0L) {
                "${sign}Rp ${abs / 1_000L}rb"
            } else {
                val tenths = (abs + 50L) / 100L
                val whole = tenths / 10L
                val frac = tenths % 10L
                "${sign}Rp $whole,${frac}rb"
            }
        }
        else -> "${sign}Rp $abs"
    }
}
