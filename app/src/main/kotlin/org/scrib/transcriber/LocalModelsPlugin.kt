package org.scrib.transcriber

import android.content.Context

// The local models: the engine, the catalog and the files they are downloaded to.
interface LocalModelsPlugin {

    fun engine(context: Context): TranscriptionEngine
    fun releaseModels()

    // Whether the silence-skipping model is worth handing to this file: a family that finds the
    // speech in the audio itself has no use for a second model doing the same job in front of it.
    fun usesVadModel(modelPath: String): Boolean

}

object LocalModelsPlugins {

    val plugin: LocalModelsPlugin? by lazy {
        try {
            Class.forName("org.scrib.transcriber.LocalModelsPluginImpl")
                .getDeclaredConstructor().newInstance() as LocalModelsPlugin
        } catch (e: Throwable) {
            null
        }
    }
}
