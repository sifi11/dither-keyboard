package dev.sifi11.ditherkeyboard.typing

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A place on the keys, counted like [dev.sifi11.ditherkeyboard.keys.Geometry.centres]: in keys across and rows down. */
data class Point(val x: Float, val y: Float)

/**
 * Finds the words a swipe could have been. A word's own shape is the straight lines between the
 * middles of its letters; how far the finger strayed from that, all the way along, is its cost.
 */
class Swiper(private val centres: Map<Char, Pair<Float, Float>>, private val tipWeight: Float = ENDS, private val learnedCost: Float = LEARNED) {
    /** A word at [index] in the dictionary searched. [cost] is the mean squared distance from its shape, in keys, and more for starting or ending off its letters. */
    data class Match(val index: Int, val cost: Float)

    /**
     * The [limit] words of [dictionary] nearest to [path], nearest first. A word can be drawn straight
     * through the middles of its keys, through where the user aims, or in the shape they have for it.
     * Whichever is nearest counts, so nothing learned can put a word out of reach.
     */
    fun match(dictionary: Dictionary, path: List<Point>, limit: Int, habits: Habits.Known = Habits.Known.NONE): List<Match> {
        if (path.size < 2) return emptyList()
        val length = length(path)
        if (length < SHORTEST) return emptyList()
        val px = FloatArray(STEPS)
        val py = FloatArray(STEPS)
        resample(FloatArray(path.size) { path[it].x }, FloatArray(path.size) { path[it].y }, path.size, length, px, py)

        val at = arrayOfNulls<Pair<Float, Float>>(Letters.SLOTS)
        for ((c, to) in centres) Letters.slot(c).let { if (it >= 0) at[it] = to }
        val shapes = HashMap<Int, FloatArray>()
        for ((word, shape) in habits.shapes) dictionary.index(word).let { if (it >= 0) shapes[it] = shape }
        val aims = habits.aim.isNotEmpty()
        val ax = FloatArray(Dictionary.MAX_LENGTH)
        val ay = FloatArray(Dictionary.MAX_LENGTH)
        // Accented letters with a key of their own ("ñ") are swiped through that one.
        val accented = centres.filterKeys { Letters.slot(it) < 0 }
        val starts = BooleanArray(Letters.SLOTS) { near(at[it], path.first()) }
        val ends = BooleanArray(Letters.SLOTS) { near(at[it], path.last()) }
        // Most swipes are nowhere near those, which saves looking at how words are spelled.
        val oddStart = accented.values.any { near(it, path.first()) }
        val oddEnd = accented.values.any { near(it, path.last()) }

        val wx = FloatArray(Dictionary.MAX_LENGTH)
        val wy = FloatArray(Dictionary.MAX_LENGTH)
        val tx = FloatArray(STEPS)
        val ty = FloatArray(STEPS)
        val rows = Array(2) { FloatArray(STEPS) }
        val best = ArrayList<Match>(limit + 1)

        for (i in 0 until dictionary.size) {
            val w = dictionary.folded(i)
            if (w.length < 2 || w.length > Dictionary.MAX_LENGTH || dictionary.frequency(i) == 0) continue
            val first = Letters.slot(w[0])
            val last = Letters.slot(w[w.length - 1])
            if (!oddStart && (first < 0 || !starts[first]) || !oddEnd && (last < 0 || !ends[last])) continue
            val spelled = if (accented.isEmpty()) w else dictionary.word(i).let { word -> if (word.length == w.length && word.any { it.lowercaseChar() in accented }) word.lowercase() else w }
            if (spelled === w) {
                if (first < 0 || last < 0 || !starts[first] || !ends[last]) continue
            } else if (!near(accented[spelled[0]] ?: place(at, w[0]), path.first()) || !near(accented[spelled[w.length - 1]] ?: place(at, w[w.length - 1]), path.last())) {
                continue
            }
            // Doubled letters and apostrophes leave no mark on a swipe.
            var n = 0
            var whole = true
            for (k in w.indices) {
                val c = w[k]
                if (c == '\'') continue
                val to = (if (spelled === w) null else accented[spelled[k]]) ?: place(at, c)
                if (to == null) {
                    whole = false
                    break
                }
                if (n > 0 && wx[n - 1] == to.first && wy[n - 1] == to.second) continue
                wx[n] = to.first
                wy[n] = to.second
                if (aims) habits.aim[if (spelled !== w && spelled[k] in accented) spelled[k] else c].let {
                    ax[n] = to.first + (it?.x ?: 0f)
                    ay[n] = to.second + (it?.y ?: 0f)
                }
                n++
            }
            if (!whole || n < 2) continue
            val worst = min(if (best.size < limit) FARTHEST else best.last().cost, best.firstOrNull()?.let { it.cost + BEHIND } ?: FARTHEST)
            var cost = Float.MAX_VALUE
            /** Weighs the word drawn through the first [n] of [x], [y], which costs [more] than its distance. */
            fun draw(x: FloatArray, y: FloatArray, more: Float) {
                val own = length(x, y, n)
                if (abs(own - length) > SPARE + STRETCH * max(own, length)) return
                resample(x, y, n, own, tx, ty)
                cost = min(cost, more + apart(px, py, tx, ty, rows, min(worst, cost)))
            }
            draw(wx, wy, 0f)
            if (aims) draw(ax, ay, learnedCost)
            shapes[i]?.let {
                spread(it, tx, ty)
                cost = min(cost, learnedCost + apart(px, py, tx, ty, rows, min(worst, cost)))
            }
            if (cost >= worst) continue
            val place = best.indexOfFirst { it.cost > cost }.let { if (it < 0) best.size else it }
            best.add(place, Match(i, cost))
            if (best.size > limit) best.removeAt(limit)
        }
        return best
    }

