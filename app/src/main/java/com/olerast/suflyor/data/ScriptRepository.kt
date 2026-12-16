package com.olerast.suflyor.data

import com.olerast.suflyor.inAppLanguage
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.olerast.suflyor.App
import com.olerast.suflyor.R
import com.olerast.suflyor.Settings
import com.olerast.suflyor.diag.DiagLog
import com.olerast.suflyor.doc.ImportWarning
import com.olerast.suflyor.doc.MarkdownImporter
import com.olerast.suflyor.doc.Paragraph
import com.olerast.suflyor.doc.ScriptDocument
import com.olerast.suflyor.script.ScriptLayout
import com.olerast.suflyor.script.ScriptModel
import com.olerast.suflyor.script.SpeechLang
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Library of scripts, one JSON file per script in filesDir/scripts. Keeps the imported paragraphs (so layout
 * settings can change later) and the layout of the current script, which the session engine follows.
 * List and selection are Compose state, so screens update by themselves.
 */
class ScriptRepository(context: Context, private val settings: Settings) {
    data class Meta(
        val id: String,
        val title: String,
        val format: String,
        val words: Int,
        val updatedAt: Long,
        val language: SpeechLang,
    )

    /** Resources are looked up when needed, so the sample and fallback titles follow the current app language. */
    private val appContext = context.applicationContext

    /** Declared before init: a save failure there already posts a toast. */
    private val main = Handler(Looper.getMainLooper())
    private val queue = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val dir = File(context.filesDir, "scripts")
    private var index = emptyList<Meta>()
    private var selected: String? = null
    var ready by mutableStateOf(false)
        private set

    internal fun enqueue(action: () -> Unit) {
        queue.execute {
            try {
                action()
            } catch (e: Exception) {
                DiagLog.e("Script operation failed", e)
                warn(appContext.inAppLanguage().getString(R.string.library_save_failed, e.javaClass.simpleName))
            }
        }
    }

    fun whenReady(action: () -> Unit) {
        if (ready) action() else enqueue { main.post(action) }
    }

    private fun publishIndex(value: List<Meta>) {
        index = value
        main.post { items = value }
    }
    private val legacyFile = File(context.filesDir, "script.json")

    var items by mutableStateOf<List<Meta>>(emptyList())
        private set
    var currentId by mutableStateOf<String?>(null)
        private set

    var document: ScriptDocument = ScriptDocument("", "", emptyList())
        private set
    var model: ScriptModel = ScriptModel.EMPTY
        private set

    /** Bumped whenever [model] is rebuilt, so screens showing the current script recompose. */
    var layoutVersion by mutableIntStateOf(0)
        private set

    init {
        enqueue {
            try {
                dir.mkdirs()
                migrateLegacy()
                refresh()
                val last = settings.currentScriptId?.takeIf { id -> index.any { it.id == id } }
                    ?: index.firstOrNull()?.id
                if (last == null) {
                    val doc = sample()
                    if (add(doc) == null) present(null, doc)
                } else if (!select(last)) present(null, sample())
            } finally {
                main.post { ready = true }
            }
        }
    }

    private fun warn(message: String) {
        main.post { Toast.makeText(appContext.inAppLanguage(), message, Toast.LENGTH_LONG).show() }
    }

    fun select(id: String): Boolean {
        val doc = read(id) ?: run {
            warn(appContext.inAppLanguage().getString(R.string.script_unreadable))
            return false
        }
        present(id, doc)
        return true
    }

    private fun present(id: String?, doc: ScriptDocument) {
        val layout = ScriptLayout.build(doc, settings.phraseMode, settings.maxWords, settings.speechLangFor(doc))
        selected = id
        main.post {
            currentId = id
            if (id != null) settings.currentScriptId = id
            document = doc
            applyLayout(layout)
        }
    }

