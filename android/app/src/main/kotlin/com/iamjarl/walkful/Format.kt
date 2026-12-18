package com.iamjarl.walkful

import java.text.NumberFormat
import java.util.Locale

/** Steps with the reader's grouping: 7,000 in English, 7.000 in Danish (the iOS app's stepsFormatted). */
fun Int.stepsFormatted(locale: Locale = Locale.getDefault()): String =
    NumberFormat.getIntegerInstance(locale).format(this)

/** One decimal with the reader's separator: 5.8 in English, 5,8 in Danish (#195). */
fun Double.oneDecimal(locale: Locale = Locale.getDefault()): String =
    NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 1
    }.format(this)

/** Kilometres or miles, as the iOS app's Units. */
object Units {
    const val METERS_PER_MILE = 1_609.344

    fun distance(meters: Double, imperial: Boolean): Double = if (imperial) meters / METERS_PER_MILE else meters / 1_000
}
