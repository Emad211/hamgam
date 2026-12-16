package com.olerast.suflyor.speech

import android.content.Context
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineNeMoCtcModelConfig
import com.k2fsa.sherpa.onnx.OnlineZipformer2CtcModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.olerast.suflyor.App
import com.olerast.suflyor.inAppLanguage
import com.olerast.suflyor.script.SpeechLang
import java.util.Locale

/**
 * Offline streaming recognizer (sherpa-onnx, int8 models in assets). Persian: Shenava Koochik v1.0, a 114M streaming
 * FastConformer CTC (~126 MB). English: icefall's LibriSpeech Zipformer of 2023-06-26 (~73 MB), which prints UPPER CASE.
 * A custom model folder on the phone overrides the bundled one ([CustomModels]).
 * With "hotwords" on, words of the script are boosted through modified beam search (only for models with a BPE vocabulary).
 */
class SherpaAsr private constructor(
    private val recognizer: OnlineRecognizer,
    /** The config can encode hotwords: modified beam search over BPE units with the model's vocabulary loaded. */
    private val hotwordsEnabled: Boolean,
    override val lang: SpeechLang,
    override val description: String,
    override val hotwordsSetting: Boolean,
) : AsrEngine {
    private var stream: OnlineStream = recognizer.createStream()
    private var hotwords = ""
    private var hotwordsChanged = false
    private var lastText = ""
    private var released = false

    /** Set by [reset] on any thread, applied by the next [accept] on the capture thread. */
    @Volatile
    private var resetPending = false

    @Synchronized
    override fun accept(samples: FloatArray, sampleRate: Int): AsrUpdate? {
        // The engine may be swapped for another language while the audio thread still holds this one.
        if (released) return null
        if (hotwordsChanged) {
            resetPending = false
            recreateStream()
        } else if (resetPending) {
            resetPending = false
            recognizer.reset(stream)
            lastText = ""
        }
        stream.acceptWaveform(samples, sampleRate)
        while (recognizer.isReady(stream)) recognizer.decode(stream)
        val rawText = recognizer.getResult(stream).text.trim()
        val text = rawText
        if (recognizer.isEndpoint(stream)) {
            recognizer.reset(stream)
            lastText = ""
            return if (text.isNotEmpty()) AsrUpdate(text, isFinal = true) else null
        }
        if (text == lastText) return null
        lastText = text
        return if (text.isNotEmpty()) AsrUpdate(text, isFinal = false) else null
    }

    @Synchronized
    override fun setBiasWords(words: List<String>) {
        if (!hotwordsEnabled || released) return
        hotwords = hotwordList(lang, words)
        hotwordsChanged = true
    }

    private fun recreateStream() {
        stream.release()
        // Only a config that can encode hotwords gets them, and never an empty list (a script with no word the
        // model's vocabulary can spell): the plain stream is the one sherpa-onnx is tested with.
        stream = if (hotwordsEnabled && hotwords.isNotEmpty()) recognizer.createStream(hotwords) else recognizer.createStream()
        hotwordsChanged = false
        lastText = ""
    }

    /**
     * Doesn't wait for a chunk being decoded: a remote key or a tap on a word would otherwise wait on the main thread
     * for up to a chunk (1.28 s with a speech pack). The audio fed before the reset is dropped by the next [accept];
     * a result decoded meanwhile is dropped by the session's epoch check.
     */
    override fun reset() {
        resetPending = true
    }

    @Synchronized
    override fun release() {
        if (released) return
        released = true
        stream.release()
        recognizer.release()
    }

    companion object {
        /** @param hasBpeVocab the model ships a bpe.vocab, so script words can be encoded as hotwords. */
        private class Model(val dir: String, val label: String, val hasBpeVocab: Boolean = true, val nemoCtc: Boolean = false)

        private fun modelFor(lang: SpeechLang) = when (lang) {
            SpeechLang.EN -> Model("asr-en", "Zipformer en LibriSpeech 2023-06-26 int8")
            SpeechLang.FA -> Model("asr-fa", "Shenava Koochik v1.0 streaming CTC int8", hasBpeVocab = false, nemoCtc = true)
        }

        /**
         * Loads the model of [lang] from assets (a second or two; call it off the main thread).
         * @param hotwords boost script words ([setBiasWords]); the app setting unless a caller (the benchmark) overrides it.
         */
        fun create(context: Context, lang: SpeechLang = SpeechLang.FA, hotwords: Boolean = App.instance.settings.useHotwords): SherpaAsr {
            // A model the user dropped into the custom folder wins over the bundled one.
            val customDir = CustomModels.root(context)?.resolve(lang.code)
            if (customDir?.isDirectory == true) {
                try {
                    val found = checkNotNull(CustomModels.inspect(customDir))
                    return createCustom(found, lang, hotwords)
                } catch (e: Exception) {
                    com.olerast.suflyor.diag.DiagLog.e("Custom model rejected", e)
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        android.widget.Toast.makeText(context.inAppLanguage(),
                            com.olerast.suflyor.R.string.custom_model_fallback, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
            if (lang == SpeechLang.EN && com.olerast.suflyor.BuildConfig.EN_FROM_OBB) {
                val dir = ObbModels.english(context) ?: throw SpeechPackMissing(lang)
                return createFromFiles(dir, lang, "Zipformer en LibriSpeech 2023-06-26 int8 (store attachment)", "zipformer2", hotwords)
            }
            // The lite APK has no models inside: every language comes from its speech pack.
            val model = modelFor(lang)?.takeIf { SpeechPacks.isBundled(lang) } ?: return createFromPack(context, lang, hotwords)
            val dir = model.dir
            if (model.nemoCtc) {
                return createCtc(context.assets, "$dir/model.int8.onnx", "$dir/tokens.txt", nemo = true, lang, model.label, hotwords)
            }
            // A model without a vocabulary can't encode hotwords: it runs as with the setting off.
            val bpe = hotwords && model.hasBpeVocab
            val config = OnlineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = "$dir/encoder.int8.onnx",
                        decoder = "$dir/decoder.onnx",
                        joiner = "$dir/joiner.int8.onnx",
                    ),
                    tokens = "$dir/tokens.txt",
                    numThreads = 2,
                    provider = "cpu",
                    modelType = "zipformer2",
                    modelingUnit = if (bpe) "bpe" else "",
                    bpeVocab = if (bpe) "$dir/bpe.vocab" else "",
                ),
                // Close an utterance after 0.8 s of silence following speech; the tracker keeps its own history anyway.
                endpointConfig = EndpointConfig(
                    rule1 = EndpointRule(false, 2.0f, 0.0f),
                    rule2 = EndpointRule(true, 0.8f, 0.0f),
                    rule3 = EndpointRule(false, 0.0f, 12.0f),
                ),
                enableEndpoint = true,
                decodingMethod = if (bpe) "modified_beam_search" else "greedy_search",
                maxActivePaths = 4,
                hotwordsScore = 1.5f,
            )
            // sherpa-onnx 1.13.8 builds the BPE encoder for hotwords only under exactly these settings.
            val canEncodeHotwords = config.decodingMethod == "modified_beam_search" &&
                config.modelConfig.modelingUnit == "bpe" && config.modelConfig.bpeVocab.isNotEmpty()
            val recognizer = OnlineRecognizer(assetManager = context.assets, config = config)
            val desc = "sherpa-onnx, ${model.label}, ${config.decodingMethod}" + if (canEncodeHotwords) ", script words" else ""
            return SherpaAsr(recognizer, canEncodeHotwords, lang, desc, hotwords)
        }

        /**
         * A streaming NeMo FastConformer CTC model from assets (Persian): one model.int8.onnx, greedy CTC decoding, no
         * hotwords. 4 threads: the 114M encoder is the heaviest model in the app.
         */
        private fun createCtc(
            assets: android.content.res.AssetManager?,
            model: String,
            tokens: String,
            nemo: Boolean,
            lang: SpeechLang,
            label: String,
            hotwords: Boolean,
        ): SherpaAsr {
            val config = OnlineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                modelConfig = OnlineModelConfig(
                    neMoCtc = if (nemo) OnlineNeMoCtcModelConfig(model = model) else OnlineNeMoCtcModelConfig(),
                    zipformer2Ctc = if (nemo) OnlineZipformer2CtcModelConfig() else OnlineZipformer2CtcModelConfig(model = model),
                    tokens = tokens,
                    numThreads = 4,
                    provider = "cpu",
                ),
                endpointConfig = EndpointConfig(
                    rule1 = EndpointRule(false, 2.0f, 0.0f),
                    rule2 = EndpointRule(true, 0.8f, 0.0f),
                    rule3 = EndpointRule(false, 0.0f, 12.0f),
                ),
                enableEndpoint = true,
                decodingMethod = "greedy_search",
            )
            val recognizer = OnlineRecognizer(assetManager = assets, config = config)
            return SherpaAsr(recognizer, hotwordsEnabled = false, lang, "sherpa-onnx, $label, greedy_search", hotwords)
        }

        /** A model from the custom folder ([CustomModels]): a transducer, a NeMo CTC or a Zipformer2 CTC. */
        private fun createCustom(m: CustomModels.Found, lang: SpeechLang, hotwords: Boolean): SherpaAsr = when (m.kind) {
            CustomModels.Kind.TRANSDUCER -> createFromFiles(m.dir, lang, m.label, m.modelType, hotwords)
            CustomModels.Kind.NEMO_CTC, CustomModels.Kind.ZIPFORMER2_CTC -> createCtc(
                null, m.model!!.absolutePath, java.io.File(m.dir, "tokens.txt").absolutePath,
                nemo = m.kind == CustomModels.Kind.NEMO_CTC, lang, m.label, hotwords,
            )
        }

        /** The installed speech pack of [lang] (see [SpeechPacks]); [SpeechPackMissing] when there is none. */
        fun createFromPack(context: Context, lang: SpeechLang, hotwords: Boolean = App.instance.settings.useHotwords): SherpaAsr {
            if (!SpeechPacks.isInstalled(context, lang)) throw SpeechPackMissing(lang)
            val model = SpeechPacks.manifest(context, lang)?.optJSONObject("model")
            val label = model?.optString("label").orEmpty().ifEmpty { "${lang.code} speech pack" }
            val type = model?.optString("type").orEmpty().ifEmpty { "zipformer2" }
            return createFromFiles(SpeechPacks.dir(context, lang), lang, label, type, hotwords)
        }

        /**
         * Loads a streaming transducer from files on disk (a speech pack): [dir] holds the encoder, decoder and joiner
         * (int8 or not) and tokens.txt. With a bpe.vocab next to them (the Russian and English packs) and [hotwords] on,
         * script words are boosted as with the built-in models; otherwise greedy search.
         */
        fun createFromFiles(
            dir: java.io.File,
            lang: SpeechLang,
            label: String,
            modelType: String = "zipformer2",
            hotwords: Boolean = false,
        ): SherpaAsr {
            val vocab = java.io.File(dir, "bpe.vocab")
            val bpe = hotwords && vocab.isFile
            fun pick(stem: String): String {
                val files = dir.listFiles { f -> f.isFile && f.length() > 0 && f.name.startsWith(stem) && f.name.endsWith(".onnx") }.orEmpty().sortedBy { it.name }
                val file = files.firstOrNull { "int8" in it.name } ?: files.firstOrNull()
                    ?: throw IllegalStateException("${dir.name}: no $stem*.onnx")
                return file.absolutePath
            }
            val config = OnlineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(encoder = pick("encoder"), decoder = pick("decoder"), joiner = pick("joiner")),
                    tokens = java.io.File(dir, "tokens.txt").absolutePath,
                    numThreads = 2,
                    provider = "cpu",
                    modelType = modelType,
                    modelingUnit = if (bpe) "bpe" else "",
                    bpeVocab = if (bpe) vocab.absolutePath else "",
                ),
                endpointConfig = EndpointConfig(
                    rule1 = EndpointRule(false, 2.0f, 0.0f),
                    rule2 = EndpointRule(true, 0.8f, 0.0f),
                    rule3 = EndpointRule(false, 0.0f, 12.0f),
                ),
                enableEndpoint = true,
                decodingMethod = if (bpe) "modified_beam_search" else "greedy_search",
                maxActivePaths = 4,
                hotwordsScore = 1.5f,
            )
            val recognizer = OnlineRecognizer(assetManager = null, config = config)
            val desc = "sherpa-onnx, $label, ${config.decodingMethod}" + if (bpe) ", script words" else ""
            return SherpaAsr(recognizer, hotwordsEnabled = bpe, lang, desc, hotwordsSetting = hotwords)
        }
    }
}

/** The hotwords string for sherpa-onnx ("/"-separated) from script words: English only, at most 1500. */
internal fun hotwordList(lang: SpeechLang, words: List<String>): String {
    // Only the English model has a BPE vocabulary: LibriSpeech pieces are UPPER CASE Latin plus an apostrophe piece.
    if (lang != SpeechLang.EN) return ""
    return words.asSequence()
        .map { it.uppercase(Locale.ROOT) }
        .filter { w -> w.count { it in 'A'..'Z' } >= 4 && w.all { it in 'A'..'Z' || it == '\'' } }
        .distinct().take(1500).joinToString("/")
}
