package com.olerast.suflyor.data

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** Android rename on the same filesystem replaces the original atomically, or fails with it intact. */
internal fun replaceScript(file: File, write: (FileOutputStream) -> Unit) {
    val pending = File.createTempFile("script-", ".tmp", file.parentFile)
    try {
        FileOutputStream(pending).use {
            write(it)
            it.fd.sync()
        }
        Files.move(pending.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
        pending.delete()
    }
}

internal fun <T : Any> completeBackup(
    ids: List<String>, read: (String) -> T?, missing: (List<String>) -> Unit,
): List<T>? {
    val failed = mutableListOf<String>()
    val docs = ids.mapNotNull { id -> read(id) ?: run { failed.add(id); null } }
    if (failed.isEmpty()) return docs
    missing(failed)
    return null
}

/** Main thread only. Keep completed work across the gap between two Activity instances. */
internal class PendingResults<T> {
    private val pending = ArrayDeque<T>()
    private var receive: ((T) -> Unit)? = null

    fun send(result: T) {
        receive?.invoke(result) ?: pending.addLast(result)
    }

    fun attach(handler: (T) -> Unit) {
        receive = handler
        while (pending.isNotEmpty()) handler(pending.removeFirst())
    }

    fun detach() { receive = null }
}
