package com.example.data

/**
 * Indonesian number-to-words converter ("Terbilang") supporting 0 up to trillions
 * following standard Indonesian grammar (e.g., 100 -> "seratus", 1.000 -> "seribu",
 * 101.000 -> "seratus satu ribu", 1.100.000 -> "satu juta seratus ribu").
 */
object IndonesianTerbilang {

    private val UNITS = arrayOf(
        "",
        "satu",
        "dua",
        "tiga",
        "empat",
        "lima",
        "enam",
        "tujuh",
        "delapan",
        "sembilan",
        "sepuluh",
        "sebelas"
    )

    fun toWords(amount: Long): String {
        if (amount == 0L) return "nol"
        if (amount < 0L) return "minus ${toWords(-amount)}"
        return convertPositive(amount).trim().replace(Regex("\\s+"), " ")
    }

    fun toRupiahTerbilang(amount: Long): String {
        val words = toWords(amount)
        val capitalized = words.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase() else ch.toString()
        }
        return "$capitalized rupiah"
    }

    private fun convertPositive(n: Long): String {
        return when {
            n == 0L -> ""
            n < 12L -> UNITS[n.toInt()]
            n < 20L -> "${convertPositive(n - 10L)} belas"
            n < 100L -> {
                val tens = convertPositive(n / 10L)
                val rem = convertPositive(n % 10L)
                if (rem.isEmpty()) "$tens puluh" else "$tens puluh $rem"
            }
            n < 200L -> {
                val rem = convertPositive(n - 100L)
                if (rem.isEmpty()) "seratus" else "seratus $rem"
            }
            n < 1_000L -> {
                val hundreds = convertPositive(n / 100L)
                val rem = convertPositive(n % 100L)
                if (rem.isEmpty()) "$hundreds ratus" else "$hundreds ratus $rem"
            }
            n < 2_000L -> {
                val rem = convertPositive(n - 1_000L)
                if (rem.isEmpty()) "seribu" else "seribu $rem"
            }
            n < 1_000_000L -> {
                val thousands = convertPositive(n / 1_000L)
                val rem = convertPositive(n % 1_000L)
                if (rem.isEmpty()) "$thousands ribu" else "$thousands ribu $rem"
            }
            n < 1_000_000_000L -> {
                val millions = convertPositive(n / 1_000_000L)
                val rem = convertPositive(n % 1_000_000L)
                if (rem.isEmpty()) "$millions juta" else "$millions juta $rem"
            }
            n < 1_000_000_000_000L -> {
                val billions = convertPositive(n / 1_000_000_000L)
                val rem = convertPositive(n % 1_000_000_000L)
                if (rem.isEmpty()) "$billions miliar" else "$billions miliar $rem"
            }
            else -> {
                val trillions = convertPositive(n / 1_000_000_000_000L)
                val rem = convertPositive(n % 1_000_000_000_000L)
                if (rem.isEmpty()) "$trillions triliun" else "$trillions triliun $rem"
            }
        }
    }
}
