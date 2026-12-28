package com.example.domain

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Pure integer-paise monetary helpers for Indian Rupee (INR).
 * Zero floating-point arithmetic is used to compute or store money.
 * Formats using true Indian numbering grouping (e.g. 1,23,45,678.50) deterministically
 * across all Android API levels and JVM locales.
 */
object MoneyUtils {

    /** Maximum single monetary amount allowed by Firestore rules (₹100,00,00,000 = 10^11 paise). */
    const val MAX_AMOUNT_PAISE: Long = 100_000_000_000L

    /**
     * Parses a user-entered rupee string (e.g. "15", "15.5", "1,250.75", "₹40") into exact integer paise.
     * Returns null if malformed, blank, or has more than 2 decimal digits.
     */
    fun parseInrToPaise(rawInput: String): Long? {
        val cleaned = rawInput
            .replace("₹", "")
            .replace(",", "")
            .replace(" ", "")
            .trim()
        if (cleaned.isEmpty()) return null
        if (!Regex("^-?\\d+(\\.\\d{1,2})?$").matches(cleaned)) return null
        return try {
            val decimal = BigDecimal(cleaned)
            val paise = decimal.multiply(BigDecimal(100))
            paise.setScale(0, RoundingMode.UNNECESSARY).longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Validates that an input represents a strictly positive INR amount (> 0 paise).
     */
    fun parsePositiveInrToPaise(rawInput: String): Long? {
        val parsed = parseInrToPaise(rawInput) ?: return null
        return if (parsed > 0L) parsed else null
    }

    /**
     * Validates that an input represents an INR amount within Firestore rules bounds (1..MAX_AMOUNT_PAISE).
     */
    fun parseValidAmountInrToPaise(rawInput: String): Long? {
        val parsed = parseInrToPaise(rawInput) ?: return null
        return if (parsed in 1L..MAX_AMOUNT_PAISE) parsed else null
    }

    /**
     * Formats integer paise to Indian Rupee display string, e.g. 12345675L -> "₹1,23,456.75".
     */
    fun formatInr(paise: Long, includeDecimals: Boolean = true, showSignForNegative: Boolean = true): String {
        val isNegative = paise < 0L
        val absPaise = abs(paise)
        val rupees = absPaise / 100L
        val remPaise = absPaise % 100L
        val wholeFormatted = formatIndianInteger(rupees)
        val sign = if (isNegative && showSignForNegative) "-" else ""
        return if (!includeDecimals && remPaise == 0L) {
            "$sign₹$wholeFormatted"
        } else {
            val decStr = remPaise.toString().padStart(2, '0')
            "$sign₹$wholeFormatted.$decStr"
        }
    }

    /**
     * Groups digits in Indian numbering style: last 3 digits, then pairs of 2 (e.g. 123456 -> "1,23,456").
     */
    fun formatIndianInteger(value: Long): String {
        val digits = abs(value).toString()
        if (digits.length <= 3) return digits
        val lastThree = digits.takeLast(3)
        val remaining = digits.dropLast(3)
        val groupedRemaining = remaining
            .reversed()
            .chunked(2)
            .joinToString(",")
            .reversed()
        return "$groupedRemaining,$lastThree"
    }

    /**
     * Converts integer paise to an editable plain decimal string without currency symbol or commas.
     * e.g. 1500L -> "15", 1550L -> "15.50".
     */
    fun paiseToPlainInput(paise: Long): String {
        val absPaise = abs(paise)
        val rupees = absPaise / 100L
        val remPaise = absPaise % 100L
        val sign = if (paise < 0L) "-" else ""
        return if (remPaise == 0L) {
            "$sign$rupees"
        } else {
            "$sign$rupees.${remPaise.toString().padStart(2, '0')}"
        }
    }
}
