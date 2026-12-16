package com.olerast.suflyor

import com.olerast.suflyor.data.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory

class ScriptSafetyTest {
    @Test fun failedWritePreservesOriginal() {
        val dir = createTempDirectory().toFile()
        val file = File(dir, "script.json").apply { writeText("old") }
        try {
            assertThrows(IOException::class.java) {
                replaceScript(file) { it.write(1); throw IOException("full") }
            }
            assertEquals("old", file.readText())
            assertEquals(listOf(file), dir.listFiles()!!.toList())
            replaceScript(file) { it.write("new".toByteArray()) }
            assertEquals("new", file.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun backupListsAllMissingScriptsBeforeWriting() {
        val missing = mutableListOf<String>()
        val docs = completeBackup(listOf("a", "b", "c"), { it.takeIf { it == "b" } }, missing::addAll)
        assertNull(docs)
        assertEquals(listOf("a", "c"), missing)
    }

    @Test fun streamLimitIncludesExactBoundaryAndRejectsNextByte() {
        val input = "abcd".toByteArray()
        assertArrayEquals(input, readLimited(input.inputStream(), 4))
        assertThrows(com.olerast.suflyor.doc.ImportException::class.java) {
            readLimited(input.inputStream(), 3)
        }
    }

    @Test fun deliverySurvivesRotationExactlyOnce() {
        val results = PendingResults<String>()
        val seen = mutableListOf<String>()
        results.attach { seen.add("old") }
        results.detach()
        results.send("first")
        results.attach { seen.add(it) }
        results.send("second")
        results.detach()
        results.attach { seen.add(it) }
        assertEquals(listOf("first", "second"), seen)
    }
}
