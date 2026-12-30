package org.scrib.transcriber

data class WhisperModel(
    val id: String,
    val displayName: String,
    val fileName: String,
    val url: String,
    val approxBytes: Long,
    val multilingual: Boolean,
    val tier: Int,
    val recommended: Boolean = false,
    val custom: Boolean = false,
    val license: String? = null,
    val sha256: String? = null
) {
    val megabytes: Int get() = ((approxBytes + 500_000) / 1_000_000).toInt()
}

object ModelCatalog {

    // Every file is asked for in one exact version and checked against its hash, so that nobody can
    // change what the app downloads.
    private const val BASE = "https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/"

    // The ggml weights every family but whisper is published in, one file per model and quant.
    private const val GGUF = "https://huggingface.co/handy-computer/"

    // Silero VAD, which finds the speech in a recording. It transcribes nothing on its own and is
    // never the active model — it is a small companion to whichever whisper model is chosen.
    const val VAD_FILE = "ggml-silero-v5.1.2.bin"
    const val VAD_URL = "https://huggingface.co/ggml-org/whisper-vad/resolve/9ffd54a1e1ee413ddf265af9913beaf518d1639b/$VAD_FILE"
    const val VAD_BYTES = 885098L
    const val VAD_SHA256 = "29940d98d42b91fbd05ce489f3ecf7c72f0a42f027e4875919a28fb4c04ea2cf"

    private fun standard(
        id: String,
        displayName: String,
        fileName: String,
        approxBytes: Long,
        multilingual: Boolean,
        tier: Int,
        sha256: String,
        recommended: Boolean = false
    ) = WhisperModel(id, displayName, fileName, BASE + fileName, approxBytes, multilingual, tier, recommended, sha256 = sha256)

    private fun gguf(
        id: String,
        displayName: String,
        fileName: String,
        approxBytes: Long,
        multilingual: Boolean,
        tier: Int,
        revision: String,
        sha256: String,
        recommended: Boolean = false
    ) = WhisperModel(
        id, displayName, fileName, "$GGUF$id/resolve/$revision/$fileName", approxBytes, multilingual, tier, recommended,
        sha256 = sha256
    )

    private const val FRITTER_FILE = "Fritter-Q4_K_M.gguf"
    private const val FRITTER_REV = "e47de97f5fe10dcd9d9b340cc00df6491d4f2c05"
    private val fritter = WhisperModel(
        id = "fritter-0.6b-v1.6",
        displayName = "Fritter",
        fileName = FRITTER_FILE,
        url = "https://huggingface.co/Fritter-ASR/Fritter/resolve/$FRITTER_REV/gguf/$FRITTER_FILE",
        approxBytes = 475_491_872,
        multilingual = false,
        tier = 4,
        license = "CC BY-NC 4.0",
        sha256 = "042a7e238527cc5aba7bebecea18a02fb7691d2cba290e938a2c3aaa269911d5"
    )