    /** Adds a script and makes it current. @return its id, or null when it couldn't be saved (the user is told). */
    fun add(doc: ScriptDocument): String? {
        val id = newId()
        val meta = write(id, doc, createdAt = System.currentTimeMillis()) ?: return null
        publishIndex(LibraryIndex.put(index, meta, Meta::id, Meta::updatedAt))
        present(id, doc)
        return id
    }

    /**
     * Writes several scripts (restoring a backup) without changing the current one. Safe off the main thread;
     * call [refresh] in the same queue task afterwards.
     */
    internal fun writeAll(docs: List<ScriptDocument>): ScriptRestore.Result {
        val existing = dir.listFiles { f -> f.extension == "json" }.orEmpty()
            .asSequence().mapNotNull { read(it.nameWithoutExtension) }
        val now = System.currentTimeMillis()
        // Older timestamps for later files keep the archive's order at the top of the library.
        return ScriptRestore.write(existing, docs) { i, doc ->
            write(newId(), doc, createdAt = now - i, updatedAt = now - i) != null
        }
    }

    /** Re-reads the library list (after [writeAll]). */
    fun refresh() {
        publishIndex(loadAllMeta())
    }

    /** A copy next to the original, for trying another version of the text. @return the copy's id. */
    fun duplicate(id: String, copyTitle: (String) -> String): String? {
        val doc = read(id) ?: run {
            warn(appContext.inAppLanguage().getString(R.string.script_unreadable))
            return null
        }
        return add(doc.copy(title = copyTitle(doc.title)))
    }

    fun update(id: String, doc: ScriptDocument): Boolean {
        val created = runCatching { JSONObject(readText(file(id))).optLong("createdAt") }.getOrNull()
        if (created == null) {
            warn(appContext.inAppLanguage().getString(R.string.script_unreadable))
            return false
        }
        val meta = write(id, doc, created) ?: return false
        publishIndex(LibraryIndex.put(index, meta, Meta::id, Meta::updatedAt))
        if (id == selected) present(id, doc)
        return true
    }

    fun delete(id: String) = enqueue {
        AtomicFile(file(id)).delete()
        check(!file(id).exists())
        publishIndex(LibraryIndex.remove(index, id, Meta::id))
        if (id == selected) {
            val next = index.firstOrNull()?.id
            if (next != null) {
                if (!select(next)) present(null, sample())
            } else {
                val doc = sample()
                if (add(doc) == null) present(null, doc)
            }
        }
    }

    internal fun idForTitle(title: String): String? = index.firstOrNull { it.title == title }?.id

    fun allDocuments(): List<ScriptDocument>? {
        val titles = index.associate { it.id to it.title }
        val files = checkNotNull(dir.listFiles())
        if (legacyFile.exists()) {
            warn(appContext.inAppLanguage().getString(R.string.backup_incomplete, 1, legacyFile.name))
            return null
        }
        val ids = titles.keys + files.filter { it.extension == "json" || it.name.endsWith(".json.broken") }
            .map { it.nameWithoutExtension }
        return completeBackup(ids.toList(), ::read) { failed ->
            val names = failed.joinToString { titles[it] ?: it }
            warn(appContext.inAppLanguage().getString(R.string.backup_incomplete, failed.size, names))
        }
    }

    private fun newId(): String = generateSequence { UUID.randomUUID().toString().substring(0, 8) }
        .first { !file(it).exists() && !File(dir, "$it.json.bak").exists() }

    fun documentOf(id: String): ScriptDocument? = document.takeIf { id == currentId }

    /** Rebuilds the layout of the current script after layout settings change and hands it to the engine. */
    fun relayout() {
        applyLayout(ScriptLayout.build(document, settings.phraseMode, settings.maxWords, settings.speechLangFor(document)))
    }

    private fun applyLayout(layout: ScriptModel) {
        model = layout
        App.instance.engine.setScript(model)
        layoutVersion++
    }

    private fun file(id: String) = File(dir, "$id.json")

