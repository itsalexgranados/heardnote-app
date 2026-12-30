package org.scrib.transcriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstModelTest {

    @Test
    fun parakeetIsOfferedWhenThePhoneAndTheLanguageAllowIt() {
        listOf("es", "en", "sv", "").forEach { assertEquals(FirstModel.PARAKEET_ULTRA, FirstModel.recommend(it, roomy = true)) }
        listOf("es", "en", "sv", "").forEach { assertFalse(FirstModel.PARAKEET_ULTRA in FirstModel.choices(it, roomy = false)) }
        listOf("ja", "ca").forEach { assertFalse(FirstModel.PARAKEET_ULTRA in FirstModel.choices(it, roomy = true)) }
    }

    @Test
    fun theEarlierParakeetIsStillAChoice() {
        for (language in listOf("es", "en", "sv", "", "ja", "ca")) for (roomy in listOf(true, false)) {
            val choices = FirstModel.choices(language, roomy)
            assertEquals(FirstModel.PARAKEET in choices, FirstModel.PARAKEET_ULTRA in choices)
        }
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
    fun multilingualModelsAreToldTheLanguage() {
        assertTrue(FirstModel.usesLanguage(FirstModel.PARAKEET))
        assertTrue(FirstModel.usesLanguage(FirstModel.PARAKEET_ULTRA))
        assertFalse(FirstModel.usesLanguage("ggml-base.en-q8_0.bin"))
        assertTrue(FirstModel.usesLanguage("ggml-small-q8_0.bin"))
    }
}