    val MODELS: List<WhisperModel> = listOf(
        standard(
            "tiny-q8_0", "Tiny", "ggml-tiny-q8_0.bin", 43_537_433, true, 1,
            "c2085835d3f50733e2ff6e4b41ae8a2b8d8110461e18821b09a15c40c42d1cca"
        ),
        standard(
            "base-q8_0", "Base", "ggml-base-q8_0.bin", 81_768_585, true, 2,
            "c577b9a86e7e048a0b7eada054f4dd79a56bbfa911fbdacf900ac5b567cbb7d9", recommended = true
        ),
        standard(
            "small-q8_0", "Small", "ggml-small-q8_0.bin", 264_464_607, true, 3,
            "49c8fb02b65e6049d5fa6c04f81f53b867b5ec9540406812c643f177317f779f"
        ),
        standard(
            "medium-q8_0", "Medium", "ggml-medium-q8_0.bin", 823_369_779, true, 4,
            "42a1ffcbe4167d224232443396968db4d02d4e8e87e213d3ee2e03095dea6502"
        ),
        standard(
            "large-v3-turbo-q8_0", "Large v3 Turbo", "ggml-large-v3-turbo-q8_0.bin", 874_188_075, true, 5,
            "317eb69c11673c9de1e1f0d459b253999804ec71ac4c23c17ecf5fbe24e259a1"
        ),
        standard(
            "tiny.en-q8_0", "Tiny (English)", "ggml-tiny.en-q8_0.bin", 43_550_795, false, 1,
            "5bc2b3860aa151a4c6e7bb095e1fcce7cf12c7b020ca08dcec0c6d018bb7dd94"
        ),
        standard(
            "base.en-q8_0", "Base (English)", "ggml-base.en-q8_0.bin", 81_781_811, false, 2,
            "a4d4a0768075e13cfd7e19df3ae2dbc4a68d37d36a7dad45e8410c9a34f8c87e"
        ),
        standard(
            "small.en-q8_0", "Small (English)", "ggml-small.en-q8_0.bin", 264_477_561, false, 3,
            "67a179f608ea6114bd3fdb9060e762b588a3fb3bd00c4387971be4d177958067"
        ),
        // The families below are not whisper at all: one ggml library reads them all, one file is
        // the whole model, and the quant is part of the file name. Ordered by what a phone can
        // still run at a sensible pace, cheapest first.
        gguf(
            "moonshine-tiny-gguf", "Moonshine Tiny", "moonshine-tiny-Q8_0.gguf", 35_466_912, false, 1,
            "c71a93b8f1cb2b7f7336f31bb54bc96960c16f41", "2fd348d7b38f97d309cc3ec6848f3f57f537b80244950f07d2637e463f95a3a1"
        ),
        gguf(
            "moonshine-streaming-tiny-gguf", "Moonshine Tiny Live", "moonshine-streaming-tiny-Q8_0.gguf", 50_462_816, false, 2,
            "4125c28c22a76494162094ab3566387cd92fb2f5", "930e4622ad3a24158b91406c30c977fa6a26b34cb32d6ac3e57cfb23383a869e"
        ),
        gguf(
            "parakeet-tdt_ctc-110m-gguf", "Parakeet English", "parakeet-tdt_ctc-110m-Q4_K_M.gguf", 89_989_600, false, 2,
            "1c3f0d5378fdd358905cc410a93ed9e64f52d170", "486414fd90185a8c8a4ced7c123cfb133ff4f7958426c6b8bd9049946b56b448", recommended = true
        ),
        gguf(
            "canary-180m-flash-gguf", "Canary Flash", "canary-180m-flash-Q4_K_M.gguf", 139_223_840, true, 3,
            "8b01fc77ac169a0a05c5c0332bbfe54acf65c26f", "0bcbac1d05674625393ac6be663a04d34341e39ea14cd172d4cd35d958343da8"
        ),
        gguf(
            "SenseVoiceSmall-gguf", "SenseVoice Small", "SenseVoiceSmall-Q4_K_M.gguf", 145_738_304, true, 3,
            "ff8f085a8fa2e5ccae0e849ef19ebc6dc18e608b", "9d775303e6b4e793d049ef226214c400b2b1746c734ed017146a1a085b13d02b"
        ),
        gguf(
            "gigaam-v3-ctc-gguf", "GigaAM v3", "gigaam-v3-ctc-Q4_K_M.gguf", 182_150_080, false, 4,
            "53ac479633748119e11b049cf28bc801f0440f10", "16b329fed3eaa197f2191506ac3cad72f46502297ed6a0f915c79d2ac08c404e"
        ),
        gguf(
            "parakeet-tdt-0.6b-v3-gguf", "Parakeet Multilingual", "parakeet-tdt-0.6b-v3-Q4_K_M.gguf", 485_425_504, true, 4,
            "d8d8c32cb2017c57e5307767343e97870f8a7f53", "b68557be1e3c40207fd7c4bd9d63f1d3316b963f15325bfb0cc16a8bb0ffd181"
        ),
        gguf(
            "parakeet-ultra-gguf", "Parakeet Ultra", "parakeet-ultra-Q4_K_M.gguf", 486_280_096, true, 4,
            "a1539be1b849ea7463b88343e5277b373d0c4ea9", "c69b7a5f9071a7afd8a1818ef7ae542c386c4b01ed0cac380c19a99947646bf9"
        ),
        gguf(
            "nemotron-3.5-asr-streaming-0.6b-gguf", "Nemotron Streaming", "nemotron-3.5-asr-streaming-0.6b-Q4_K_M.gguf", 495_831_520, true, 5,
            "53ce288f69326b415aeef030cfcb02a08a8096dd", "41c99fa5fb6f3d35f68e79adc3e755eca2232a8d921178bd647b71194792b8fd"
        )
    ) + listOfNotNull(
        fritter.takeIf { BuildConfig.COMMUNITY_MODELS },
        TinyAsrAssets.catalogEntry.takeIf { BuildConfig.TINY_ASR }
    )

    val PARAKEET_LANGUAGES: List<String> = listOf(
        "bg", "cs", "da", "de", "el", "en", "es", "et", "fi", "fr", "hr", "hu", "it",
        "lt", "lv", "mt", "nl", "pl", "pt", "ro", "ru", "sk", "sl", "sv", "uk"
    )

    private val NEMOTRON_LANGUAGES = listOf(
        "ar", "bg", "cs", "da", "de", "en", "es", "et", "fi", "fr", "hi", "hr", "hu", "it", "ja", "ko",
        "nb", "nl", "pl", "pt", "ro", "ru", "sk", "sv", "tr", "uk", "vi", "zh"
    )

    // What a model understands, as its authors describe it. Null for nearly every language, and for
    // a model nothing is known about.
    fun languages(fileName: String): List<String>? {
        val name = fileName.lowercase()
        return when {
            name.startsWith("gigaam") -> listOf("ru")
            isEnglishOnly(fileName) -> listOf("en")
            name.startsWith("parakeet-tdt-0.6b-v3") || name.startsWith("parakeet-ultra") -> PARAKEET_LANGUAGES
            name.startsWith("canary-180m-flash") -> listOf("en", "de", "es", "fr")
            name.startsWith("sensevoice") -> listOf("zh", "yue", "en", "ja", "ko")
            name.startsWith("nemotron-3.5") -> NEMOTRON_LANGUAGES
            fileName == TinyAsrAssets.MODEL_NAME -> listOf("en", "ru", "uk")
            else -> null
        }
    }

    fun byFileName(fileName: String): WhisperModel? = MODELS.firstOrNull { it.fileName == fileName }

    fun isEnglishOnly(fileName: String): Boolean {
        val name = fileName.lowercase()
        if (name.contains(".en-") || name.contains(".en.") || name.endsWith(".en.bin")) {
            return true
        }
        // A gguf file carries the quant in its name rather than a language marker, so the families
        // that only ever transcribe English are recognised by what they are called.
        return name.contains("moonshine") || name.contains("110m") || name.startsWith("fritter-")
    }

    fun customModel(fileName: String, url: String): WhisperModel = WhisperModel(
        id = "custom:$fileName",
        displayName = fileName.removePrefix("ggml-").removeSuffix(".bin").removeSuffix(".gguf"),
        fileName = fileName,
        url = url,
        approxBytes = 0,
        multilingual = !isEnglishOnly(fileName),
        tier = 3,
        custom = true
    )
}
