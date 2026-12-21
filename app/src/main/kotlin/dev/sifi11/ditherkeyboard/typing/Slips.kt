package dev.sifi11.ditherkeyboard.typing

/** Where a key was touched: how far from its middle, in keys across and rows down. */
data class Tap(val dx: Float, val dy: Float)

/**
 * What it costs to have hit one letter when another was meant. A touch near the edge of a key could
 * well have been for the key next to it; one in the middle hardly.
 */
class Slips(private val centres: Map<Char, Pair<Float, Float>>) {
    /** For each letter of [typed] and each ASCII letter, at position * 128 + letter, the cost of the swap. */
    fun costs(typed: String, taps: List<Tap?> = emptyList()): FloatArray {
        val out = FloatArray(typed.length * 128) { FAR }
        typed.forEachIndexed { i, c ->
            if (c in VOWELS) for (v in VOWELS) out[i * 128 + v.code] = VOWEL
            val at = centres[c] ?: return@forEachIndexed
            val tap = if (taps.size == typed.length) taps[i] else null
            val x = at.first + (tap?.dx ?: 0f)
            val y = at.second + (tap?.dy ?: 0f)
            val own = square(x - at.first) + square(y - at.second)
            val near = if (tap == null) UNTOUCHED else NEAR
            for ((other, to) in centres) {
                if (other == c || other.code >= 128) continue
                // How much further away the other key's middle is.
                val cost = (near * (square(x - to.first) + square(y - to.second) - own)).coerceAtLeast(LEAST)
                if (cost < out[i * 128 + other.code]) out[i * 128 + other.code] = cost
            }
        }
        return out
    }

    private fun square(x: Float) = x * x

    companion object {
        /** A letter that has nothing to do with the one typed. */
        const val FAR = 1f
        /** The next key along, touched in the middle. */
        private const val NEAR = 0.6f
        /** The same when there is no telling where it was touched. */
        private const val UNTOUCHED = 0.4f
        private const val LEAST = 0.1f
        /** Vowels are mixed up in spelling as well as by touch. */
        private const val VOWEL = 0.75f
        private const val VOWELS = "aeiou"
    }
}