    /** Where a finger drawing [word] along [path] passed for each of its letters, from the middles of their keys, and the shape it made. Null if that can't have been the word. */
    fun trace(word: String, path: List<Point>): Trace? {
        val letters = word.lowercase().flatMap { c -> if (c in centres) listOf(c) else Dictionary.fold(c.toString()).filter { it in centres }.toList() }
            .let { all -> all.filterIndexed { i, c -> i == 0 || centres[c] != centres[all[i - 1]] } }
        val length = length(path)
        if (letters.size !in 2..Dictionary.MAX_LENGTH || path.size < 2 || length < SHORTEST) return null
        val px = FloatArray(STEPS)
        val py = FloatArray(STEPS)
        resample(FloatArray(path.size) { path[it].x }, FloatArray(path.size) { path[it].y }, path.size, length, px, py)
        val x = FloatArray(letters.size) { centres.getValue(letters[it]).first }
        val y = FloatArray(letters.size) { centres.getValue(letters[it]).second }
        val own = length(x, y, letters.size)
        var passed = 0f
        val off = letters.mapIndexedNotNull { i, c ->
            if (i > 0) passed += hypot(x[i] - x[i - 1], y[i] - y[i - 1])
            // As far along the swipe as the letter is along the word.
            val at = (passed / own * (STEPS - 1)).roundToInt().coerceAtMost(STEPS - 1)
            // Further off than this is another letter, not an aim.
            (c to Point(px[at] - x[i], py[at] - y[i])).takeIf { (_, p) -> hypot(p.x, p.y) < 1f }
        }
        return Trace(off, FloatArray(SHAPE * 2) { i -> (i / 2 * (STEPS - 1) / (SHAPE - 1)).let { if (i % 2 == 0) px[it] else py[it] } })
    }

    /** What one swipe of a known word shows: how far [off] each letter it was, and its [shape], as x and y of [SHAPE] points in turn. */
    class Trace(val off: List<Pair<Char, Point>>, val shape: FloatArray)

    private fun apart(px: FloatArray, py: FloatArray, tx: FloatArray, ty: FloatArray, rows: Array<FloatArray>, worst: Float): Float {
        val tips = tipWeight * (square(px[0] - tx[0]) + square(py[0] - ty[0]) + square(px[STEPS - 1] - tx[STEPS - 1]) + square(py[STEPS - 1] - ty[STEPS - 1]))
        return if (tips >= worst) Float.MAX_VALUE else tips + stray(px, py, tx, ty, rows, worst)
    }

