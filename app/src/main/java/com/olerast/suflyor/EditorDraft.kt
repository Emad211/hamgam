package com.olerast.suflyor

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

internal data class EditorDraft(val title: String, val text: String)

/** Accessed on the script repository's serial queue. */
internal class DraftFiles(private val dir: File) {
    private fun file(id: String?) = File(dir, if (id == null) "draft-new" else "draft-id-$id")

    fun read(id: String?): EditorDraft? {
        val file = file(id)
        if (!file.exists()) return null
        val data = file.readText()
        val start = data.indexOf('\n') + 1
        val length = data.take(start - 1).toInt()
        return EditorDraft(data.substring(start, start + length), data.substring(start + length))
    }

    fun write(id: String?, draft: EditorDraft?) {
        val target = file(id)
        if (draft == null) {
            Files.deleteIfExists(target.toPath())
            return
        }
        val tmp = File(dir, "draft.tmp")
        try {
            tmp.bufferedWriter().use {
                it.write("${draft.title.length}\n")
                it.write(draft.title)
                it.write(draft.text)
            }
            Files.move(tmp.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
    }
}
