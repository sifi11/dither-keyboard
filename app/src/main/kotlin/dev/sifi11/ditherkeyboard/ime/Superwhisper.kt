package dev.sifi11.ditherkeyboard.ime

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Superwhisper, the dictation app. It records, transcribes and types the words into the field itself,
 * so the keyboard needs no microphone permission and never hears or sees any of it.
 */
object Superwhisper {
    private const val PACKAGE = "com.superultra.superwhisper"

    fun installed(context: Context) = context.packageManager.getLaunchIntentForPackage(PACKAGE) != null

    /**
     * Starts or stops a recording through `superwhisper://record`. That link is documented for the
     * desktop app only, so where this version doesn't answer it, the app opens instead. Without
     * the app, its Google Play page does.
     */
    fun toggle(context: Context) {
        val packages = context.packageManager
        val record = Intent(Intent.ACTION_VIEW, Uri.parse("superwhisper://record")).setPackage(PACKAGE)
        val intent = record.takeIf { it.resolveActivity(packages) != null }
            ?: packages.getLaunchIntentForPackage(PACKAGE)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$PACKAGE"))
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
