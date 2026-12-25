package org.scrib.transcriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstModelTest {

    @Test
    fun parakeetIsOfferedWhenThePhoneAndTheLanguageAllowIt() {
        listOf("es", "en", "sv", "").forEach { assertEquals(FirstModel.PARAKEET, FirstModel.recommend(it, roomy = true)) }
        listOf("es", "en", "sv", "").forEach { assertFalse(FirstModel.PARAKEET in FirstModel.choices(it, roomy = false)) }
        listOf("ja", "ca").forEach { assertFalse(FirstModel.PARAKEET in FirstModel.choices(it, roomy = true)) }
    }

    @Test
    fun everyLanguageGetsAModelThatExistsAndUnderstandsIt() {
        val languages = LanguageCatalog.LANGUAGES.map { it.code } + ModelCatalog.PARAKEET_LANGUAGES + listOf("ca", "")
        for (language in languages) for (roomy in listOf(true, false)) {
            val choices = FirstModel.choices(language, roomy)
            assertEquals(FirstModel.recommend(language, roomy), choices.first())
            assertEquals(choices.distinct(), choices)
            assertTrue(choices.size > 1)
            for (choice in choices) {
                assertNotNull(choice, ModelCatalog.byFileName(choice))
                if (language != "en") assertFalse(ModelCatalog.isEnglishOnly(choice))
            }
        }
    }

    @Test
    fun onlyMultilingualWhisperIsToldTheLanguage() {
        assertFalse(FirstModel.usesLanguage(FirstModel.PARAKEET))
        assertFalse(FirstModel.usesLanguage("ggml-base.en-q8_0.bin"))
        assertTrue(FirstModel.usesLanguage("ggml-small-q8_0.bin"))
    }
}
