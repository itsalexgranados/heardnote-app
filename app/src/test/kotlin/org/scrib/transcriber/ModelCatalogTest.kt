package org.scrib.transcriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogTest {

    @Test
    fun everyModelIsOneExactFile() {
        val hash = Regex("[0-9a-f]{64}")
        val version = Regex("https://huggingface[.]co/[^/]+/[^/]+/resolve/[0-9a-f]{40}/.+")
        val listed = ModelCatalog.MODELS.filter { it.fileName != TinyAsrAssets.MODEL_NAME }
        listed.forEach {
            assertTrue(it.fileName, hash.matches(it.sha256.orEmpty()))
            assertTrue(it.url, version.matches(it.url) && it.url.endsWith("/" + it.fileName))
        }
        assertEquals(listed.size, listed.map { it.sha256 }.toSet().size)
        assertTrue(hash.matches(ModelCatalog.VAD_SHA256) && version.matches(ModelCatalog.VAD_URL))
    }
}
