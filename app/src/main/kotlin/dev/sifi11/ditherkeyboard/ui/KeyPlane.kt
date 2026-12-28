package dev.sifi11.ditherkeyboard.ui

import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import design.dither.dither.Bayer
import design.dither.dither.fineCellPx
import design.dither.theme.Dither
import design.dither.theme.Durations
import design.dither.theme.LocalReduceMotion
import design.dither.theme.Radius
import dev.sifi11.ditherkeyboard.data.Settings
import dev.sifi11.ditherkeyboard.ime.DitherKeyboardService.Companion.upper
import dev.sifi11.ditherkeyboard.ime.EnterKind
import dev.sifi11.ditherkeyboard.ime.KeyboardActions
import dev.sifi11.ditherkeyboard.ime.KeyboardState
import dev.sifi11.ditherkeyboard.ime.Shift
import dev.sifi11.ditherkeyboard.keys.Action
import dev.sifi11.ditherkeyboard.keys.Geometry
import dev.sifi11.ditherkeyboard.keys.Key
import dev.sifi11.ditherkeyboard.keys.Layouts
import dev.sifi11.ditherkeyboard.keys.Page
import dev.sifi11.ditherkeyboard.typing.Tap
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val HOLD = 350L
private const val REPEAT = 48L
private val previewHeight = 44.dp

/** The choices over a held key. */
private data class Choices(val options: List<String>, val left: Float, val cell: Float, val top: Float, val selected: Int)

/** One finger. */
private class Touch(var index: Int, val x: Float, val y: Float) {
    var job: Job? = null
    var lastX = x
    var dragged = false
    var slid = false
    var done = false
    /** Where the finger has been, while it could be swiping. */
    val path = arrayListOf(Offset(x, y))
    var swiping = false
}

/**
 * A block of keys. One gesture handler covers all of them, so fast typing with overlapping fingers
 * keeps its order and touches between keys go to the nearest one. Each key still has its own
 * semantics for screen readers.
 */
