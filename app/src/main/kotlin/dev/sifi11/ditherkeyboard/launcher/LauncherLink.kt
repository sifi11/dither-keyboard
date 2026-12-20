package dev.sifi11.ditherkeyboard.launcher

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.sifi11.ditherkeyboard.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Text handed to the launcher's agent from the keyboard. [id] is null until the launcher has taken it. */
data class Asked(val id: String?, val state: State = State.Working, val answer: String = "") {
    enum class State { Working, Done, Failed }
}

/** How far the launcher is with updating this keyboard. */
data class Update(val state: State, val version: String = "", val fraction: Float = 0f, val size: Long = 0, val message: String = "") {
    enum class State { Idle, Checking, Current, Available, Downloading, Ready, Installing, Failed }

    companion object {
        /** Null for a state this version doesn't know. */
        fun of(state: String?, version: String?, fraction: Float, size: Long, message: String?): Update? {
            val s = State.entries.firstOrNull { it.name.equals(state, ignoreCase = true) } ?: return null
            return Update(s, version.orEmpty(), fraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f, size, message.orEmpty())
        }
    }
}

/**
 * The connection to Dither Launcher: a content provider in the launcher, at `<its package>.link`.
 * It takes these calls, and announces changes on its URI:
 *
 * - `state`: the launcher's `palette`, `mode` and `dither`.
 * - `theme`, with the same three: changes the launcher's look, and answers like `state`.
 * - `ask`, with text: starts a task with the launcher's agent, and answers with its `run` id.
 * - `run`, with that id: its `state` (`working`, `done` or `failed`) and, when done, its `answer`.
 * - `update`, with `check`, `download` or nothing: does that for this keyboard's own update, and answers
 *   with how far it is, as in [Update]. The launcher does it because the keyboard has no internet access.
 *
 * Nothing typed goes over it, except text the user selects and asks about.
 * Used from the main thread; the calls themselves happen off it.
 */
class LauncherLink(private val context: Context, private val settings: Settings, private val scope: CoroutineScope) {
    /** Packages that may be the launcher. Tests put their own here. */
    internal var candidates = listOf("dev.sifi11.ditherlauncher", "dev.sifi11.ditherlauncher.debug")

    /** The launcher's package, when it is installed. */
    var launcher by mutableStateOf(find()); private set
    /** The installed launcher is new enough to have a link. */
    var linked by mutableStateOf(false); private set
    var asked by mutableStateOf<Asked?>(null); private set
    /** Null when the launcher can't update the keyboard, or hasn't said yet. */
    var update by mutableStateOf<Update?>(null); private set
    /** Whether [update] is on screen, and worth asking about. */
    var showsUpdate = false

    // One at a time, so changes arrive in the order they were made.
    private val calls = Dispatchers.IO.limitedParallelism(1)
    private var refreshing: Job? = null
    private var again = false
    private var pushes = 0
    private var watched: String? = null
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    /** Reads what the launcher has now. Cheap enough for every time the keyboard opens. */
    fun refresh() {
        if (refreshing?.isActive == true) {
            again = true
            return
        }
        refreshing = scope.launch {
            do {
                again = false
                read()
            } while (again)
        }
    }

    private suspend fun read() {
        launcher = find()
        val target = launcher
        if (target == null) {
            linked = false
            asked = null
            update = null
            settings.launcherLook = null
            return
        }
        watch(target)
        val state = call(target, "state")
        linked = state != null
        // A change still on its way to the launcher is newer than this.
        if (state != null && pushes == 0) settings.launcherLook = look(state)
        if (showsUpdate) update = update(call(target, "update"))
        val task = asked ?: return
        if (task.id == null || task.state != Asked.State.Working) return
        val run = call(target, "run", task.id) ?: return
        // The user may have opened the task while the launcher was answering.
        if (asked != task) return
        asked = when (run.getString("state")) {
            "working" -> task
            "done" -> task.copy(state = Asked.State.Done, answer = run.getString("answer").orEmpty())
            "failed" -> task.copy(state = Asked.State.Failed)
            else -> null
        }
    }

    /** Changes the look here at once, and in the launcher. */
    fun push(look: Look) {
        val target = launcher ?: return
        settings.launcherLook = look
        pushes++
        scope.launch {
            val extras = Bundle().apply {
                putString("palette", look.palette.name)
                putString("mode", look.mode.name)
                putFloat("dither", look.dither)
            }
            val state = call(target, "theme", extras = extras)
            pushes--
            if (pushes > 0) return@launch
            if (state != null) settings.launcherLook = look(state) else refresh()
        }
    }

    /** Looks for a newer version of this keyboard. */
    fun checkForUpdate() = updating("check")
    fun downloadUpdate() = updating("download")

    private fun updating(action: String) {
        val target = launcher ?: return
        scope.launch { update = update(call(target, "update", action)) }
    }

    /** What opens the launcher to install the downloaded update. Android's questions appear over its screen. */
    fun installUpdate(): Intent? = open("keyboard-update")

    /** Starts a task with [text]. [otherwise] runs if the launcher didn't take it. */
    fun ask(text: String, otherwise: () -> Unit) {
        val target = launcher
        if (target == null || !linked) return otherwise()
        if (asked?.state == Asked.State.Working) return
        val waiting = Asked(null)
        asked = waiting
        scope.launch {
            val id = call(target, "ask", text)?.getString("run")
            if (asked !== waiting) return@launch
            asked = id?.let { Asked(it) }
            // It may have finished before this knew its id.
            if (id == null) otherwise() else refresh()
        }
    }

    /** Forgets the task; it stays in the launcher. */
    fun forget() { asked = null }

    /** What opens [task] in the launcher, or the launcher itself if it has no id yet. */
    fun open(task: Asked): Intent? = open(task.id?.let { "run:$it" })

    private fun open(route: String?): Intent? = launcher?.let { target ->
        context.packageManager.getLaunchIntentForPackage(target)?.apply { route?.let { putExtra("route", it) } }
    }

    private fun find() = candidates.firstOrNull { runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess }

    private fun watch(target: String) {
        if (watched == target) return
        context.contentResolver.unregisterContentObserver(observer)
        // Refused when the launcher is too old to have a link; tried again next time.
        watched = target.takeIf { runCatching { context.contentResolver.registerContentObserver(Uri.parse("content://$target.link"), true, observer) }.isSuccess }
    }

    private suspend fun call(target: String, method: String, arg: String? = null, extras: Bundle? = null): Bundle? = withContext(calls) {
        try {
            // Unstable: with a stable client, Android would stop the keyboard when the launcher crashes.
            context.contentResolver.acquireUnstableContentProviderClient("$target.link")?.use { it.call(method, arg, extras) }
        } catch (e: Exception) {
            Log.w("DitherLink", "The launcher didn't answer $method", e)
            null
        }
    }

    private fun update(from: Bundle?) = from?.let {
        Update.of(it.getString("state"), it.getString("version"), it.getFloat("fraction"), it.getLong("size"), it.getString("message"))
    }

    private fun look(from: Bundle) = Look.of(from.getString("palette"), from.getString("mode"), from.getFloat("dither", 1f))
}
