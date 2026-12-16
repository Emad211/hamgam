package com.olerast.suflyor.script

import java.text.Normalizer
import java.util.Locale

/**
 * Word normalization and fuzzy comparison for the space-separated languages that come as speech packs: Portuguese,
 * Spanish, German, French, Italian, Dutch, Swedish, Korean and Hebrew. Their recognizers print cased text with
 * punctuation ("Foi-se, cortou o pescoço."), sometimes split a long word ("cadá ver"); scripts have accents,
 * apostrophes ("l'homme"), Hebrew vowel points and digits. One class, one instance per language: the word lists and a
 * few switches differ (the alphabet, Hebrew's one-letter prefixes, Korean syllables).
 */
class WordNorm private constructor(
    val code: String,
    val locale: Locale,
    stop: String,
    fillers: String,
    softFillers: String,
    numberWords: String,
    abbreviations: String,
    conjunctions: String,
    /** The language's alphabet: a word with letters of another one can't be said by the model (weight 0). */
    private val script: Character.UnicodeScript = Character.UnicodeScript.LATIN,
    private val charMap: Map<Char, Char> = emptyMap(),
    /** Letters that compare as another letter: Hebrew final forms ("ם" as "מ"). */
    private val foldMap: Map<Char, Char> = emptyMap(),
    /** One-letter prefixes written together with the next word (Hebrew "ו", "ה", "ב", "ל", "מ", "ש", "כ"). */
    private val prefixes: String = "",
    private val prefixStrings: List<String> = emptyList(),
    private val joinNegation: Boolean = false,
    private val customJoinMin: Int = 0,
    /** Each character is a syllable (Korean Hangul): two characters are already a full word. */
    private val syllabic: Boolean = false,
) : PackRules {
    override val wordRegex: Regex get() = WORD

    /** Written in the Latin alphabet: its function words decide between the Latin-script languages. */
    val isLatin: Boolean get() = script == Character.UnicodeScript.LATIN

    override fun canBePrefix(partial: String): Boolean = partial !in stop

    /** Two or three heard words are joined when they make a script word at least this long ([prepareHypothesis]). */
    private val joinMin = if (customJoinMin > 0) customJoinMin else if (syllabic) 2 else 5
    private fun set(words: String) = words.split(Regex("\\s+")).filter { it.isNotEmpty() }.toSet()

    /** Function words: they prove little about the position (weight 0.2) and may not stand for a longer word's start. */
    val stop: Set<String> = set(stop)

    /** Hesitations the recognizer prints that never appear in a script. */
    override val fillers: Set<String> = set(fillers)

    /** Fillers that are also real words: dropped from what was heard only when the script lacks them. */
    override val softFillers: Set<String> = set(softFillers)

    /** How the recognizer spells out numbers. Dropped from what was heard when the script writes numbers in digits. */
    val numberWords: Set<String> = set(numberWords)

    /** Lowercase, without the final period: "Sr." or "z.B." does not end a sentence. */
    private val abbreviations: Set<String> = set(abbreviations)

    /** Words a phrase may start with when a long line is broken (see PhraseBreaker). */
    override val conjunctions: Set<String> = set(conjunctions)

    /**
     * Lowercase, without punctuation, symbols or combining marks except the accents of the language, so that a script
     * word and the recognizer's word compare char by char: "Coração," -> "coração", "Straße" -> "straße".
     */
    override fun normalizeWord(raw: String): String {
        val lower = Normalizer.normalize(raw, Normalizer.Form.NFC).lowercase(locale)
        val sb = StringBuilder(lower.length)
        for (ch in lower) {
            if (ch == '\u0640' || ch.code in 0x064B..0x065F || ch == '\u0670' || ch.code in 0x06D6..0x06ED) continue
            val mapped = when (ch) {
                in '\u0660'..'\u0669' -> ('0'.code + (ch.code - 0x0660)).toChar()
                in '\u06F0'..'\u06F9' -> ('0'.code + (ch.code - 0x06F0)).toChar()
                else -> charMap[ch] ?: ch
            }
            if (mapped.isLetterOrDigit()) sb.append(mapped)
        }
        return sb.toString()
    }

    /** Normalized words of a text: apostrophes and hyphens split ("l'homme" -> l, homme; "Foi-se" -> foi, se). */
    override fun words(text: String): List<String> =
        WORD.findAll(text).map { normalizeWord(it.value) }.filter { it.isNotEmpty() }.toList()

    /** How much a matched word proves the position: function words prove little, long words a lot, numbers nothing. */
    override fun weight(norm: String, foreign: Boolean): Float = when {
        // Cyrillic in a Latin script: the model can't say it, so it is skipped like a number.
        foreign -> 0f
        norm.isEmpty() || norm[0].isDigit() -> 0f
        norm in stop -> 0.2f
        syllabic -> if (norm.length == 1) 0.3f else if (norm.length == 2) 0.7f else 1f
        norm.length <= 2 -> 0.3f
        norm.length == 3 -> 0.6f
        else -> 1f
    }

    /** Written in another alphabet (Latin in a Korean or Hebrew script, Cyrillic in any): the model can't say it. */
    override fun isForeign(raw: String): Boolean {
        var letters = false
        for (ch in raw) {
            if (!ch.isLetter()) continue
            letters = true
            if (Character.UnicodeScript.of(ch.code) == script) return false
        }
        return letters
    }

    /** Groups word forms for the frequency weights: the first five letters without accents ("cantamos", "cantava"). */
    override fun stem(word: String): String {
        if (syllabic) return if (word.length > 2) word.substring(0, 2) else word
        val w = fold(word)
        return if (w.length > 5) w.substring(0, 5) else w
    }

    /** Without accents, ß as ss: scripts are sometimes typed without them, and the recognizer may drop or add them. */
    fun fold(word: String): String {
        val decomposed = Normalizer.normalize(word, Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            if (ch == 'ß') sb.append("ss") else sb.append(foldMap[ch] ?: ch)
        }
        return sb.toString()
    }

    /**
     * Word forms share a stem and differ in their endings ("falamos"/"falaram", "gehen"/"gehst"), so a long common
     * start counts as a match. Words that differ only in accents match almost fully.
     */
    override fun similarity(a: String, b: String): Float {
        if (a == b) return 1f
        if (a.isEmpty() || b.isEmpty()) return 0f
        val fa = fold(a)
        val fb = fold(b)
        if (fa == fb) return 0.95f
        // "והבית" heard as "הבית": the same word with or without a one-letter prefix.
        if (prefixes.isNotEmpty() && kotlin.math.abs(fa.length - fb.length) == 1) {
            val (long, short) = if (fa.length > fb.length) fa to fb else fb to fa
            if (long[0] in prefixes && long.substring(1) == short && short.length >= 2) return 0.85f
        }
        if (prefixStrings.isNotEmpty() && fa.length != fb.length) {
            val (long, short) = if (fa.length > fb.length) fa to fb else fb to fa
            if (short.length >= 3) {
                for (pre in prefixStrings) {
                    if (long.length == short.length + pre.length && long.startsWith(pre) && long.substring(pre.length) == short) {
                        return 0.85f
                    }
                    // Also match when one word has "ال" and the other has a prefix like "وال" / "بال" / "بي"
                    if (short.startsWith("ال") && long.startsWith(pre) && long.substring(pre.length) == short.substring(2) && short.length >= 5) {
                        return 0.85f
                    }
                }
            }
        }
        if (joinNegation && fa.length != fb.length) {
            val (long, short) = if (fa.length > fb.length) fa to fb else fb to fa
            if (short.length >= 3 && long.endsWith('ش')) {
                val core = long.dropLast(1).let { if (it.startsWith('م')) it.drop(1) else it }
                if (core == short) return 0.82f
            }
        }
        val minLen = minOf(fa.length, fb.length)
        val maxLen = maxOf(fa.length, fb.length)
        if (maxLen <= 2) return 0f
        var p = 0
        while (p < minLen && fa[p] == fb[p]) p++
        if (p >= 5) return 0.92f
        if (minLen >= 4 && p >= 4 && p >= minLen - 2) return 0.88f
        if (minLen >= 4 && p >= 3 && p >= minLen - 1) return 0.8f
        // Verb endings of the Romance languages differ in two or three letters ("falamos"/"falaram").
        if (minLen >= 6 && p >= 4) return 0.82f
        return 1f - TextNorm.levenshtein(fa, fb).toFloat() / maxLen
    }

    /**
     * Makes recognized words comparable with the script:
     * - two or three heard words are joined when the joined form is a script word of five letters or more
     *   ("cadá ver" for "cadáver"; German compounds heard apart, "haus tür" for "haustür");
     * - spoken numbers are dropped when the script writes numbers in digits and does not use that word itself.
     */
    override fun prepareHypothesis(hyp: List<String>, vocab: Set<String>, scriptHasDigits: Boolean): List<String> {
        val out = ArrayList<String>(hyp.size)
        var i = 0
        outer@ while (i < hyp.size) {
            if (joinNegation && hyp[i] == "ما" && i + 1 < hyp.size) {
                val neg = "م" + hyp[i + 1]
                if (neg in vocab) {
                    out += neg
                    i += 2
                    continue@outer
                }
            }
            if (hyp[i] !in vocab || hyp[i] == "می" || hyp[i] == "نمی" || hyp[i] == "بر") {
                for (k in minOf(3, hyp.size - i) downTo 2) {
                    val joined = hyp.subList(i, i + k).joinToString("")
                    if (joined.length >= joinMin && joined in vocab) {
                        out += joined
                        i += k
                        continue@outer
                    }
                }
            }
            val h = hyp[i++]
            if (scriptHasDigits && (h.firstOrNull()?.isDigit() == true || (h in numberWords && h !in vocab))) continue
            out += h
        }
        return out
    }

    /** "Sr.", "Dra.", "z.B.", "M." (an initial): the period does not end a sentence. */
    override fun isAbbreviation(word: String): Boolean {
        val core = word.trimStart { !it.isLetterOrDigit() }.trimEnd { !it.isLetterOrDigit() }.lowercase(locale)
        // An initial ("M.") exists only in alphabets with capitals; a Korean syllable before a period ends a sentence.
        if (script == Character.UnicodeScript.LATIN && core.length == 1 && core[0].isLetter() && core !in stop) return true
        return core in abbreviations || core.replace(".", "") in abbreviations
    }

    /** How many of [words] (normalized) are this language's function words: picks the language of a Latin script. */
    fun stopHits(words: List<String>): Int = words.count { it in stop }

    companion object {
        /** A word is letters, digits and combining marks; apostrophes and hyphens split. */
        val WORD = Regex("[\\p{L}\\p{N}\\p{M}]+")

        /**
         * Persian (Shenava streaming CTC model, bundled). The model prints spoken colloquial Persian with spaces where
         * scripts use a half-space (ZWNJ): "هیچ وقت", "می خوام", "آن ها". ZWNJ is not a letter, so WORD already splits
         * script words on it ("می‌خوام" -> می, خوام) and both sides line up. A script typed without the half-space
         * ("میخوام") is matched by joining the heard parts (customJoinMin 4).
         * Arabic letter forms and homophones fold together: the model picks one spelling of ص/س/ث, ز/ذ/ض/ظ, ت/ط, ه/ح, ق/غ.
         */
        val FA = WordNorm(
            code = "fa",
            locale = Locale.forLanguageTag("fa"),
            stop = """
                و در به از که را رو این ان اون با برای واسه تا یک یه هم من تو او ما شما اونا انها ایشان
                است هست بود شد میشه نیست ها های ای اینه اونه یا اما ولی اگر اگه چون پس چه چی کی کجا چرا همه هر
                بر هیچ دیگه خیلی باید شاید الان حالا فقط هنوز بعد قبل روی توی زیر پیش بین مثل خود خودم خودت
                می نمی ب ن نه اره بله
            """,
            fillers = "اه ام امم اوم هوم اممم ااا ععع",
            softFillers = "ا یعنی خب خوب حالا اصلا دیگه مثلا ببین ببینید واقعا راستش کلا",
            numberWords = """
                صفر یک یه دو سه چهار چار پنج شش شیش هفت هشت نه ده یازده دوازده سیزده چهارده پانزده پونزده شانزده
                شونزده هفده هجده هیجده نوزده بیست سی چهل پنجاه شصت هفتاد هشتاد نود صد دویست سیصد چهارصد پانصد پونصد
                ششصد هفتصد هشتصد نهصد هزار میلیون میلیارد درصد ممیز
            """,
            abbreviations = "",
            conjunctions = "و ولی اما که چون اگر اگه تا وقتی پس بنابراین یا بلکه درحالیکه چونکه بعدش",
            script = Character.UnicodeScript.ARABIC,
            charMap = mapOf(
                'ي' to 'ی', 'ى' to 'ی', 'ئ' to 'ی', 'ك' to 'ک', 'ة' to 'ه', 'ۀ' to 'ه', 'ؤ' to 'و',
                'أ' to 'ا', 'إ' to 'ا', 'ٱ' to 'ا', 'آ' to 'ا',
            ),
            foldMap = mapOf(
                'ص' to 'س', 'ث' to 'س', 'ذ' to 'ز', 'ض' to 'ز', 'ظ' to 'ز', 'ط' to 'ت', 'ح' to 'ه', 'غ' to 'ق', 'ء' to 'ا',
            ),
            prefixStrings = listOf("نمی", "می", "ب", "ن", "و"),
            customJoinMin = 4,
        )
    }
}