@Composable
fun KeyPlane(rows: List<List<Key>>, height: Dp, state: KeyboardState, settings: Settings, actions: KeyboardActions, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth().height(height)) {
        val density = LocalDensity.current
        val width = constraints.maxWidth.toFloat()
        val rowHeight = with(density) { height.toPx() } / rows.size
        val placed = remember(rows, width, rowHeight) { Geometry.place(rows, width, rowHeight) }
        val glow = remember(placed) { List(placed.size) { Animatable(0f) } }
        val held = remember(placed) { mutableStateMapOf<Int, Boolean>() }
        var choices by remember(placed) { mutableStateOf<Choices?>(null) }
        val view = LocalView.current
        val still = LocalReduceMotion.current
        val act by rememberUpdatedState(actions)
        val trail = remember(placed, still) { with(density) { Trail(constraints.maxWidth, height.roundToPx(), fineCellPx(), 9.dp.toPx(), still) } }
        val shifted = state.shift != Shift.Off

        fun buzz(kind: Int) {
            if (settings.haptics) view.performHapticFeedback(kind)
        }

        Box(
            Modifier.fillMaxWidth().height(height).pointerInput(placed, still, trail) {
                val touches = LinkedHashMap<PointerId, Touch>()
                val slop = 12.dp.toPx()
                val step = 9.dp.toPx()

                coroutineScope {
                    val scope: CoroutineScope = this

                    fun light(index: Int, on: Boolean) {
                        if (on) held[index] = true else held.remove(index)
                        scope.launch {
                            if (on) glow[index].snapTo(1f)
                            else glow[index].animateTo(0f, tween(if (still) 0 else Durations.EXIT * 2, easing = LinearEasing))
                        }
                    }

                    /** Lights a key a swipe passes over, which dissolves behind it. */
                    fun pass(index: Int) {
                        if (!still) scope.launch {
                            glow[index].snapTo(1f)
                            glow[index].animateTo(0f, tween(Durations.EXIT * 2, easing = LinearEasing))
                        }
                    }

                    fun swipes(touch: Touch) = state.swipes && !state.ctrl && !state.alt && Geometry.isLetter(placed[touch.index].key)

                    fun swipe(touch: Touch, at: Offset) {
                        if (!touch.swiping) {
                            touch.swiping = true
                            touch.job?.cancel()
                            light(touch.index, false)
                            touch.path.forEach(trail::to)
                        }
                        trail.to(at)
                        val next = Geometry.at(placed, at.x, at.y)
                        if (next >= 0 && next != touch.index) {
                            touch.index = next
                            if (Geometry.isLetter(placed[next].key)) pass(next)
                        }
                    }

                    fun hold(touch: Touch) {
                        touch.job?.cancel()
                        val cell = placed[touch.index]
                        val action = cell.key.action
                        touch.job = when {
                            action == Action.Delete || action is Action.Raw && action.code in ARROWS -> scope.launch {
                                delay(HOLD)
                                while (true) {
                                    act.press(action)
                                    buzz(HapticFeedbackConstants.CLOCK_TICK)
                                    delay(REPEAT)
                                }
                            }
                            action is Action.Text && cell.key.alternates.isNotEmpty() -> scope.launch {
                                delay(HOLD)
                                val options = cell.key.alternates.map { if (state.shift != Shift.Off) upper(it) else it }
                                val each = minOf(42.dp.toPx(), size.width / options.size.toFloat())
                                val left = (cell.centerX - each / 2).coerceIn(0f, (size.width - each * options.size).coerceAtLeast(0f))
                                val selected = ((cell.centerX - left) / each).toInt().coerceIn(0, options.lastIndex)
                                choices = Choices(options, left, each, cell.top - previewHeight.toPx(), selected)
                                buzz(HapticFeedbackConstants.LONG_PRESS)
                            }
                            cell.key.held != null -> scope.launch {
                                delay(HOLD)
                                touch.done = true
                                light(touch.index, false)
                                buzz(HapticFeedbackConstants.LONG_PRESS)
                                act.press(cell.key.held)
                            }
                            else -> null
                        }
                    }

                    /** Where the finger landed on its key. A key slid to was chosen, not hit. */
                    fun tap(touch: Touch): Tap? {
                        if (touch.slid) return null
                        val cell = placed[touch.index]
                        return Tap((touch.x - cell.centerX) / (cell.right - cell.left), (touch.y - (cell.top + cell.bottom) / 2) / (cell.bottom - cell.top))
                    }

                    fun lift(touch: Touch) {
                        if (touch.done) return
                        touch.done = true
                        touch.job?.cancel()
                        if (touch.swiping) {
                            trail.lift()
                            act.swipe(touch.path.mapNotNull { Geometry.point(placed, it.x, it.y) })
                            return
                        }
                        light(touch.index, false)
                        val picked = choices
                        choices = null
                        when (val action = placed[touch.index].key.action) {
                            is Action.Text -> if (picked != null) act.type(picked.options[picked.selected]) else act.press(action, tap(touch))
                            Action.Space -> if (!touch.dragged) act.press(action)
                            Action.Enter, Action.NextLanguage, is Action.Show -> act.press(action)
                            else -> Unit
                        }
                    }

                    fun cancel(touch: Touch) {
                        touch.done = true
                        touch.job?.cancel()
                        if (touch.swiping) trail.lift() else light(touch.index, false)
                        choices = null
                    }

                    fun down(id: PointerId, at: Offset) {
                        // Rolling onto the next key before lifting the last: the earlier letter goes first.
                        touches.values.toList().forEach { if (it.swiping || placed[it.index].key.action is Action.Text || placed[it.index].key.action == Action.Space) lift(it) }
                        val index = Geometry.at(placed, at.x, at.y)
                        if (index < 0) return
                        val touch = Touch(index, at.x, at.y)
                        touches[id] = touch
                        light(index, true)
                        buzz(HapticFeedbackConstants.KEYBOARD_TAP)
                        when (val action = placed[index].key.action) {
                            Action.Delete, Action.Shift, Action.Ctrl, Action.Alt, is Action.Raw -> act.press(action)
                            else -> Unit
                        }
                        hold(touch)
                    }

                    fun move(touch: Touch, at: Offset) {
                        if (touch.done) return
                        val cell = placed[touch.index]
                        val open = choices
                        if (open == null && (touch.swiping || swipes(touch))) touch.path += at
                        when {
                            touch.swiping -> swipe(touch, at)
                            open != null -> {
                                val selected = ((at.x - open.left) / open.cell).toInt().coerceIn(0, open.options.lastIndex)
                                if (selected != open.selected) {
                                    choices = open.copy(selected = selected)
                                    buzz(HapticFeedbackConstants.CLOCK_TICK)
                                }
                            }
                            cell.key.action == Action.Space -> {
                                if (!touch.dragged && abs(at.x - touch.x) > slop) {
                                    touch.dragged = true
                                    touch.lastX = at.x
                                }
                                while (touch.dragged && abs(at.x - touch.lastX) >= step) {
                                    val by = if (at.x > touch.lastX) 1 else -1
                                    touch.lastX += by * step
                                    act.moveCursor(by)
                                    buzz(HapticFeedbackConstants.CLOCK_TICK)
                                }
                            }
                            cell.key.action is Action.Text -> {
                                // Slide to a neighbour to fix a miss before lifting. A little drift doesn't count.
                                val swipes = swipes(touch)
                                val spare = (cell.right - cell.left) * if (swipes) 0.2f else 0.35f
                                val out = at.x < cell.left - spare || at.x > cell.right + spare || at.y < cell.top - spare || at.y > cell.bottom + spare
                                if (out && swipes) return swipe(touch, at)
                                val next = if (out) Geometry.at(placed, at.x, at.y) else touch.index
                                if (next >= 0 && next != touch.index && placed[next].key.action is Action.Text) {
                                    light(touch.index, false)
                                    touch.index = next
                                    touch.slid = true
                                    light(next, true)
                                    hold(touch)
                                }
                            }
                        }
                    }

                    try {
                        awaitPointerEventScope {
                            while (true) {
                                for (change in awaitPointerEvent().changes) {
                                    when {
                                        change.changedToDown() -> down(change.id, change.position)
                                        !change.pressed && change.previousPressed -> touches.remove(change.id)?.let {
                                            // An up that arrives already consumed is the system taking the gesture away.
                                            if (change.isConsumed) cancel(it) else {
                                                // Where a swipe ends says a lot about its last letter.
                                                if (it.swiping) move(it, change.position)
                                                lift(it)
                                            }
                                        }
                                        change.pressed -> touches[change.id]?.let { touch ->
                                            // Moves since the last frame arrive together; a swipe needs them all.
                                            change.historical.forEach { if (touch.swiping) move(touch, it.position) }
                                            move(touch, change.position)
                                        }
                                    }
                                    change.consume()
                                }
                            }
                        }
                    } finally {
                        choices = null
                        held.clear()
                        trail.lift()
                    }
                }
            },
        ) {
            placed.forEachIndexed { i, cell ->
                key(i, cell.key.label) {
                    val left = cell.left.roundToInt()
                    val top = cell.top.roundToInt()
                    KeyCap(
                        cell.key, state, settings.roundKeys, glow[i], { act.press(it) },
                        with(density) {
                            Modifier.offset { IntOffset(left, top) }
                                .size((cell.right.roundToInt() - left).toDp(), (cell.bottom.roundToInt() - top).toDp())
                        },
                    )
                }
            }
            trail.Draw(Dither.intensity > 0f, Modifier.matchParentSize())
            val open = choices
            if (open != null) {
                Bubble(Modifier.offset { IntOffset(open.left.roundToInt(), open.top.roundToInt()) }) {
                    open.options.forEachIndexed { i, option ->
                        val on = i == open.selected
                        Box(
                            Modifier.width(with(density) { open.cell.toDp() }).fillMaxHeight().padding(3.dp)
                                .clip(RoundedCornerShape(Radius.xs)).background(if (on) Dither.colors.accent else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) { Text(option, style = Dither.type.title, color = if (on) Dither.colors.onAccent else Dither.colors.text, maxLines = 1) }
                    }
                }
            } else if (settings.previews && !state.field.password) {
                placed.indices.filter { held[it] == true }.forEach { i ->
                    val cell = placed[i]
                    val action = cell.key.action as? Action.Text ?: return@forEach
                    val wide = with(density) { maxOf(cell.right - cell.left, 40.dp.toPx()) }
                    val left = (cell.centerX - wide / 2).coerceIn(0f, (width - wide).coerceAtLeast(0f))
                    Bubble(Modifier.offset { IntOffset(left.roundToInt(), (cell.top - previewHeight.toPx()).roundToInt()) }) {
                        Box(Modifier.width(with(density) { wide.toDp() }).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            Text(if (shifted) upper(action.text) else action.text, style = Dither.type.headline, color = Dither.colors.text, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

private val ARROWS = setOf(Layouts.LEFT, Layouts.RIGHT, Layouts.UP, Layouts.DOWN)

@Composable
private fun Bubble(modifier: Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(Radius.s)
    Row(
        modifier.height(previewHeight).clip(shape).background(Dither.colors.high).border(1.dp, Dither.colors.hairlineStrong, shape).clearAndSetSemantics {},
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** Repeating Bayer tiles at 32 densities, for the pressed state's dissolve. */
private object Tiles {
    private val cache = HashMap<Triple<Int, Int, Int>, ShaderBrush>()

    fun brush(color: Color, cell: Int, density: Float): ShaderBrush {
        val level = (density.coerceIn(0f, 1f) * 32).roundToInt()
        // A theme change leaves old colours behind; start over rather than keep them all.
        if (cache.size > 256) cache.clear()
        return cache.getOrPut(Triple(color.toArgb(), cell, level)) {
            val side = 8 * cell
            val pixels = IntArray(side * side) { i -> if (Bayer.threshold(i % side / cell, i / side / cell) < level / 32f) color.toArgb() else 0 }
            ShaderBrush(ImageShader(Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
        }
    }
}

/**
 * A key. Letters are raised, the rest one step lower, Enter carries the view's one accent. Under the
 * finger the corners square off, unless [round], and the cap fills; on release the fill dissolves in Bayer order.
 */
@Composable
private fun KeyCap(key: Key, state: KeyboardState, round: Boolean, glow: Animatable<Float, *>, press: (Action) -> Unit, modifier: Modifier) {
    val colors = Dither.colors
    val intensity = Dither.intensity
    val action = key.action
    val shifted = state.shift != Shift.Off
    val active = action == Action.Shift && shifted || action == Action.Ctrl && state.ctrl || action == Action.Alt && state.alt
    val fill = when {
        action == Action.Enter -> colors.accent
        active -> colors.accentWash
        action is Action.Text || action == Action.Space -> colors.raised
        else -> colors.surface
    }
    val line = if (action == Action.Enter || active) colors.accent else colors.hairline
    val tint = when {
        action == Action.Enter -> colors.onAccent
        active -> colors.accent
        action is Action.Text -> colors.text
        else -> colors.textSecondary
    }
    val pressed = if (action == Action.Enter) colors.onAccent.copy(alpha = 0.35f) else colors.hairlineStrong
    val speckle = colors.hairlineStrong
    val label = if (action is Action.Text && shifted) upper(key.label) else key.label
    val spoken = describe(key, label, state)

    Box(
        modifier
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                if (active) stateDescription = if (state.shift == Shift.Lock && action == Action.Shift) "Locked" else "On"
                onClick { press(action); true }
                key.held?.let { held -> onLongClick(if (held == Action.Show(Page.Emoji)) "Emoji" else "Languages") { press(held); true } }
            }
            .padding(horizontal = 2.5.dp, vertical = 3.5.dp)
            .drawWithCache {
                val cell = fineCellPx()
                val path = Path()
                val stroke = Stroke(1.dp.toPx())
                val rest = if (action == Action.Enter) size.height / 2 else Radius.s.toPx()
                val square = if (round) rest else 5.dp.toPx()
                onDrawBehind {
                    val g = glow.value
                    val corner = CornerRadius(rest + (square - rest) * g)
                    drawRoundRect(fill, cornerRadius = corner)
                    val textured = action == Action.Space && intensity > 0f
                    if (g > 0f || textured) {
                        path.reset()
                        path.addRoundRect(RoundRect(0f, 0f, size.width, size.height, corner))
                        clipPath(path) {
                            // The space bar always carries a little of the pixel layer.
                            if (textured) drawRect(Tiles.brush(speckle, cell, 0.16f * intensity))
                            if (g > 0f) if (intensity > 0f) drawRect(Tiles.brush(pressed, cell, g)) else drawRect(pressed, alpha = g)
                        }
                    }
                    val inset = stroke.width / 2
                    drawRoundRect(line, Offset(inset, inset), Size(size.width - stroke.width, size.height - stroke.width), corner, stroke)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val glyph = glyph(action, state)
        when {
            glyph != null -> Icon(glyph, null, Modifier.size(if (action is Action.Raw) 16.dp else 20.dp), tint = tint)
            action == Action.Space -> if (state.languages.size > 1 && state.page == Page.Letters) {
                Text(state.language.ownName, style = Dither.type.small, color = colors.textSecondary, maxLines = 1, softWrap = false)
            }
            action is Action.Text && label.length == 1 && label[0].isLetter() -> Text(label, style = Dither.type.title.copy(fontSize = 21.sp, letterSpacing = 0.sp), color = tint, maxLines = 1)
            action is Action.Text -> Text(label, style = Dither.type.mono.copy(fontSize = 19.sp, lineHeight = 24.sp), color = tint, maxLines = 1)
            else -> Text(label, style = Dither.type.button, color = tint, maxLines = 1, softWrap = false)
        }
        if (key.held == Action.Show(Page.Emoji)) Icon(Glyphs.Emoji, null, Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 5.dp).size(9.dp), tint = colors.textTertiary)
        if (key.hint != null) Text(key.hint, Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 5.dp), style = Dither.type.monoSmall, color = colors.textTertiary)
    }
}

private fun glyph(action: Action, state: KeyboardState): ImageVector? = when (action) {
    Action.Shift -> when (state.shift) {
        Shift.Off -> Glyphs.Shift
        Shift.Once -> Glyphs.ShiftOn
        Shift.Lock -> Glyphs.ShiftLock
    }
    Action.Delete -> Glyphs.Delete
    Action.Enter -> when (state.field.enter) {
        EnterKind.Newline -> Glyphs.Enter
        EnterKind.Go, EnterKind.Next -> Glyphs.Next
        EnterKind.Search -> Glyphs.Search
        EnterKind.Send -> Glyphs.Send
        EnterKind.Done -> Glyphs.Done
    }
    Action.Show(Page.Emoji) -> Glyphs.Emoji
    Action.NextLanguage -> Glyphs.Switch
    Action.Raw(Layouts.LEFT) -> Glyphs.Left
    Action.Raw(Layouts.RIGHT) -> Glyphs.Right
    Action.Raw(Layouts.UP) -> Glyphs.Up
    Action.Raw(Layouts.DOWN) -> Glyphs.Down
    else -> null
}

private fun describe(key: Key, label: String, state: KeyboardState) = when (val action = key.action) {
    Action.Enter -> if (state.field.enter == EnterKind.Newline) "Enter" else state.field.enter.name
    is Action.Show -> when (action.page) {
        Page.Letters -> "Letters"
        Page.Symbols -> "Symbols"
        Page.MoreSymbols -> "More symbols"
        Page.Number -> "Numbers"
        Page.Emoji -> "Emoji"
        Page.Languages -> "Languages"
    }
    else -> label
}
