package com.daviddegner.mileager.ui.components

import java.text.NumberFormat
import java.text.ParsePosition
import java.util.Locale

/**
 * Parses a decimal typed in either the user's locale ("12,5") or with a period ("12.5").
 * Returns null unless the whole string is a finite number.
 */
fun parseDecimal(text: String, locale: Locale = Locale.getDefault()): Double? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    trimmed.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { return it }
    val position = ParsePosition(0)
    val number = NumberFormat.getNumberInstance(locale).parse(trimmed, position) ?: return null
    return if (position.index == trimmed.length) number.toDouble().takeIf { it.isFinite() } else null
}
