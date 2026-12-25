package org.scrib.transcriber

data class LanguageOption(val recommendedFileName: String, val code: String)

object LanguageCatalog {

    private const val BASE_EN = "ggml-base.en-q8_0.bin"
    private const val BASE = "ggml-base-q8_0.bin"
    private const val SMALL = "ggml-small-q8_0.bin"

    val LANGUAGES: List<LanguageOption> = listOf(
        LanguageOption(BASE_EN, "en"),
        LanguageOption(BASE, "es"),
        LanguageOption(BASE, "de"),
        LanguageOption(BASE, "fr"),
        LanguageOption(BASE, "it"),
        LanguageOption(BASE, "pt"),
        LanguageOption(BASE, "nl"),
        LanguageOption(SMALL, "ru"),
        LanguageOption(SMALL, "uk"),
        LanguageOption(SMALL, "pl"),
        LanguageOption(SMALL, "tr"),
        LanguageOption(SMALL, "ar"),
        LanguageOption(SMALL, "zh"),
        LanguageOption(SMALL, "ja"),
        LanguageOption(SMALL, "ko"),
        LanguageOption(SMALL, "hi")
    )
}
