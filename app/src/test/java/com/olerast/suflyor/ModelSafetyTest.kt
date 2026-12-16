package com.olerast.suflyor

import com.olerast.suflyor.speech.CustomModels
import com.olerast.suflyor.speech.ObbModels
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory

class ModelSafetyTest {
    @Test fun missingOrEmptyDecoderCannotBeTreatedAsCtc() {
        val dir = createTempDirectory().toFile()
        try {
            listOf("tokens.txt", "encoder.onnx", "joiner.onnx").forEach { File(dir, it).writeText("test") }
            assertNull(CustomModels.inspect(dir))
            val decoder = File(dir, "decoder.onnx")
            decoder.createNewFile()
            assertNull(CustomModels.inspect(dir))
            decoder.writeText("test")
            assertEquals(CustomModels.Kind.TRANSDUCER, CustomModels.inspect(dir)?.kind)
        } finally { dir.deleteRecursively() }
    }

    @Test fun partialOrCorruptAttachmentKeepsVerifiedModel() {
        val root = createTempDirectory().toFile()
        try {
            val zip = File(root, "model.obb")
            val files = File("src/main/assets/asr-en").listFiles()!!.filter { it.name in ObbModels.expected }
            fun pack(entries: List<File>, corrupt: Boolean = false) {
                ZipOutputStream(zip.outputStream().buffered()).use { out ->
                    out.setLevel(0)
                    entries.forEach { file ->
                        out.putNextEntry(ZipEntry(file.name))
                        if (corrupt && file.name == "tokens.txt") out.write(ByteArray(file.length().toInt()))
                        else file.inputStream().use { it.copyTo(out) }
                        out.closeEntry()
                    }
                }
            }
            pack(files.filter { it.name == "tokens.txt" })
            assertNull(ObbModels.install(root, zip))
            pack(files)
            val model = checkNotNull(ObbModels.install(root, zip))
            val size = zip.length()
            val tokens = File(model, "tokens.txt").readText()
            pack(files, true)
            assertEquals(size, zip.length())
            assertEquals(model, ObbModels.install(root, zip))
            assertEquals(tokens, File(model, "tokens.txt").readText())
            File(model, "tokens.txt").writeText("corrupt")
            assertNull(ObbModels.install(root, zip))
        } finally { root.deleteRecursively() }
    }
}
