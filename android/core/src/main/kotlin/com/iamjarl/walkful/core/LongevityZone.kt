package com.iamjarl.walkful.core

/**
 * Where a recent daily step average sits on the step and mortality dose-response curve (Paluch et
 * al., Lancet Public Health 2022), as the iOS app's LongevityZone. These are associations from
 * observational research, not medical advice, and the curve flattens past about 7,500 to 10,000
 * steps. The app supplies each zone's wording.
 */
enum class LongevityZone {
    BASE, BENEFITS, STRONG, PLATEAU;

    companion object {
        fun forAverage(average: Int): LongevityZone = when {
            average < 4_000 -> BASE
            average < 7_000 -> BENEFITS
            average < 10_000 -> STRONG
            else -> PLATEAU
        }

        /** The marker's place along the curve, 0 to 1, full at 10,000 steps. */
        fun position(average: Int): Double = minOf(maxOf(0, average) / 10_000.0, 1.0)
    }
}
