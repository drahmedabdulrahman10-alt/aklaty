package com.example.util

import java.util.Locale

/**
 * Arabic text normalization helpers for fast, forgiving search and duplicate detection
 * across Egyptian Arabic food names (ignoring hamza variants, taa marbuta/haa, alif maqsura/yaa,
 * diacritics, and extra spaces).
 */
object ArabicTextUtils {

    private val MULTISPACE_REGEX = Regex("\\s+")

    fun normalizeForSearch(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ""
        val sb = StringBuilder(trimmed.length)
        for (ch in trimmed) {
            when (ch) {
                // Alef variants -> bare Alef
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                // Taa marbuta -> Haa
                'ة' -> sb.append('ه')
                // Alef maqsura -> Yaa
                'ى' -> sb.append('ي')
                // Hamza on waw / yaa
                'ؤ' -> sb.append('و')
                'ئ' -> sb.append('ي')
                // Strip tatweel and Arabic diacritics (harakat)
                '\u0640', in '\u064B'..'\u065F', '\u0670' -> Unit
                else -> sb.append(ch.lowercaseChar())
            }
        }
        return MULTISPACE_REGEX.replace(sb.toString().trim(), " ")
            .lowercase(Locale.ROOT)
    }
}
