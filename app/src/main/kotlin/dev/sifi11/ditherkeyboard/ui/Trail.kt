package dev.sifi11.ditherkeyboard.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import design.dither.dither.Bayer
import design.dither.theme.Dither
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/**
 * The ink a swipe leaves on the keys, on a grid of dither cells of [cell] pixels. Each cell holds how
 * much ink is in it, which dries up over time; it is drawn where that beats its Bayer threshold, so
 * the trail breaks up into pixels at its edges and behind the finger.
 */
class Trail(width: Int, height: Int, private val cell: Int, radius: Float, private val still: Boolean) {
    private val columns = ceil(width / cell.toFloat()).toInt().coerceAtLeast(1)
    private val rows = ceil(height / cell.toFloat()).toInt().coerceAtLeast(1)
    private val radius = radius / cell
    private val ink = FloatArray(columns * rows)
    private val pixels = IntArray(columns * rows)
    private val bitmap = Bitmap.createBitmap(columns, rows, Bitmap.Config.ARGB_8888)
    private val image = bitmap.asImageBitmap()
    private val drawn = IntSize(columns * cell, rows * cell)

    /** Where the finger is, while it is down. */
    private var head: Offset? = null
    private var last = 0L

    /** There is ink to draw. */
    var wet by mutableStateOf(false)
        private set
    /** Counts frames, so drawing follows [dry]. */
    private var frame by mutableIntStateOf(0)

    /** Draws on to [at], from where the finger was. */
    fun to(at: Offset) {
        stamp(head ?: at, at)
        head = at
        if (!wet) {
            last = 0L
            wet = true
        }
        frame++
    }

    /** The finger is up: what is left dissolves, or goes at once when motion is reduced. */
    fun lift() {
        head = null
        if (still) ink.fill(0f)
    }

    /** Lets the ink dry until [now], in nanoseconds. False once there is none left. */
    fun dry(now: Long): Boolean {
        val passed = if (last == 0L) 0f else (now - last) / 1e9f
        last = now
        val loss = if (still) 0f else passed / LIFE
        var left = false
        for (i in ink.indices) if (ink[i] > 0f) {
            ink[i] -= loss
            if (ink[i] > 0f) left = true
        }
        // The ink under a resting finger stays fresh.
        head?.let {
            stamp(it, it)
            left = true
        }
        frame++
        wet = left
        return left
    }

    private fun stamp(from: Offset, to: Offset) {
        val ax = from.x / cell
        val ay = from.y / cell
        val dx = to.x / cell - ax
        val dy = to.y / cell - ay
        val long = dx * dx + dy * dy
        val left = (minOf(ax, ax + dx) - radius).toInt().coerceAtLeast(0)
        val right = (maxOf(ax, ax + dx) + radius).toInt().coerceAtMost(columns - 1)
        val top = (minOf(ay, ay + dy) - radius).toInt().coerceAtLeast(0)
        val bottom = (maxOf(ay, ay + dy) + radius).toInt().coerceAtMost(rows - 1)
        for (y in top..bottom) for (x in left..right) {
            val px = x + 0.5f - ax
            val py = y + 0.5f - ay
            val t = if (long == 0f) 0f else ((px * dx + py * dy) / long).coerceIn(0f, 1f)
            val ex = px - dx * t
            val ey = py - dy * t
            val fresh = 1f - (ex * ex + ey * ey) / (radius * radius)
            val i = y * columns + x
            if (fresh > ink[i]) ink[i] = fresh
        }
    }

    /** Draws the trail. Without [dithered] it is a plain soft line. */
    @Composable
    fun Draw(dithered: Boolean, modifier: Modifier) {
        val color = Dither.colors.accent.toArgb()
        LaunchedEffect(this) {
            while (true) {
                snapshotFlow { wet }.first { it }
                while (withFrameNanos(::dry)) Unit
            }
        }
        Canvas(modifier) {
            if (frame < 0 || !wet) return@Canvas
            for (i in pixels.indices) {
                val much = ink[i]
                pixels[i] = when {
                    much <= 0f -> 0
                    dithered -> if (Bayer.threshold(i % columns, i / columns) < much) color else 0
                    else -> (much * 200).roundToInt().coerceIn(0, 255) shl 24 or (color and 0xffffff)
                }
            }
            bitmap.setPixels(pixels, 0, columns, 0, 0, columns, rows)
            drawImage(image, dstOffset = IntOffset.Zero, dstSize = drawn, filterQuality = if (dithered) FilterQuality.None else FilterQuality.Low)
        }
    }

    private companion object {
        /** How long ink takes to dry, in seconds. */
        const val LIFE = 0.5f
    }
}
