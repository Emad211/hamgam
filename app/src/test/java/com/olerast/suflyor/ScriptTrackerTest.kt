package com.olerast.suflyor

import com.olerast.suflyor.doc.Paragraph
import com.olerast.suflyor.doc.ScriptDocument
import com.olerast.suflyor.script.ScriptLayout
import com.olerast.suflyor.script.ScriptModel
import com.olerast.suflyor.script.SpeechLang
import com.olerast.suflyor.track.ScriptTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptTrackerTest {
    private val fa = SpeechLang.FA

    private val model = ScriptLayout.build(
        ScriptDocument("t", "test", TrackerSimulation.FA_SCRIPT.map { Paragraph(it) }),
        phraseMode = true,
        lang = fa,
    )
    private val words = model.tokens.filter { it.spoken }.map { it.norm }

    private fun said(m: ScriptModel = model): List<String> =
        m.tokens.filter { it.spoken }.map { TrackerSimulation.faAsrForm(m.displayText.substring(it.start, it.end)) }

    /** Simulates a streaming recognizer: the hypothesis grows word by word, the tracker sees the last words. */
    private fun read(tracker: ScriptTracker, saidWords: List<String>, history: MutableList<String>): List<Int> {
        val positions = mutableListOf<Int>()
        for (w in saidWords) {
            history += fa.words(w)
            tracker.onHypothesis(history.takeLast(16))
            positions += tracker.position
        }
        return positions
    }

    private fun read(tracker: ScriptTracker, asrText: String, history: MutableList<String>) =
        read(tracker, asrText.split(" "), history)

    private fun tracker(m: ScriptModel = model) = ScriptTracker(m.tokens, fa)

    @Test fun longScriptFindsFarMatchEndingInRepeatedParagraph() {
        val repeated = Paragraph("آفتاب درخشان")
        val filler = List(540) { Paragraph("باران") }
        val paragraphs = listOf(repeated) + filler + Paragraph("پرندگان مهاجر آسمان پاییزی") + repeated
        val script = ScriptLayout.build(ScriptDocument("long", "test", paragraphs), phraseMode = true, lang = fa)
        val t = tracker(script)
        val words = script.tokens.filter { it.spoken }.map { it.norm }
        t.onHypothesis(words.takeLast(6))
        assertEquals(words.size, t.position)
    }

    @Test fun longScriptRejectsTwoWeakWords() {
        val paragraphs = listOf(Paragraph("در این")) + List(540) { Paragraph("باران") } + Paragraph("در این")
        val script = ScriptLayout.build(ScriptDocument("weak", "test", paragraphs), phraseMode = true, lang = fa)
        val t = tracker(script)
        t.onHypothesis(listOf("در", "این"))
        assertEquals(0, t.position)
    }

    private fun idx(word: String, from: Int = 0): Int {
        val i = words.subList(from, words.size).indexOf(word)
        require(i >= 0) { "no $word" }
        return from + i
    }

    @Test
    fun followsExactReading() {
        val t = tracker()
        read(t, said(), mutableListOf())
        assertEquals(words.size, t.position)
    }

    @Test
    fun toleratesWrongEndingsDroppedWordsAndFillers() {
        val t = tracker()
        val fillers = listOf("اِم", "یعنی", "خب")
        var fillerIdx = 0
        val noisy = mutableListOf<String>()
        said().forEachIndexed { i, w ->
            when {
                i % 7 == 3 -> Unit // dropped by the recognizer
                i % 5 == 1 && w.length > 4 && ' ' !in w -> noisy += TrackerSimulation.faWrongForm(w)
                else -> noisy += w
            }
            if (i % 9 == 4) noisy += fillers[fillerIdx++ % fillers.size]
        }
        read(t, noisy, mutableListOf())
        assertTrue("position ${t.position} of ${words.size}", t.position >= words.size - 2)
    }

    @Test
    fun staysPutOnSilenceAndOffScriptTalk() {
        val t = tracker()
        val history = mutableListOf<String>()
        read(t, said().take(10), history)
        val before = t.position
        val trail = read(t, "ببخشید یه لحظه صبر کنید گوشیم داره زنگ می خوره", history)
        assertTrue("moved: $trail", trail.all { it == before })
        t.onHypothesis(history.takeLast(16)) // same hypothesis again = silence
        assertEquals(before, t.position)
    }

    @Test
    fun noJumpsOnScatteredCommonScriptWords() {
        // Frequent words of this script, said out of order, must not send the reader anywhere.
        val t = tracker()
        val history = mutableListOf<String>()
        read(t, said().take(20), history)
        val before = t.position
        val trail = read(t, "مدل و دوربین اگه شما مدل ولی اون هم مدل نه دوربین", history)
        assertTrue("jumped: $trail", trail.all { it == before })
    }

    @Test
    fun retakeOfTheLineJustRead() {
        val t = tracker()
        val history = mutableListOf<String>()
        val lineStart = idx("چطور")
        val lineEnd = idx("ندید") + 1
        read(t, said().take(lineEnd), history)
        assertEquals(lineEnd, t.position)
        read(t, said().subList(lineStart, lineStart + 4), history)
        assertEquals(lineStart + 4, t.position)
    }

    @Test
    fun retakeOfShortLineStartingWithFunctionWords() {
        val t = tracker()
        val history = mutableListOf<String>()
        val lineStart = idx("ورزش") - 1 // "اگه ورزش و حرکته، سرعت و ردیابی قوی لازم دارید."
        assertTrue(model.tokens.filter { it.spoken }[lineStart].anchor)
        val sentenceEnd = idx("دارید") + 1
        read(t, said().take(sentenceEnd), history)
        read(t, said().subList(lineStart, lineStart + 5), history)
        assertEquals(lineStart + 5, t.position)
    }

    @Test
    fun retakeFarBack() {
        val t = tracker()
        val history = mutableListOf<String>()
        read(t, said().take(idx("نداره") + 1), history)
        val restart = idx("قانون")
        val trail = read(t, said().subList(restart, restart + 5), history)
        assertEquals(restart + 5, t.position)
        // On the way it never lands anywhere else.
        assertTrue("trail $trail", trail.all { it >= restart || it == trail.first() })
    }

    @Test
    fun skipsABlockFarAhead() {
        val t = tracker()
        val history = mutableListOf<String>()
        read(t, said().take(12), history)
        val before = t.position
        val target = idx("سوم") - 1 // "مدل سوم گرون‌ترین گزینه‌ست"
        val trail = read(t, said().subList(target, target + 6), history)
        assertEquals(target + 6, t.position)
        assertTrue("wandered: $trail", trail.all { it == before || it >= target })
    }

    @Test
    fun returnsToPreviousLineAfterTwoWords() {
        // Reading "اول مشخص کنید دقیقاً…", the reader goes back to the line above: "قانون اصلی خیلی ساده‌ست:".
        val t = tracker()
        val history = mutableListOf<String>()
        read(t, said().take(idx("دقیقا")), history)
        val lineStart = idx("قانون")
        read(t, said().subList(lineStart, lineStart + 2), history)
        assertEquals(lineStart + 2, t.position)
    }

    @Test
    fun oneWordAndTheStartOfTheNextAreEnoughNearby() {
        val t = tracker()
        val history = mutableListOf<String>()
        read(t, said().take(idx("دقیقا")), history)
        val lineStart = idx("قانون")
        history += words[lineStart]
        t.onHypothesis(history.takeLast(16))
        t.onHypothesis((history + words[lineStart + 1].take(3)).takeLast(16))
        assertEquals(lineStart + 2, t.position)
    }

    @Test
    fun skipsToNextLineAfterTwoWords() {
        // "و | زمان پرواز مهم‌تره. اگه ورزش…" — the reader drops the rest of the line and starts the next sentence: "اگه ورزش".
        val t = tracker()
        val history = mutableListOf<String>()
        read(t, said().take(idx("زمان")), history)
        val next = idx("ورزش") - 1
        assertTrue(model.tokens.filter { it.spoken }[next].anchor)
        read(t, said().subList(next, next + 2), history)
        assertEquals(next + 2, t.position)
    }

    @Test
    fun skipsAPhraseNearby() {
        val t = tracker()
        val history = mutableListOf<String>()
        read(t, said().take(12), history)
        val target = idx("منظره")
        read(t, said().subList(target, target + 5), history)
        assertEquals(target + 5, t.position)
    }

    @Test
    fun randomSessionsStayOnTrack() {
        // 200 sessions of 6 segments each: keep reading, skip ahead, go back, or talk off script; after every
        // 8-word segment the tracker must be where the reader is.
        val rnd = java.util.Random(42)
        var off = 0
        var checks = 0
        val len = 8
        val spokenSaid = said()
        repeat(200) {
            val t = tracker()
            val history = mutableListOf<String>()
            var truePos = 0
            repeat(6) {
                val r = rnd.nextInt(100)
                when {
                    r < 55 -> Unit
                    r < 72 -> truePos += 5 + rnd.nextInt(36)
                    r < 90 -> truePos -= 3 + rnd.nextInt(28)
                    else -> read(t, TrackerSimulation.FA_OFF_TALK, history)
                }
                truePos = truePos.coerceIn(0, words.size - len)
                // Recognizer noise: 12% lost, 15% wrong Persian suffix on words longer than 4 chars.
                val heard = spokenSaid.subList(truePos, truePos + len).mapNotNull { w ->
                    val x = rnd.nextInt(100)
                    when {
                        x < 12 -> null
                        x < 27 && w.length > 4 && ' ' !in w -> TrackerSimulation.faWrongForm(w)
                        else -> w
                    }
                }
                read(t, heard, history)
                truePos += len
                checks++
                if (kotlin.math.abs(t.position - truePos) > 1) off++
            }
        }
        println("FA random sessions: off track after $off of $checks segments")
        assertTrue("off track after $off of $checks segments", off <= checks * 3 / 100)
    }

    @Test
    fun wordsNeededToFindANeighbouringLine() {
        // Reader is mid-line and starts a line up to two lines above or below. Count words until the tracker is there.
        val anchors = model.tokens.filter { it.spoken }.map { it.anchor }
        val lineStarts = anchors.indices.filter { anchors[it] }
        val rnd = java.util.Random(7)
        val needed = mutableListOf<Int>()
        repeat(300) {
            val t = tracker()
            val history = mutableListOf<String>()
            val from = 6 + rnd.nextInt(words.size - 20)
            read(t, words.take(from), history)
            val here = lineStarts.indexOfLast { it <= from }
            val targetLine = (here + listOf(-2, -1, 1, 2)[rnd.nextInt(4)]).coerceIn(0, lineStarts.size - 1)
            val target = lineStarts[targetLine]
            if (kotlin.math.abs(target - from) <= 3 || target + 6 > words.size) return@repeat
            var n = 0
            for (k in 0 until 6) {
                history += words[target + k]
                t.onHypothesis(history.takeLast(16))
                n = k + 1
                if (t.position == target + k + 1) break
            }
            needed += if (t.position == target + n) n else 99
        }
        val avg = needed.filter { it < 99 }.average()
        val lost = needed.count { it == 99 }
        println("FA neighbouring line: %.2f words on average, not found within 6 words: %d of %d".format(avg, lost, needed.size))
        assertTrue("average $avg", avg <= 2.6)
        assertTrue("lost $lost", lost <= needed.size / 20)
    }

    @Test
    fun partiallySpokenLastWordMovesEarly() {
        val t = tracker()
        val history = mutableListOf<String>()
        val i = idx("مسافرتی")
        read(t, said().take(i), history)
        assertEquals(i, t.position)
        t.onHypothesis((history + words[i].take(3)).takeLast(16))
        assertEquals(i + 1, t.position)
        history += words[i]
        t.onHypothesis(history.takeLast(16))
        assertEquals(i + 1, t.position)
    }

    @Test
    fun stageDirectionsAreNotExpected() {
        assertTrue(model.tokens.any { !it.spoken && it.norm == "نشون" })
        assertTrue("نشون" !in words)
    }

    @Test
    fun persianNormalizationWeightsAndSimilarity() {
        assertEquals("کتاب", fa.normalize("كِتاب"))
        assertEquals("یادگیری", fa.normalize("يادگيري"))
        assertEquals("درباره", fa.normalize("دربارۀ"))
        assertEquals("ابی", fa.normalize("آبی"))
        assertEquals("1234", fa.normalize("۱۲۳۴"))
        assertEquals(listOf("می", "خوام", "هیچ", "وقت", "کتاب", "ها"), fa.words("می‌خوام هیچ‌وقت کتاب‌ها"))

        for (w in listOf("و", "در", "می", "آن", "آنها", "آره", "این", "که")) {
            assertEquals(w, 0.2f, fa.weight(fa.normalize(w), fa.isForeign(w)))
        }
        assertTrue(fa.isForeign("Instagram"))
        assertEquals(0f, fa.weight(fa.normalize("Instagram"), fa.isForeign("Instagram")))
        assertEquals(0f, fa.weight(fa.normalize("۱۴۰۵"), false))

        for ((a, b) in listOf(
            "صدا" to "سدا", "تلفن" to "طلفن", "قانون" to "غانون", "ضبط" to "ذبت", "حرف" to "هرف",
            "دوربین" to "دوربینها", "ساختم" to "ساخت", "میخوام" to "خوام", "گرفتیم" to "گرفتم",
        )) {
            assertTrue("$a/$b", fa.similarity(a, b) >= ScriptTracker.MATCH_SIM)
        }
        for ((a, b) in listOf("دوربین" to "پهپاد", "پرواز" to "باتری")) {
            assertTrue("$a/$b", fa.similarity(a, b) < ScriptTracker.MATCH_SIM)
        }
    }

    @Test
    fun unmatchedBracketDoesNotHideLaterNotes() {
        val m = ScriptLayout.build(
            ScriptDocument(
                "t", "test",
                listOf(
                    Paragraph("قیمت [بدون ارسال [مکث] و تمام."),
                    Paragraph("کروشه رو [ اینجا باز می‌کنم و تو پاراگراف بعدی می‌بندم."),
                    Paragraph("آخر ] پاراگراف. بعد [نشون دادن محصول] ادامه می‌دیم."),
                ),
            ),
            phraseMode = false,
            lang = fa,
        )
        val spoken = m.tokens.filter { it.spoken }.map { it.norm }
        assertTrue("بدون" in spoken && "ارسال" in spoken)
        assertTrue("مکث" !in spoken)
        assertTrue("اینجا" in spoken && "اخر" in spoken)
        assertTrue("نشون" !in spoken && "محصول" !in spoken)
        assertTrue("ادامه" in spoken)
    }

    @Test
    fun numbersDoNotStallFollowing() {
        val doc = ScriptDocument(
            "t", "test",
            listOf(Paragraph("بودجه پروژه ۱۲ ۳۴۵ ۶۷۸ تومان شد و تاریخ تحویل رفت سال ۱۴۰۵ بدون جریمه.")),
        )
        val m = ScriptLayout.build(doc, phraseMode = false, lang = fa)
        val t = tracker(m)
        val spoken = m.tokens.filter { it.spoken }.map { it.norm }
        // The recognizer spells numbers out; the tracker must keep following across them.
        read(
            t,
            "بودجه پروژه دوازده میلیون و سیصد و چهل و پنج هزار و ششصد و هفتاد و هشت تومان شد و تاریخ تحویل رفت سال هزار و چهارصد و پنج بدون جریمه",
            mutableListOf(),
        )
        assertEquals(spoken.size, t.position)
    }

    @Test
    fun longScriptStaysFast() {
        val para = TrackerSimulation.FA_SCRIPT.map { Paragraph(it) }
        val big = ScriptLayout.build(ScriptDocument("t", "test", List(40) { para }.flatten()), phraseMode = true, lang = fa)
        val t = tracker(big)
        val history = mutableListOf<String>()
        val started = System.nanoTime()
        read(t, said(big).take(300), history)
        val msPerUpdate = (System.nanoTime() - started) / 1e6 / 300
        assertEquals(300, t.position)
        assertTrue("%.1f ms per update".format(msPerUpdate), msPerUpdate < 25.0)
    }

    @Test
    fun zwnjAndGluedWordsMatchSpaceSeparatedAsr() {
        val m = ScriptLayout.build(
            ScriptDocument("t", "test", listOf(Paragraph("امروز می‌خوام هیچ‌وقت کتاب‌ها رو جا نذارم و لرزشگیر دوربین رنگ‌ها رو عالی درمیاره."))),
            phraseMode = false,
            lang = fa,
        )
        val t = tracker(m)
        read(
            t,
            "امروز می خوام هیچ وقت کتاب ها رو جا نذارم و لرزش گیر دوربین رنگ ها رو عالی در میاره",
            mutableListOf(),
        )
        assertEquals(m.spokenTokens, t.position)
    }

    @Test
    fun homophonesAndArabicFormsFollow() {
        val m = ScriptLayout.build(
            ScriptDocument("t", "test", listOf(Paragraph("صدای ضبط شده روی تلفن همراه با قانون جدید و حرف حساب بهتر می‌شه."))),
            phraseMode = false,
            lang = fa,
        )
        val t = tracker(m)
        read(
            t,
            "سدای ذبت شده روی طلفن همراح با غانون جدید و هرف هساب بهتر می شه",
            mutableListOf(),
        )
        assertEquals(m.spokenTokens, t.position)
    }
}
