package com.olerast.suflyor.script

import com.olerast.suflyor.doc.Paragraph
import com.olerast.suflyor.doc.ScriptDocument

/**
 * Language the reader speaks: picks the recognizer model and the rules for comparing heard and written words.
 * Hamgam speaks two: Persian ([WordNorm.FA], a streaming NeMo CTC model) and English ([EnglishNorm], a streaming
 * Zipformer with script words boosted as hotwords).
 *
 * Adding a language: write its [PackRules] (WordNorm.FA is the model to copy), add an entry here, and give it a model in
 * SherpaAsr.modelFor or as a custom model folder (see CustomModels).
 * @param label the language's name in that language.
 * @param rules word rules; null for English, which has its own ([EnglishNorm]).
 */
enum class SpeechLang(val code: String, val label: String, val rules: PackRules? = null) {
    FA("fa", "فارسی", WordNorm.FA),
    EN("en", "English");

    /** One word of script or recognizer text. English keeps inner apostrophes ("don't"). */
    val wordRegex: Regex
        get() = if (this == EN) EnglishNorm.WORD else rules!!.wordRegex

    /** Hesitations the recognizer prints that never appear in a script. */
    val fillers: Set<String>
        get() = if (this == EN) EnglishNorm.FILLERS else rules!!.fillers

    /** Fillers that are also real words («یعنی», «خب»): dropped from what was heard only if the script lacks them. */
    val softFillers: Set<String>
        get() = if (this == EN) emptySet() else rules!!.softFillers

    fun normalize(raw: String): String = if (this == EN) EnglishNorm.normalizeWord(raw) else rules!!.normalizeWord(raw)

    /** Normalized words of a text in this language: the recognizer's output on every update, or script text. */
    fun words(text: String): List<String> =
        if (this == EN) EnglishNorm.WORD.findAll(text).map { EnglishNorm.normalizeWord(it.value) }.filter { it.isNotEmpty() }.toList()
        else rules!!.words(text)

    /** Written in another alphabet: the model can't say it, so the tracker steps over it like over a number. */
    fun isForeign(raw: String): Boolean =
        if (this == EN) raw.any { it.isLetter() && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN }
        else rules!!.isForeign(raw)

    /** How much a matched script word proves the position (before the tracker's frequency adjustment). */
    fun weight(norm: String, foreign: Boolean): Float =
        if (this == EN) EnglishNorm.weight(norm, foreign) else rules!!.weight(norm, foreign)

    fun similarity(a: String, b: String): Float =
        if (this == EN) EnglishNorm.similarity(a, b) else rules!!.similarity(a, b)

    /** Groups word forms for the frequency weights: a word repeated in another form still proves little. */
    fun stem(w: String): String = if (this == EN) EnglishNorm.stem(w) else rules!!.stem(w)

    /**
     * The recognizer's unfinished last word may match the start of a longer script word. A complete function word may
     * not: "the" is not the start of "then", «که» not of «کتاب».
     */
    fun canBePrefix(partial: String): Boolean =
        if (this == EN) partial !in EnglishNorm.STOP else rules!!.canBePrefix(partial)

    /** How many recent words the tracker matches at once. */
    val tail: Int
        get() = rules?.tail ?: 8

    /** Units per spoken word, for word counts, reading time and timed speed. */
    val unitsPerWord: Float
        get() = rules?.unitsPerWord ?: 1f

    /** How many finished words of recognizer output the session keeps for the next match. */
    val history: Int
        get() = rules?.history ?: 16

    /** Recognized words (fillers already removed) made comparable with the script words in [vocab]. */
    @Suppress("UNUSED_PARAMETER")
    fun prepareHypothesis(
        hyp: List<String>,
        vocab: Set<String>,
        scriptHasDigits: Boolean,
        chains: Map<String, List<String>> = emptyMap(),
    ): List<String> =
        if (this == EN) EnglishNorm.prepareHypothesis(hyp, vocab, scriptHasDigits)
        else rules!!.prepareHypothesis(hyp, vocab, scriptHasDigits)

    /** Runs of skipped script words or extra heard words last until the next match (see ScriptTracker.align). */
    val strictGapRuns: Boolean
        get() = true

    companion object {
        fun fromCode(code: String?): SpeechLang? = entries.firstOrNull { it.code == code }

        /**
         * Majority alphabet of what the reader will say (body paragraphs outside [stage directions]): Persian/Arabic
         * letters pick Persian, Latin letters English. Ties and empty scripts count as Persian.
         */
        fun detect(doc: ScriptDocument): SpeechLang {
            var latin = 0
            var persian = 0
            for (p in doc.paragraphs) {
                if (p.kind != Paragraph.Kind.BODY) continue
                var note = false
                for (ch in p.text) {
                    when {
                        ch == '[' -> note = true
                        ch == ']' -> note = false
                        note || !ch.isLetter() -> Unit
                        else -> when (Character.UnicodeScript.of(ch.code)) {
                            Character.UnicodeScript.ARABIC -> persian++
                            Character.UnicodeScript.LATIN -> latin++
                            else -> Unit
                        }
                    }
                }
            }
            return if (latin > persian) EN else FA
        }
    }
}
