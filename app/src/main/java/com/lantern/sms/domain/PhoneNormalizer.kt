package com.lantern.sms.domain

import com.lantern.sms.nativebridge.LanternNative
import java.util.Locale

object PhoneNormalizer {
    fun defaultCountryIso(): String {
        val country = Locale.getDefault().country
        return if (country.length == 2) country.uppercase(Locale.US) else "US"
    }

    fun normalize(raw: String, countryIso: String = defaultCountryIso()): String =
        LanternNative.normalizePhone(raw, countryIso)

    fun matches(a: String, b: String, countryIso: String = defaultCountryIso()): Boolean =
        LanternNative.numbersMatch(a, b, countryIso)

    fun isShortCodeOrAlpha(raw: String): Boolean =
        LanternNative.isShortCodeOrAlpha(raw)

    // Deterministic JVM fallbacks matching rust_core/src/phone.rs exactly
    internal fun isShortCodeOrAlphaFallback(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return true
        var digits = 0
        for (ch in trimmed) {
            if (ch in 'a'..'z' || ch in 'A'..'Z') return true
            if (ch in '0'..'9') digits++
        }
        return digits in 1..6
    }

    internal fun normalizeFallback(raw: String, defaultCountry: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (isShortCodeOrAlphaFallback(trimmed)) return trimmed.uppercase(Locale.US)
        val hasPlus = trimmed.startsWith('+')
        val digits = trimmed.filter { it in '0'..'9' }
        if (digits.isEmpty()) return trimmed
        if (hasPlus) return "+$digits"
        if (digits.startsWith("00") && digits.length > 8) return "+${digits.substring(2)}"
        return when (defaultCountry.uppercase(Locale.US)) {
            "US", "CA" -> when {
                digits.length == 10 -> "+1$digits"
                digits.length == 11 && digits.startsWith('1') -> "+$digits"
                digits.length >= 11 -> "+$digits"
                else -> digits
            }
            "GB", "UK" -> when {
                digits.startsWith('0') && (digits.length == 10 || digits.length == 11) -> "+44${digits.substring(1)}"
                digits.startsWith("44") && digits.length >= 11 -> "+$digits"
                else -> "+44$digits"
            }
            "ZM" -> when {
                digits.startsWith('0') && digits.length == 10 -> "+260${digits.substring(1)}"
                digits.startsWith("260") && digits.length >= 12 -> "+$digits"
                digits.length == 9 -> "+260$digits"
                else -> "+$digits"
            }
            else -> if (digits.length >= 11) "+$digits" else digits
        }
    }

    internal fun matchFallback(a: String, b: String, defaultCountry: String): Boolean {
        val na = normalizeFallback(a, defaultCountry)
        val nb = normalizeFallback(b, defaultCountry)
        if (na.isEmpty() || nb.isEmpty()) return false
        if (na == nb) return true
        if (isShortCodeOrAlphaFallback(na) || isShortCodeOrAlphaFallback(nb)) {
            return na.equals(nb, ignoreCase = true)
        }
        val da = na.filter { it in '0'..'9' }
        val db = nb.filter { it in '0'..'9' }
        return if (da.length >= 9 && db.length >= 9) {
            da.takeLast(9) == db.takeLast(9)
        } else da == db
    }
}
