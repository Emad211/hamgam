package com.olerast.suflyor

import com.olerast.suflyor.doc.Paragraph
import com.olerast.suflyor.doc.ScriptDocument
import com.olerast.suflyor.script.ScriptLayout
import com.olerast.suflyor.script.SpeechLang
import com.olerast.suflyor.track.ScriptTracker
import org.junit.Assert.assertEquals
import org.junit.Test

class PersianBoundaryTest {
    private val fa = SpeechLang.FA

    private fun tracker(text: String): ScriptTracker {
        val doc = ScriptDocument("t", "test", listOf(Paragraph(text)))
        return ScriptTracker(ScriptLayout.build(doc, phraseMode = false).tokens, fa)
    }

    @Test fun mixedDigitsAndEzafeSurvivePaste() {
        assertEquals(fa.words("خانه کوچک 1403"), fa.words("«خانۀ كُوچَك»؛ ۱٤0۳!"))
    }

    @Test fun notesAndPunctuationNeverBecomeSpeech() {
        val tracker = tracker("… [مکث کوتاه] ؟!")
        tracker.jumpToToken(0)
        assertEquals(2, tracker.nextTokenIndex())
        assertEquals(false, tracker.onHypothesis(fa.words("مکث کوتاه")).moved)
    }

    @Test fun repeatedPartialDoesNotSkipAnIdenticalSentenceAfterSeek() {
        val phrase = "درخت سبز شکوفه داد"
        val tracker = tracker("$phrase. [مکث] $phrase.")
        val heard = fa.words(phrase)
        tracker.onHypothesis(heard)
        tracker.onHypothesis(heard)
        assertEquals(4, tracker.position)
        tracker.jumpToToken(4)
        tracker.onHypothesis(heard)
        assertEquals(8, tracker.position)
    }

    @Test fun spokenEndAfterForeignNameAndPrice() {
        val tracker = tracker("دوربین Canon ۱۲٬۵۰۰ تومان می‌ارزد.")
        tracker.onHypothesis(fa.words("دوربین دوازده هزار و پانصد تومان می ارزد"))
        assertEquals(tracker.size, tracker.position)
    }

    @Test fun digitsAloneCannotJumpAndWrongCodeDoesNotFinish() {
        val t = tracker("شماره پیگیری ۱۲۳۴")
        t.onHypothesis(fa.words("1234"))
        assertEquals(0, t.position)
        t.onHypothesis(fa.words("شماره پیگیری 1235"))
        assertEquals(2, t.position)
        t.onHypothesis(fa.words("شماره پیگیری 1234"))
        assertEquals(3, t.position)
    }

    @Test fun distantDistinctPhraseStillFoundInLongScript() {
        val t = tracker("مسافران شهر بزرگ رسیدند. ".repeat(180) + "درخت سبز شکوفه داد امروز")
        t.onHypothesis(fa.words("درخت سبز شکوفه داد امروز"))
        assertEquals(t.size, t.position)
    }

    @Test fun spokenPersianNumbersAndDigitsAgreeInBothDirections() {
        for ((digits, spoken) in listOf("۱۴۰۳" to "هزار و چهارصد و سه", "۴۲" to "چهل و دو", "۰۷" to "صفر هفت")) {
            for ((script, heard) in listOf(digits to spoken, spoken to digits)) {
                val t = tracker("شماره پرونده $script")
                t.onHypothesis(fa.words("شماره پرونده $heard"))
                assertEquals("$script / $heard", t.size, t.position)
            }
        }
    }

    @Test fun mixedFillersAndSkippedWordsKeepLastAnchor() {
        val t = tracker("امروز دوربین Canon مدل جدید را بررسی می‌کنیم")
        t.onHypothesis(fa.words("اِ یعنی امروز um دوربين Canon بررسی ميكنيم"))
        assertEquals(t.size, t.position)
    }

    @Test fun gluedPrefixMatchesEvenWhenPrefixAlsoOccursSeparately() {
        val t = tracker("فردا می رویم خانه بعد برمیگردیم")
        t.onHypothesis(fa.words("فردا می رویم خانه بعد بر می گردیم"))
        assertEquals(t.size, t.position)
    }

    @Test fun englishWithPersianAsideStillFollows() {
        val doc = ScriptDocument("t", "test", listOf(Paragraph("Bright lanterns تهران guide sailors home")))
        val t = ScriptTracker(ScriptLayout.build(doc, false, lang = SpeechLang.EN).tokens, SpeechLang.EN)
        t.onHypothesis(SpeechLang.EN.words("um bright lanterns تهران guide sailors home"))
        assertEquals(t.size, t.position)
    }

    @Test fun finalNumericCodeCanFinish() {
        val tracker = tracker("شماره پیگیری ۱۲۳۴")
        tracker.onHypothesis(fa.words("شماره پیگیری 1234"))
        assertEquals(tracker.size, tracker.position)
    }
}
