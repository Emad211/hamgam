package com.olerast.suflyor.speech

import android.content.Context
import java.io.File
import java.util.zip.ZipInputStream

/**
 * The Cafe Bazaar build ([com.olerast.suflyor.BuildConfig.EN_FROM_OBB]) gets the English model as the store's OBB
 * attachment: a zip in Android/obb/<package>/main.<versionCode>.<package>.obb. It is unpacked once into app storage,
 * where sherpa-onnx loads it like a speech pack.
 */
object ObbModels {
    private const val STAMP = ".from-obb"

    /** The unpacked English model folder, or null when the store attachment is missing. */
    @Synchronized
    fun english(context: Context): File? {
        val obb = context.obbDir?.listFiles { f -> f.isFile && f.name.startsWith("main.") && f.name.endsWith(".obb") }
            ?.maxByOrNull { it.lastModified() } ?: return null
        val dir = File(context.noBackupFilesDir, "asr-en")
        val stamp = File(dir, STAMP)
        val id = "${obb.name}:${obb.length()}"
        if (stamp.isFile && stamp.readText() == id) return dir
        val tmp = File(context.noBackupFilesDir, "asr-en.part")
        tmp.deleteRecursively()
        tmp.mkdirs()
        ZipInputStream(obb.inputStream().buffered()).use { zip ->
            generateSequence { zip.nextEntry }.filter { !it.isDirectory }.forEach { e ->
                val out = File(tmp, File(e.name).name)
                out.outputStream().use { zip.copyTo(it) }
            }
        }
        if (!File(tmp, "tokens.txt").isFile) {
            tmp.deleteRecursively()
            return null
        }
        File(tmp, STAMP).writeText(id)
        dir.deleteRecursively()
        if (!tmp.renameTo(dir)) return null
        return dir
    }
}
