package dev.sifi11.ditherkeyboard.keys

import dev.sifi11.ditherkeyboard.typing.Point

/** A key and the cell it owns, in pixels. The drawn cap is smaller than the cell; touches use all of it. */
data class PlacedKey(val key: Key, val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX get() = (left + right) / 2
}

object Geometry {
    /** Lays [rows] out over [width]. A letter key is as wide as a tenth of it; shorter rows are centred, fuller ones shrink to fit. */
    fun place(rows: List<List<Key>>, width: Float, rowHeight: Float): List<PlacedKey> {
        val widest = rows.maxOfOrNull { row -> row.sumOf { it.weight.toDouble() } }?.toFloat() ?: return emptyList()
        return rows.flatMapIndexed { y, row ->
            val total = row.sumOf { it.weight.toDouble() }.toFloat()
            // The terminal row has its own key count and always spans the keyboard.
            val fill = row.any { it.action is Action.Raw }
            val unit = if (fill) width / total else width / widest
            var x = (width - unit * total) / 2
            row.map { key ->
                val placed = PlacedKey(key, x, y * rowHeight, x + unit * key.weight, (y + 1) * rowHeight)
                x = placed.right
                placed
            }
        }
    }

    /** The key under a touch. Touches in the gaps beside a short row go to that row's nearest key. */
    fun at(keys: List<PlacedKey>, x: Float, y: Float): Int {
        var best = -1
        var distance = Float.MAX_VALUE
        keys.forEachIndexed { i, k ->
            val dy = if (y < k.top) k.top - y else if (y >= k.bottom) y - k.bottom + 1 else 0f
            val dx = if (x < k.left) k.left - x else if (x >= k.right) x - k.right else 0f
            val d = dx + dy * 1000
            if (d < distance) {
                distance = d
                best = i
            }
        }
        return best
    }

    /** Where a touch on the letters is, counted as [centres] counts. Null when [keys] has no letters. */
    fun point(keys: List<PlacedKey>, x: Float, y: Float): Point? {
        // The top row is always full, so its first letter is the origin.
        val first = keys.firstOrNull { isLetter(it.key) } ?: return null
        return Point((x - first.centerX) / (first.right - first.left), (y - (first.top + first.bottom) / 2) / (first.bottom - first.top))
    }

    /** Swipes start on these. */
    fun isLetter(key: Key) = key.letter

    /** Where the middle of each letter is, counted in keys across and rows down. */
    fun centres(arrangement: Arrangement): Map<Char, Pair<Float, Float>> {
        val at = HashMap<Char, Pair<Float, Float>>()
        arrangement.rows.forEachIndexed { y, row ->
            val inset = (arrangement.columns - row.length) / 2f
            row.forEachIndexed { x, c -> at[c] = (x + inset) to y.toFloat() }
        }
        // It has no key of its own, and is on the one it looks like.
        at['ь']?.let { at['ъ'] = it }
        return at
    }

    /** The letters right above the space bar, which are hit instead of it. */
    fun aboveSpace(arrangement: Arrangement): String {
        val row = arrangement.rows.last()
        val inset = (arrangement.columns - row.length) / 2f
        return row.filterIndexed { x, _ -> x + inset > 3f && x + inset < arrangement.columns - 2f }
    }
}
