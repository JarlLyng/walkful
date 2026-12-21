package com.iamjarl.walkful.core

import java.time.LocalDate

/**
 * What the Home Screen widgets show: today's steps, the goal and the last 7 days, as the iOS app's
 * DailySnapshot (Walkful/Shared/SharedStore.swift). The app saves one each time it reads Health
 * Connect, and the widgets draw from the last one saved.
 */
data class WidgetSnapshot(
    val steps: Int,
    val goal: Int,
    /** The day the snapshot was taken. */
    val date: LocalDate,
    /** Steps for the 7 days ending on [date], oldest first. Empty when no week was read. */
    val week: List<Int> = emptyList(),
) {
    val progress: Double get() = if (goal > 0) minOf(steps.toDouble() / goal, 1.0) else 0.0

    /**
     * A snapshot from an earlier day means no steps read yet today, not yesterday's count shown as
     * today's (#85).
     */
    fun isFromToday(today: LocalDate): Boolean = date == today

    /** The steps to show as today's on [today]. */
    fun stepsOn(today: LocalDate): Int = if (isFromToday(today)) steps else 0

    /** The progress to show as today's on [today]. */
    fun progressOn(today: LocalDate): Double = if (isFromToday(today)) progress else 0.0

    val weekTotal: Int get() = week.sum()

    /** The week's average per day, rounded down as on iOS. */
    val weekAverage: Int get() = if (week.isEmpty()) 0 else weekTotal / week.size

    /** The days of [week], oldest first, ending on [date]. */
    val weekDates: List<LocalDate> get() = week.indices.map { date.minusDays((week.size - 1 - it).toLong()) }

    /** One line for a preferences file: the date, steps, goal and the week. */
    fun encode(): String = listOf(date.toString(), steps, goal, week.joinToString(",")).joinToString(";")

    companion object {
        /**
         * The snapshot [encode] wrote, or null if [text] isn't one. A line without a week reads as
         * an empty week, as iOS reads a snapshot from before it had one.
         */
        fun decode(text: String?): WidgetSnapshot? {
            val parts = text?.split(";") ?: return null
            if (parts.size < 3) return null
            return try {
                WidgetSnapshot(
                    steps = parts[1].toInt(),
                    goal = parts[2].toInt(),
                    date = LocalDate.parse(parts[0]),
                    week = parts.getOrNull(3)?.takeIf { it.isNotEmpty() }?.split(",")?.map { it.toInt() } ?: emptyList(),
                )
            } catch (e: RuntimeException) {
                null
            }
        }
    }
}
