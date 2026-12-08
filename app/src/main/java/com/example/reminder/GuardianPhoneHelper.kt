package com.example.reminder

import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Normalizes, validates, and formats Indonesian guardian WhatsApp numbers
 * and personal WhatsApp billing URLs.
 * Privacy rule: Guardian phone numbers are NEVER included in PDF, PNG, CSV, XLSX, or text reports.
 */
object GuardianPhoneHelper {

    const val DEFAULT_PERSONAL_WA_TEMPLATE =
        "Halo Wali dari {nama}, mengingatkan iuran kas {minggu} sebesar {nominal}. Total tunggakan saat ini: {total_tunggakan}. Terima kasih."

    private val NON_DIGIT_OR_PLUS_REGEX = Regex("""[\s\-().]+""")

    /**
     * Normalizes user input such as:
     * - "0812-3456-7890" -> "6281234567890"
     * - "+62 812 3456 7890" -> "6281234567890"
     * - "6281234567890" -> "6281234567890"
     * - "81234567890" -> "6281234567890"
     * Returns null if blank or invalid.
     */
    fun normalizeWaNumber(raw: String): String? {
        val stripped = raw.trim().replace(NON_DIGIT_OR_PLUS_REGEX, "")
        if (stripped.isBlank()) return null

        val digitsOnly = when {
            stripped.startsWith("+") -> stripped.drop(1)
            else -> stripped
        }
        if (!digitsOnly.all { it.isDigit() }) return null

        val normalized = when {
            digitsOnly.startsWith("0062") -> "62" + digitsOnly.drop(4)
            digitsOnly.startsWith("620") -> "62" + digitsOnly.drop(3)
            digitsOnly.startsWith("62") -> digitsOnly
            digitsOnly.startsWith("08") -> "62" + digitsOnly.drop(1)
            digitsOnly.startsWith("8") -> "62$digitsOnly"
            digitsOnly.startsWith("0") -> "62" + digitsOnly.drop(1)
            else -> return null
        }

        // Indonesian mobile/WA numbers normalized as 62... typically have 10 to 15 digits total (62 + 8..13 digits)
        if (!normalized.startsWith("62")) return null
        val subscriberPart = normalized.drop(2)
        if (subscriberPart.isEmpty() || subscriberPart.first() == '0') return null
        if (normalized.length !in 10..15) return null
        return normalized
    }

    /**
     * Returns null when valid or blank, or a clear Indonesian validation error message when invalid.
     */
    fun validateWaInput(raw: String): String? {
        if (raw.trim().isBlank()) return null
        val normalized = normalizeWaNumber(raw)
        if (normalized == null) {
            return "Nomor WA tidak valid. Gunakan format 08xx atau +628xx (10–15 digit)."
        }
        return null
    }

    fun formatDisplayNumber(normalized62: String): String {
        if (normalized62.isBlank()) return ""
        return "+$normalized62"
    }

    fun formatPersonalBillMessage(
        template: String,
        studentName: String,
        weekLabel: String,
        weekNominalFormatted: String,
        totalArrearsFormatted: String
    ): String {
        val safeTemplate = template.trim().ifBlank { DEFAULT_PERSONAL_WA_TEMPLATE }
        return safeTemplate
            .replace("{nama}", studentName.trim())
            .replace("{minggu}", weekLabel.trim())
            .replace("{nominal}", weekNominalFormatted.trim())
            .replace("{total_tunggakan}", totalArrearsFormatted.trim())
    }

    fun buildWaUrl(normalized62Number: String, message: String): String {
        val encoded = URLEncoder.encode(message, "UTF-8").replace("+", "%20")
        return "https://wa.me/$normalized62Number?text=$encoded"
    }

    fun todayDayKey(nowMillis: Long = System.currentTimeMillis()): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))
    }
}
