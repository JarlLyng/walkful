package com.iamjarl.walkful.core

/** The step history as CSV, the same format as the iOS app's CSVExport (Walkful/Core/CSVExport.swift). */
object CsvExport {

    /** `Date,Steps` with one row per day, oldest first, ISO dates. */
    fun dailySteps(days: List<DayStat>): String =
        (listOf("Date,Steps") + days.sortedBy { it.date }.map { "${it.date},${it.steps}" }).joinToString("\n")

    /**
     * [days] from the first one with steps. Health Connect says nothing about the days before that:
     * there may have been no steps, or Walkful may not be allowed to read that far back, and both
     * come back as 0. A row that says 0 would claim to know.
     */
    fun fromFirstSteps(days: List<DayStat>): List<DayStat> =
        days.sortedBy { it.date }.dropWhile { it.steps == 0 }
}
