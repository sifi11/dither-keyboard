package dev.sifi11.ditherkeyboard.typing

import java.io.Reader
import java.io.Writer
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** The keys the user swipes on and how they hold them: the name of the [layout], and whether the phone is on its side. */
data class Hold(val layout: String, val wide: Boolean = false)

/** A swipe along [path] that was read as [guesses], likeliest first, and then turned out to be [word]. */
data class Swipe(val path: List<Point>, val guesses: List<String>, val hold: Hold, val swiper: Swiper, val word: String = "")

/**
 * How the user swipes: their aim, which is where they really pass for each letter, and the shapes they
 * draw for the words they swipe most. Only averages are kept, never a swipe itself. New swipes count for
 * more than old ones, so it follows a change of habit. Safe to use from any thread.
 */
class Habits(private val onChange: () -> Unit = {}) {
    /** What is known on one [Hold] in one language: how far [aim] is from the middle of each letter, and [shapes] by the word in lower case, as in [Swiper.Trace]. */
    class Known(val aim: Map<Char, Point>, val shapes: Map<String, FloatArray>) {
        companion object {
            val NONE = Known(emptyMap(), emptyMap())
        }
    }

    /** An average of points that leans towards the latest once it has seen [count] worth of them. */
    private class Mean(var x: Float = 0f, var y: Float = 0f, var count: Float = 0f) {
        fun add(p: Point, weight: Float, most: Float) {
            count = min(count + weight, most)
            x += (p.x - x) * weight / count
            y += (p.y - y) * weight / count
        }
    }
    private class Shape(val points: FloatArray, var times: Int, var count: Float)

    private val aims = HashMap<Hold, HashMap<Char, Mean>>()
    /** The least lately swiped first. */
    private val shapes = HashMap<Pair<Hold, String>, LinkedHashMap<String, Shape>>()
    private val ready = HashMap<Pair<Hold, String>, Known>()

    val isEmpty: Boolean @Synchronized get() = aims.isEmpty() && shapes.isEmpty()

    /** Learns from [swipe], whose word is known by now. Picking it over the first guess says more than leaving that be. */
    fun learn(swipe: Swipe, language: String) {
        val trace = swipe.swiper.trace(swipe.word, swipe.path) ?: return
        val weight = if (swipe.word == swipe.guesses.first()) 1f else PICKED
        synchronized(this) {
            val aim = aims.getOrPut(swipe.hold) { HashMap() }
            for ((c, off) in trace.off) {
                aim.getOrPut(c) { Mean() }.add(off, weight, LETTER_MEMORY)
                aim.getOrPut(ALL) { Mean() }.add(off, weight, ALL_MEMORY)
            }
            val drawn = shapes.getOrPut(swipe.hold to language) { LinkedHashMap() }
            val word = swipe.word.lowercase()
            val shape = drawn.remove(word) ?: Shape(trace.shape.copyOf(), 0, 0f)
            shape.times++
            shape.count = min(shape.count + weight, SHAPE_MEMORY)
            for (i in shape.points.indices) shape.points[i] += (trace.shape[i] - shape.points[i]) * weight / shape.count
            drawn[word] = shape
            if (drawn.size > MAX_SHAPES) drawn.remove(drawn.keys.first())
            ready.clear()
        }
        onChange()
    }

    @Synchronized fun known(hold: Hold, language: String): Known = ready.getOrPut(hold to language) {
        val aim = aims[hold].orEmpty()
        val all = aim[ALL] ?: Mean()
        // Until there is enough to go by, a letter is taken to be off as much as the others, and those hardly at all.
        val sure = all.count / (all.count + ALL_TRUST)
        Known(
            aim.filterKeys { it != ALL }.mapValues { (_, m) ->
                val x = (m.x * m.count + all.x * sure * LETTER_TRUST) / (m.count + LETTER_TRUST)
                val y = (m.y * m.count + all.y * sure * LETTER_TRUST) / (m.count + LETTER_TRUST)
                val far = hypot(x, y)
                if (far > FARTHEST) Point(x * FARTHEST / far, y * FARTHEST / far) else Point(x, y)
            },
            shapes[hold to language].orEmpty().filterValues { it.times >= KNOWN }.mapValues { it.value.points.copyOf() },
        )
    }

    /** Forgets the shape of [word], however it is held or written. */
    fun forget(language: String, word: String) {
        val folded = Dictionary.fold(word)
        synchronized(this) {
            for ((key, drawn) in shapes) if (key.second == language) drawn.keys.removeAll { Dictionary.fold(it) == folded }
            shapes.values.removeAll { it.isEmpty() }
            ready.clear()
        }
        onChange()
    }

    fun clear() {
        synchronized(this) {
            aims.clear()
            shapes.clear()
            ready.clear()
        }
        onChange()
    }

    @Synchronized fun write(to: Writer) {
        for ((hold, aim) in aims) for ((c, m) in aim) to.write("${hold.layout}\t${hold.wide}\t$c\t${hundredths(m.x)}\t${hundredths(m.y)}\t${hundredths(m.count)}\n")
        for ((key, drawn) in shapes) for ((word, s) in drawn) {
            to.write("${key.first.layout}\t${key.first.wide}\t${key.second}\t$word\t${s.times}\t${hundredths(s.count)}\t${s.points.joinToString(" ") { hundredths(it).toString() }}\n")
        }
    }

    /** Adds what [write] wrote. Lines that make no sense are skipped, and so is what has been learned anew since. */
    @Synchronized fun read(from: Reader) {
        from.forEachLine { line ->
            val parts = line.split('\t')
            val hold = Hold(parts[0], parts.getOrNull(1) == "true")
            fun number(at: Int) = parts[at].toIntOrNull()?.let { it / 100f }
            when (parts.size) {
                6 -> {
                    val c = parts[2].singleOrNull() ?: return@forEachLine
                    val mean = Mean(number(3) ?: return@forEachLine, number(4) ?: return@forEachLine, number(5)?.takeIf { it > 0 } ?: return@forEachLine)
                    aims.getOrPut(hold) { HashMap() }.putIfAbsent(c, mean)
                }
                7 -> {
                    val points = parts[6].split(' ').mapNotNull { it.toIntOrNull()?.div(100f) }.toFloatArray()
                    val times = parts[4].toIntOrNull()?.takeIf { it > 0 } ?: return@forEachLine
                    val count = number(5)?.takeIf { it > 0 } ?: return@forEachLine
                    if (points.size == Swiper.SHAPE * 2) shapes.getOrPut(hold to parts[2]) { LinkedHashMap() }.putIfAbsent(parts[3], Shape(points, times, count))
                }
            }
        }
        ready.clear()
    }

    private fun hundredths(x: Float) = (x * 100).roundToInt()

    private companion object {
        /** Stands for all the letters together. */
        const val ALL = '*'
        /** How many swipes a word that was picked counts as. */
        const val PICKED = 2f
        /** Swiped this often, the shape of a word counts. */
        const val KNOWN = 3
        /** How many swipes make an average. Older ones fade. */
        const val LETTER_MEMORY = 40f
        const val ALL_MEMORY = 300f
        const val SHAPE_MEMORY = 12f
        /** How many letters it takes to go half by them. */
        const val LETTER_TRUST = 12f
        const val ALL_TRUST = 30f
        /** The furthest an aim is taken to be off, in keys. */
        const val FARTHEST = 0.5f
        const val MAX_SHAPES = 500
    }
}
