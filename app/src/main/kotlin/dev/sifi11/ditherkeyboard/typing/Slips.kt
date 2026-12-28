package dev.sifi11.ditherkeyboard.typing

/** Where a key was touched: how far from its middle, in keys across and rows down. */
data class Tap(val dx: Float, val dy: Float)

/**
 * What it costs to have hit one letter when another was meant. A touch near the edge of a key could
 * well have been for the key next to it; one in the middle hardly.
 */
class Slips(private val centres: Map<Char, Pair<Float, Float>>) {
    /** Each key with the place of its letter without an accent, which is how words are searched. */
    private val keys = centres.map { (c, at) -> Triple(c, Letters.slot(Dictionary.fold(c.toString()).first()), at) }.filter { it.second >= 0 }

    /**
     * For each letter of [typed] and each in [Letters], at position * SLOTS + slot, the cost of the swap.
     * [typed] is folded; [spelled] is the same with its accents, as "ñ" has a key of its own on some layouts.
     */
    fun costs(typed: String, taps: List<Tap?> = emptyList(), spelled: String = typed): FloatArray {
        val out = FloatArray(typed.length * Letters.SLOTS) { FAR }
        typed.forEachIndexed { i, folded ->
            for (vowels in VOWELS) if (folded in vowels) for (v in vowels) out[i * Letters.SLOTS + Letters.slot(v)] = VOWEL
            val c = spelled.takeIf { it.length == typed.length }?.get(i)?.takeIf { it in centres } ?: folded
            val at = centres[c] ?: return@forEachIndexed
            val tap = if (taps.size == typed.length) taps[i] else null
            val x = at.first + (tap?.dx ?: 0f)
            val y = at.second + (tap?.dy ?: 0f)
            val own = square(x - at.first) + square(y - at.second)
            val near = if (tap == null) UNTOUCHED else NEAR
            for ((other, slot, to) in keys) {
                if (other == c) continue
                // How much further away the other key's middle is.
                val cost = (near * (square(x - to.first) + square(y - to.second) - own)).coerceAtLeast(LEAST)
                if (cost < out[i * Letters.SLOTS + slot]) out[i * Letters.SLOTS + slot] = cost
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
        private val VOWELS = listOf("aeiou", "аеиоуыэюя")
    }
}
