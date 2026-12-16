package com.olerast.suflyor

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EditorDraftTest {
    @get:Rule val dir = TemporaryFolder()

    @Test fun replacesDraftAndCleansUpFailedWrite() {
        val files = DraftFiles(dir.root)
        val draft = EditorDraft("عنوان", "متن")
        files.write("a", draft)
        val next = draft.copy(text = "بعدی")
        files.write("a", next)
        assertEquals(next, files.read("a"))
        dir.newFolder("draft-new")
        assertTrue(runCatching { files.write(null, draft) }.isFailure)
        assertFalse(dir.root.resolve("draft.tmp").exists())
    }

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
