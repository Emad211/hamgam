package com.olerast.suflyor.speech

import android.content.Context
import com.olerast.suflyor.script.SpeechLang
import org.json.JSONObject
import java.io.File

/**
 * Bring your own recognizer: any sherpa-onnx streaming model replaces the bundled one for a language when its files are
 * in Android/data/<package>/files/models/<code>/ (code: fa or en), e.g. with
 *   adb push my-model/. /sdcard/Android/data/<package>/files/models/fa/
 * The folder needs tokens.txt and either
 * - encoder*.onnx, decoder*.onnx, joiner*.onnx: a transducer (Zipformer, NeMo...); a bpe.vocab next to them enables
 *   script-word boosting;
 * - one other *.onnx: a CTC model, NeMo by default.
 * An optional model.json says what it is: {"label": "My model", "type": "zipformer2_ctc" | "nemo_ctc" | "zipformer2" | ...}.
 * Delete the folder to go back to the bundled model.
 */
object CustomModels {
    enum class Kind { TRANSDUCER, NEMO_CTC, ZIPFORMER2_CTC }

    class Found(val dir: File, val kind: Kind, val label: String, val modelType: String, val model: File?)

    fun root(context: Context): File? = context.getExternalFilesDir(null)?.let { File(it, "models") }

    fun find(context: Context, lang: SpeechLang): Found? {
        val dir = File(root(context) ?: return null, lang.code)
        return inspect(dir)
    }

    internal fun inspect(dir: File): Found? {
        if (!File(dir, "tokens.txt").let { it.isFile && it.length() > 0 }) return null
        val onnx = dir.listFiles { f -> f.isFile && f.name.endsWith(".onnx") }.orEmpty().sortedBy { it.name }
        if (onnx.isEmpty()) return null
        val meta = File(dir, "model.json").takeIf { it.isFile }?.let {
            runCatching { JSONObject(it.readText()) }.getOrNull() ?: return null
        }
        if (onnx.any { it.length() == 0L }) return null
        val type = meta?.optString("type").orEmpty()
        val label = "custom: " + (meta?.optString("label").orEmpty().ifEmpty { dir.absolutePath })
        val parts = listOf("encoder", "decoder", "joiner")
        val ctc = type == "nemo_ctc" || type == "zipformer2_ctc"
        val transducer = parts.any { stem -> onnx.any { it.name.startsWith(stem) } }
        return if (transducer) {
            if (ctc || parts.any { stem -> onnx.none { it.name.startsWith(stem) } }) return null
            Found(dir, Kind.TRANSDUCER, label, type.ifEmpty { "zipformer2" }, null)
        } else {
            if (type.isNotEmpty() && !ctc) return null
            val model = onnx.firstOrNull { "int8" in it.name } ?: onnx.first()
            Found(dir, if (type == "zipformer2_ctc") Kind.ZIPFORMER2_CTC else Kind.NEMO_CTC, label, type, model)
        }
    }
}
