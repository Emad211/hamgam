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
    private const val LIMIT = 100L * 1024 * 1024

    // SHA-256 values pinned in the build for packBazaarObb.
    internal val expected = mapOf(
        "bpe.vocab" to "28c02989b3cd8c2ffa974b1e33f97ec6cded170bda622ca627b7330b41c6c827",
        "decoder.onnx" to "7bf787f90b194b307e5a4ad6a34fadb4e748304c35f78a8d66358a05b13ee6ef",
        "encoder.int8.onnx" to "563fde436d16cf7607cf408cd6b30909819d03162652ef389c2450ced3f45ac1",
        "joiner.int8.onnx" to "d944208d660d67c8d72cd2acaeac971fa5ceb8c80e76c1968148846fedd6e297",
        "tokens.txt" to "49e3c2646595fd907228b3c6787069658f67b17377c60aeb8619c4551b2316fb",
    )

    private const val STAMP = ".from-obb"

    private fun valid(dir: File): Boolean = runCatching {
        if (dir.list()?.toSet()?.minus(STAMP) != expected.keys) return false
        val stamp = File(dir, STAMP)
        val metadata = expected.entries.joinToString("\n") { (name, hash) ->
            val file = File(dir, name)
            val length = file.length()
            check(file.isFile && length in 1..LIMIT)
            "$name:$length:${file.lastModified()}:$hash"
        }
        // Only our private extraction directory can supply the stamp. Older stamps need one full check.
        if (stamp.isFile && stamp.length() == metadata.length.toLong() && stamp.readText() == metadata) return true
        val verified = expected.all { (name, hash) ->
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            File(dir, name).inputStream().use { input ->
                val buf = ByteArray(65536)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) } == hash
        }
        if (verified) stamp.writeText(metadata)
        verified
    }.getOrDefault(false)

    /** The unpacked English model folder, or null when the store attachment is missing. */
    @Synchronized
    fun english(context: Context): File? {
        val obb = context.obbDir?.listFiles { f -> f.isFile && f.name.startsWith("main.") && f.name.endsWith(".obb") }
            ?.maxByOrNull { it.lastModified() }
        return install(context.noBackupFilesDir, obb)
    }

    internal fun install(root: File, obb: File?): File? {
        // Content pins identify the only acceptable model, regardless of attachment name or size.
        val dir = File(root, "asr-en")
        if (valid(dir)) return dir
        if (obb == null || obb.length() !in 1..LIMIT) return null
        val tmp = File(root, "asr-en.part")
        try {
            check(tmp.deleteRecursively() && tmp.mkdirs())
            val names = mutableSetOf<String>()
            var remaining = LIMIT
            ZipInputStream(obb.inputStream().buffered()).use { zip ->
                val buf = ByteArray(65536)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    check(entry.name in expected && names.add(entry.name))
                    File(tmp, entry.name).outputStream().use { out ->
                        while (true) {
                            val n = zip.read(buf)
                            if (n < 0) break
                            remaining -= n
                            check(remaining >= 0)
                            out.write(buf, 0, n)
                        }
                    }
                }
            }
            check(valid(tmp))
            val old = File(root, "asr-en.old")
            if (dir.exists()) check(old.deleteRecursively() && dir.renameTo(old))
            if (!tmp.renameTo(dir)) {
                old.renameTo(dir)
                return null
            }
            old.deleteRecursively()
        } catch (_: Exception) {
            return null
        } finally {
            tmp.deleteRecursively()
        }
        return dir
    }
}
