package org.scrib.transcriber

import android.app.ActivityManager
import android.content.Context

// Which model a new user is offered. Parakeet needs over a gigabyte while it runs, so phones with
// little memory keep Scrib's own suggestion.
internal object FirstModel {
    const val PARAKEET_ULTRA = "parakeet-ultra-Q4_K_M.gguf"
    const val PARAKEET = "parakeet-tdt-0.6b-v3-Q4_K_M.gguf"

    private const val PARAKEET_ENGLISH = "parakeet-tdt_ctc-110m-Q4_K_M.gguf"
    private const val TURBO = "ggml-large-v3-turbo-q8_0.bin"
    private const val SMALL = "ggml-small-q8_0.bin"
    private const val BASE = "ggml-base-q8_0.bin"
    private const val BASE_ENGLISH = "ggml-base.en-q8_0.bin"
    private const val TINY = "ggml-tiny-q8_0.bin"

    // Phones sold with 6 GB report somewhat less than that.
    private const val MIN_MEMORY_BYTES = 5_000_000_000L

    fun parakeetFits(context: Context): Boolean {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
        return info.totalMem >= MIN_MEMORY_BYTES
    }

    // An empty language is several of them, or one that is not known yet.
    fun recommend(language: String, roomy: Boolean): String = when {
        roomy && (language.isEmpty() || language in ModelCatalog.PARAKEET_LANGUAGES) -> PARAKEET_ULTRA
        language.isEmpty() -> BASE
        else -> LanguageCatalog.LANGUAGES.firstOrNull { it.code == language }?.recommendedFileName ?: SMALL
    }

    // The recommended one first, then the others from the most capable to the smallest.
    fun choices(language: String, roomy: Boolean): List<String> {
        val english = language == "en"
        val parakeet = language.isEmpty() || language in ModelCatalog.PARAKEET_LANGUAGES
        return (listOf(recommend(language, roomy)) + listOfNotNull(
            PARAKEET_ULTRA.takeIf { roomy && parakeet }, PARAKEET.takeIf { roomy && parakeet }, TURBO.takeIf { roomy }, SMALL,
            PARAKEET_ENGLISH.takeIf { english }, BASE_ENGLISH.takeIf { english }, BASE.takeIf { !english }, TINY
        )).distinct()
    }

    fun usesLanguage(fileName: String): Boolean =
        fileName == PARAKEET || fileName == PARAKEET_ULTRA || (fileName.startsWith("ggml-") && !ModelCatalog.isEnglishOnly(fileName))

    fun reason(fileName: String): Int = when (fileName) {
        PARAKEET_ULTRA -> R.string.heardnote_why_parakeet_ultra
        PARAKEET -> R.string.heardnote_why_parakeet
        PARAKEET_ENGLISH -> R.string.heardnote_why_parakeet_english
        TURBO -> R.string.heardnote_why_turbo
        SMALL -> R.string.heardnote_why_small
        BASE_ENGLISH -> R.string.heardnote_why_base_english
        TINY -> R.string.heardnote_why_tiny
        else -> R.string.heardnote_why_base
    }
}