    /** @return the library entry of the script now on disk, or null on failure (logged and shown to the user). */
    private fun write(id: String, doc: ScriptDocument, createdAt: Long, updatedAt: Long = System.currentTimeMillis()): Meta? {
        // Counted with the speech language's rules: "don't" is one English word, not two.
        val lang = settings.speechLangFor(doc)
        val words = ScriptLayout.build(doc, phraseMode = false, lang = lang).spokenWords
        val json = JSONObject().apply {
            put("id", id)
            put("title", doc.title)
            put("format", doc.format)
            put("createdAt", createdAt)
            put("updatedAt", updatedAt)
            put("words", words)
            put(KEY_WORDS_LANG, lang.code)
            put(KEY_DETECTED_LANG, SpeechLang.detect(doc).code)
            put(KEY_WARNING_CODES, JSONArray(doc.warnings.map { it.code }))
            doc.speechLang?.let { put(KEY_SPEECH_LANG, it) }
            put("paragraphs", JSONArray().apply {
                doc.paragraphs.forEach { p ->
                    put(JSONObject().apply {
                        put("text", p.text)
                        put("kind", p.kind.name)
                        put("em", JSONArray().apply { p.emphasis.forEach { put(it.first); put(it.last) } })
                    })
                }
            })
        }
        return writeText(file(id), json.toString()).onFailure {
            DiagLog.e("Couldn't save script", it)
            val msg = appContext.getString(R.string.library_save_failed, it.message ?: it.javaClass.simpleName)
            main.post { Toast.makeText(appContext, msg, Toast.LENGTH_LONG).show() }
        }.map { Meta(id, doc.title, formatCode(doc.format), words, updatedAt, lang) }.getOrNull()
    }

    /**
     * Whole-file replace: a full storage or a killed process leaves the previous version, never half a file.
     * AtomicFile also restores its backup if an earlier write was cut short.
     */
    private fun writeText(f: File, text: String): Result<Unit> = runCatching {
        replaceScript(f) { it.write(text.toByteArray()) }
    }

    private fun readText(f: File): String = String(AtomicFile(f).readFully(), Charsets.UTF_8)

    private fun read(id: String): ScriptDocument? = runCatching { parse(JSONObject(readText(file(id)))) }.getOrNull()

    private fun parse(o: JSONObject): ScriptDocument {
        val arr = o.getJSONArray("paragraphs")
        val paragraphs = (0 until arr.length()).map { i ->
            val p = arr.getJSONObject(i)
            val em = p.optJSONArray("em") ?: JSONArray()
            Paragraph(
                p.getString("text"),
                runCatching { Paragraph.Kind.valueOf(p.optString("kind", "BODY")) }.getOrDefault(Paragraph.Kind.BODY),
                (0 until em.length() / 2).map { k -> em.getInt(2 * k)..em.getInt(2 * k + 1) },
            )
        }
        // Unknown codes (saved by a newer version) are skipped; before 0.4 warnings were saved as Russian sentences.
        val warnings = o.optJSONArray(KEY_WARNING_CODES)?.strings()?.mapNotNull { ImportWarning.fromCode(it) }
            ?: o.optJSONArray("warnings")?.strings()?.map { ImportWarning.fromLegacyText(it) }
            ?: emptyList()
        return ScriptDocument(
            o.optString("title", appContext.getString(R.string.common_untitled)),
            formatCode(o.optString("format", "?")),
            paragraphs,
            warnings,
            speechLang = o.optString(KEY_SPEECH_LANG).takeIf { SpeechLang.fromCode(it) != null },
        )
    }

