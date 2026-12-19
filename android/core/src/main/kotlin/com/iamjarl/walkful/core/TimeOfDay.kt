package com.iamjarl.walkful.core

/**
 * The part of the day someone walks most in, as the iOS app's TimeOfDay: night before 5 and from
 * 22, morning 5 to 12, afternoon 12 to 17, evening 17 to 22. The app supplies the wording.
 */
enum class TimeOfDay {
    NIGHT, MORNING, AFTERNOON, EVENING;

    companion object {
        fun of(hour: Int): TimeOfDay = when (hour) {
            in 5..11 -> MORNING
            in 12..16 -> AFTERNOON
            in 17..21 -> EVENING
            else -> NIGHT
        }

        /**
         * The part of the day with the most steps, from steps by hour of the day (0 to 23), or null
         * when there are none. A tie goes to the earlier part in [entries] order, as on iOS.
         */
        fun best(stepsByHour: Map<Int, Long>): TimeOfDay? {
            val totals = LongArray(entries.size)
            stepsByHour.forEach { (hour, steps) -> totals[of(hour).ordinal] += steps }
            val index = totals.indices.maxByOrNull { totals[it] } ?: return null
            return if (totals[index] > 0) entries[index] else null
        }
    }
}
