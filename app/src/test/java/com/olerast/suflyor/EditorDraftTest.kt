package com.olerast.suflyor

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EditorDraftTest {
    @get:Rule val dir = TemporaryFolder()

    @Test fun restoresLongDraftPerScriptAndClearsOnlyRequestedDraft() {
        val draft = EditorDraft("عنوان\n۲", "سلام\n".repeat(40000))
        val files = DraftFiles(dir.root)
        files.write(null, draft)
        files.write("abc", draft.copy(text = "other"))
        assertEquals(draft, DraftFiles(dir.root).read(null))
        files.write(null, null)
        assertNull(files.read(null))
        assertEquals("other", files.read("abc")?.text)
    }
}
