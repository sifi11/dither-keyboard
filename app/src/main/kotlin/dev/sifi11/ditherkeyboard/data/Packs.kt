package dev.sifi11.ditherkeyboard.data

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.sifi11.ditherkeyboard.keys.Language
import dev.sifi11.ditherkeyboard.typing.Dictionary
import dev.sifi11.ditherkeyboard.typing.LanguageModel
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

/** A language's words and which follow which. */
class LanguageData(val dictionary: Dictionary, val model: LanguageModel)

/**
 * The language packs on this phone, in [dir]. The keyboard has no internet access, so someone else
 * downloads them; only the files in [catalog] are taken, whoever hands them over.
 */
class Packs(private val dir: File, val catalog: Map<Language, Offer>) {
    /** A pack to be had: how big it is, and its checksum. */
    data class Offer(val size: Long, val sha256: String)

    private var files by mutableStateOf(scan())

    /** The pack for [language], if there is one here. */
    fun file(language: Language): File? = files[language]

    /** Whether the one here is older than the one to be had. */
    fun outdated(language: Language) = files[language]?.let { file -> catalog[language]?.let { it.name(language) != file.name } } == true

    /** Takes a pack in from [stream] and returns its language, or null if it isn't one of [catalog]. Slow, so not for the main thread. */
    @Synchronized fun install(stream: InputStream): Language? {
        dir.mkdirs()
        val coming = File.createTempFile("coming", null, dir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val most = catalog.values.maxOfOrNull { it.size } ?: return null
            var size = 0L
            coming.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    size += n
                    // Whatever was picked, it isn't a pack.
                    if (size > most) return null
                    digest.update(buffer, 0, n)
                    out.write(buffer, 0, n)
                }
            }
            val sum = digest.digest().joinToString("") { "%02x".format(it) }
            val (language, offer) = catalog.entries.firstOrNull { it.value.sha256 == sum } ?: return null
            val old = files[language]
            val new = File(dir, offer.name(language))
            if (!coming.renameTo(new)) return null
            if (old != null && old != new) old.delete()
            files = scan()
            return language
        } finally {
            coming.delete()
        }
    }

    @Synchronized fun remove(language: Language) {
        files[language]?.delete()
        files = scan()
    }

    private fun scan(): Map<Language, File> = dir.listFiles().orEmpty().filter { it.name.endsWith(SUFFIX) }
        .mapNotNull { file -> Language.of(file.name.substringBefore('-'))?.let { it to file } }.toMap()

    /** Part of the checksum, so a new version of a pack is a new file. */
    private fun Offer.name(language: Language) = "${language.code}-${sha256.take(12)}$SUFFIX"

    companion object {
        /** The pre-release on GitHub that has the packs. */
        const val RELEASE = "languages-2"
        private const val SUFFIX = ".ditherpack"

        fun url(language: Language) = "https://github.com/sifi11/dither-keyboard/releases/download/$RELEASE/${language.code}$SUFFIX"

        /** Reads "code<TAB>size<TAB>sha256" lines, as tools/build-packs.py writes them. */
        fun catalog(lines: List<String>): Map<Language, Offer> = lines.filter { it.isNotBlank() }.mapNotNull { line ->
            val (code, size, sha256) = line.split('\t')
            Language.of(code)?.let { it to Offer(size.toLong(), sha256) }
        }.toMap()

        /** What is in a pack, or null if it can't be read. */
        fun read(file: File): LanguageData? = try {
            ZipFile(file).use { zip ->
                fun open(name: String) = zip.getInputStream(zip.getEntry(name))
                LanguageData(Dictionary.read(open("words.txt").bufferedReader()), LanguageModel.read(open("model.bin")))
            }
        } catch (e: Exception) {
            Log.w("Packs", "Couldn't read ${file.name}", e)
            null
        }
    }
}
