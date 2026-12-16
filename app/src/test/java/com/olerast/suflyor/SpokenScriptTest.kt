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

    @Test fun directionsAndPunctuationDoNotEnablePlayback() {
        assertFalse(model("… [مکث] ؟").canStart)
        assertTrue(model("[مکث] سلام").canStart)
    }
}
