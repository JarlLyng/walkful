package com.iamjarl.walkful.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/** The cases of the iOS app's CSVExportTests, and where an Android export starts. */
class CsvExportTest {
    private fun day(date: String, steps: Int) = DayStat(LocalDate.parse(date), steps)

    @Test fun dailyStepsSortsAscendingWithHeader() {
        val csv = CsvExport.dailySteps(listOf(day("2026-01-02", 8_000), day("2026-01-01", 5_000)))
        assertEquals("Date,Steps\n2026-01-01,5000\n2026-01-02,8000", csv)
    }

    @Test fun emptyHistoryIsHeaderOnly() {
        assertEquals("Date,Steps", CsvExport.dailySteps(emptyList()))
    }

    @Test fun startsAtTheFirstDayWithSteps() {
        val days = listOf(day("2026-01-04", 6_000), day("2026-01-01", 0), day("2026-01-03", 0), day("2026-01-02", 4_000))
        // The 0 before the first steps goes; a still day after them stays.
        assertEquals(
            listOf(day("2026-01-02", 4_000), day("2026-01-03", 0), day("2026-01-04", 6_000)),
            CsvExport.fromFirstSteps(days),
        )
    }

    @Test fun nothingToExportWithoutSteps() {
        assertEquals(emptyList<DayStat>(), CsvExport.fromFirstSteps(listOf(day("2026-01-01", 0))))
    }
}