    private fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }

    private fun loadAllMeta(): List<Meta> = (dir.listFiles { f -> f.extension == "json" } ?: emptyArray())
        .mapNotNull { f ->
            runCatching {
                val o = JSONObject(readText(f))
                val format = formatCode(o.optString("format"))
                val (words, language) = wordCount(f, o)
                Meta(f.nameWithoutExtension, o.optString("title"), format, words, o.optLong("updatedAt"), language)
            }.onFailure {
                // Only the class: an org.json message quotes the whole file, that is the script's text.
                if (it is JSONException) {
                    // Leave broken JSON available for recovery.
                    DiagLog.e("Unreadable script file ${f.name} (${it.javaClass.simpleName})")
                    // Keep the original in place so a backup cannot silently omit it.
                } else {
                    // Out of memory, a read error: the file may be fine, so it stays and is tried again next time.
                    DiagLog.e("Couldn't read script file ${f.name} (${it.javaClass.simpleName})")
                }
            }.getOrNull()
        }
        .sortedByDescending { it.updatedAt }

    /**
     * The saved word count, recounted when it was made with another speech language than the one that applies now
     * (files from 0.3 were always counted the Russian way). Only the count is rewritten, so the order stays.
     */
    private fun wordCount(f: File, o: JSONObject): Pair<Int, SpeechLang> {
        val counted = SpeechLang.fromCode(o.optString(KEY_WORDS_LANG))
        val own = SpeechLang.fromCode(o.optString(KEY_SPEECH_LANG))
        val fixed = SpeechLang.fromCode(settings.speechLang)
        val detected = SpeechLang.fromCode(o.optString(KEY_DETECTED_LANG))
        if (counted != null && counted == (own ?: fixed ?: detected)) return o.optInt("words") to counted
        val doc = parse(o)
        val lang = settings.speechLangFor(doc)
        val words = ScriptLayout.build(doc, phraseMode = false, lang = lang).spokenWords
        o.put("words", words)
        o.put(KEY_WORDS_LANG, lang.code)
        o.put(KEY_DETECTED_LANG, SpeechLang.detect(doc).code)
        writeText(f, o.toString()).onFailure { DiagLog.e("Couldn't update the word count", it) }
        return words to lang
    }

    /** After the speech language setting changes: the current layout and every library word count follow it. */
    fun onSpeechLangChanged() {
        relayout()
        enqueue { refresh() }
    }

    /** One script's speech language (a SpeechLang code), or null to follow the default in Settings. */
    fun setSpeechLang(id: String, code: String?) = enqueue {
        val doc = read(id) ?: return@enqueue
        if (doc.speechLang != code) update(id, doc.copy(speechLang = code))
    }

    private fun migrateLegacy() {
        if (!legacyFile.exists()) return
        val doc = runCatching { parse(JSONObject(legacyFile.readText())) }.getOrNull()
        if (doc == null || doc.isEmpty) {
            warn(appContext.inAppLanguage().getString(R.string.script_unreadable))
            return
        }
        val id = newId()
        if (write(id, doc, System.currentTimeMillis()) == null) return
        if (read(id)?.paragraphs != doc.paragraphs || !legacyFile.delete()) {
            warn(appContext.inAppLanguage().getString(R.string.script_unreadable))
        }
    }

    /** Created in the UI language of the moment and saved like any script: it doesn't change with the language later. */
    private fun sample(): ScriptDocument {
        val res = appLanguageResources()
        return MarkdownImporter.parse(res.getString(R.string.sample_script), res.getString(R.string.sample_title))
            .copy(format = ScriptDocument.FORMAT_SAMPLE)
    }

    private fun appLanguageResources(): android.content.res.Resources =
        appContext.inAppLanguage().resources

    companion object {
        private const val KEY_WARNING_CODES = "warningCodes"

        /** The script's own speech language; absent = follow the default in Settings. */
        private const val KEY_SPEECH_LANG = "speechLang"

        /** Language whose rules made "words", and the language the script's letters point to. */
        private const val KEY_WORDS_LANG = "wordsLang"
        private const val KEY_DETECTED_LANG = "detectedLang"

        /** The sample of the single-script storage (script.json) had this title and is not carried over. Data, not UI text. */
        private const val LEGACY_SAMPLE_TITLE = "Пример"

        /** Before 0.4 typed and built-in scripts saved Russian names instead of format codes. */
        private fun formatCode(saved: String): String = when (saved) {
            "Текст" -> ScriptDocument.FORMAT_TEXT
            "встроенный" -> ScriptDocument.FORMAT_SAMPLE
            else -> saved
        }
    }
}
