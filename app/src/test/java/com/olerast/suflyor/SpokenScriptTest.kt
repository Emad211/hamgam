package com.olerast.suflyor

import com.olerast.suflyor.doc.Paragraph
import com.olerast.suflyor.doc.ScriptDocument
import com.olerast.suflyor.script.ScriptLayout
import org.junit.Assert.*
import org.junit.Test

class SpokenScriptTest {
    private fun model(text: String) = ScriptLayout.build(
        ScriptDocument("t", "test", listOf(Paragraph(text))), phraseMode = false,
    )

    @Test fun jumpsToFirstSpokenWordAndSkipsSilentLines() {
        val script = model("یک دو [مکث] سه")
        val last = script.tokens.lastIndex
        val lines = intArrayOf(0, 0, 1, 2)
        fun jump(line: Int, forward: Boolean) =
            script.adjacentLineToken(line, forward) { lines[it] }
        assertEquals(last, jump(0, true))
        assertEquals(0, jump(2, false))
        assertNull(jump(0, false))
        assertNull(jump(2, true))
    }

    @Test fun directionsAndPunctuationDoNotEnablePlayback() {
        assertFalse(model("… [مکث] ؟").canStart)
        assertTrue(model("[مکث] سلام").canStart)
    }
}
