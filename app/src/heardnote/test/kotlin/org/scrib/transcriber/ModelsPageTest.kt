package org.scrib.transcriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsPageTest {

    private val gigaam = "gigaam-v3-ctc-Q4_K_M.gguf"
    private val canary = "canary-180m-flash-Q4_K_M.gguf"

    @Test
    fun aLanguageOnlyListsTheModelsThatUnderstandIt() {
        assertTrue(canary in modelsFor("es", true))
        assertFalse(canary in modelsFor("it", true))
        assertTrue(gigaam in modelsFor("ru", true))
        assertFalse(gigaam in modelsFor("en", true))
        assertFalse(FirstModel.PARAKEET in modelsFor("ja", true))
        assertTrue(modelsFor("es", true).none(ModelCatalog::isEnglishOnly))
    }

    @Test
    fun theSuggestedModelComesFirst() {
        for (language in listOf("es", "en", "ru", "ja", "hi")) for (roomy in listOf(true, false)) {
            assertEquals(FirstModel.recommend(language, roomy), modelsFor(language, roomy).first())
        }
    }

    @Test
    fun everyModelIsUnderSomeLanguage() {
        val codes = LanguageCatalog.LANGUAGES.map { it.code } + ModelCatalog.PARAKEET_LANGUAGES
        val listed = codes.flatMap { modelsFor(it, true) }.toSet()
        assertEquals(ModelCatalog.MODELS.map { it.fileName }.toSet(), listed)
    }

    @Test
    fun otherLanguagesOnlyListTheModelsForNearlyAll() {
        assertTrue(modelsFor("", true).all { ModelCatalog.languages(it) == null })
    }
}
