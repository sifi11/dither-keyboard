package dev.sifi11.ditherkeyboard.keys

import kotlin.math.abs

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

    /** Which letters sit next to each other, so a slip costs less than a different letter. */
    fun neighbours(arrangement: Arrangement): Set<Pair<Char, Char>> {
        val at = HashMap<Char, Pair<Float, Int>>()
        arrangement.rows.forEachIndexed { y, row ->
            val inset = (10 - row.length) / 2f
            row.forEachIndexed { x, c -> at[c] = (x + inset) to y }
        }
        val out = HashSet<Pair<Char, Char>>()
        for ((a, pa) in at) for ((b, pb) in at) {
            if (a != b && abs(pa.first - pb.first) <= 1f && abs(pa.second - pb.second) <= 1) out += a to b
        }
        return out
    }
}