    /** Draws a learned [shape] with as many points as shapes are compared at. */
    private fun spread(shape: FloatArray, tx: FloatArray, ty: FloatArray) {
        for (i in 0 until STEPS) {
            val at = i * (SHAPE - 1f) / (STEPS - 1)
            val from = at.toInt().coerceAtMost(SHAPE - 2)
            val t = at - from
            tx[i] = shape[from * 2] + (shape[from * 2 + 2] - shape[from * 2]) * t
            ty[i] = shape[from * 2 + 1] + (shape[from * 2 + 3] - shape[from * 2 + 1]) * t
        }
    }

    /**
     * The mean squared distance between two shapes, matched up in order. Either may run a little ahead
     * of the other, as a finger cuts some corners and overshoots others. Gives up past [worst].
     */
    private fun stray(px: FloatArray, py: FloatArray, tx: FloatArray, ty: FloatArray, rows: Array<FloatArray>, worst: Float): Float {
        val most = worst * STEPS
        var above = rows[0]
        var row = rows[1]
        for (i in 0 until STEPS) {
            val from = max(0, i - SLACK)
            val to = min(STEPS - 1, i + SLACK)
            var lowest = Float.MAX_VALUE
            for (j in from..to) {
                val dx = px[i] - tx[j]
                val dy = py[i] - ty[j]
                var before = if (i == 0 && j == 0) 0f else Float.MAX_VALUE
                if (i > 0 && j < i + SLACK) before = min(before, above[j])
                if (i > 0 && j > 0) before = min(before, above[j - 1])
                if (j > from) before = min(before, row[j - 1])
                val v = before + dx * dx + dy * dy
                row[j] = v
                if (v < lowest) lowest = v
            }
            if (lowest > most) return Float.MAX_VALUE
            val swap = above
            above = row
            row = swap
        }
        return above[STEPS - 1] / STEPS
    }

    private fun place(at: Array<Pair<Float, Float>?>, c: Char) = Letters.slot(c).let { if (it < 0) null else at[it] }

    private fun square(x: Float) = x * x

    private fun near(at: Pair<Float, Float>?, to: Point) = at != null && hypot(at.first - to.x, at.second - to.y) < REACH

    companion object {
        /** How many evenly spaced points shapes are compared at, and how many of them one may run ahead. */
        private const val STEPS = 40
        private const val SLACK = 4
        /** How many points of a learned shape are kept. */
        const val SHAPE = 20
        /** How far from the middle of its first and last letter a swipe may start and end, in keys. */
        private const val REACH = 1.5f
        /** What it costs to start or end a key away from the right letter. Where a finger lands and lifts is more deliberate than what is between. */
        private const val ENDS = 0.08f
        /** What it costs to go by a learned aim or shape, so that a clean swipe is read as one whatever was learned. */
        private const val LEARNED = 0.02f
        /** How much longer or shorter than the word's shape a swipe may be, in keys and as a share. */
        private const val SPARE = 1.2f
        private const val STRETCH = 0.25f
        /** The most a word may be off by, and the shortest swipe there is. */
        private const val FARTHEST = 1.5f
        /** How much further off than the nearest word another may be. Beyond this no sentence could bring it back. */
        private const val BEHIND = 0.35f
        private const val SHORTEST = 0.4f

        fun length(path: List<Point>): Float {
            var sum = 0f
            for (i in 1 until path.size) sum += hypot(path[i].x - path[i - 1].x, path[i].y - path[i - 1].y)
            return sum
        }

        private fun length(x: FloatArray, y: FloatArray, n: Int): Float {
            var sum = 0f
            for (i in 1 until n) sum += hypot(x[i] - x[i - 1], y[i] - y[i - 1])
            return sum
        }

        /** Spreads points evenly along the first [n] of [x], [y], which are [length] long together. */
        private fun resample(x: FloatArray, y: FloatArray, n: Int, length: Float, outX: FloatArray, outY: FloatArray) {
            var k = 1
            var passed = 0f
            var piece = hypot(x[1] - x[0], y[1] - y[0])
            for (i in outX.indices) {
                val to = length * i / (outX.size - 1)
                while (k < n - 1 && passed + piece < to) {
                    passed += piece
                    k++
                    piece = hypot(x[k] - x[k - 1], y[k] - y[k - 1])
                }
                val t = if (piece == 0f) 0f else ((to - passed) / piece).coerceIn(0f, 1f)
                outX[i] = x[k - 1] + (x[k] - x[k - 1]) * t
                outY[i] = y[k - 1] + (y[k] - y[k - 1]) * t
            }
        }
    }
}
