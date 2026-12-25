package org.scrib.transcriber

import android.content.Context

class LocalModelsPluginImpl : LocalModelsPlugin {

    @Volatile
    private var engine: TranscriptionEngine? = null

    @Volatile
    private var tinyAsr: TinyAsrTranscriptionEngine? = null

    @Synchronized
    override fun engine(context: Context): TranscriptionEngine {
        if (TinyAsrAssets.isSelectedName(ModelManager.activeFileName(context))) {
            return tinyAsrEngine(context)
        }
        return engine ?: GgmlTranscriptionEngine(context.applicationContext).also { engine = it }
    }

    @Synchronized
    private fun tinyAsrEngine(context: Context): TinyAsrTranscriptionEngine =
        tinyAsr ?: TinyAsrTranscriptionEngine(context.applicationContext).also { tinyAsr = it }

    override fun releaseModels() {
        engine?.releaseModel()
        tinyAsr?.releaseModel()
    }

    override fun usesVadModel(modelPath: String): Boolean =
        !(BuildConfig.TINY_ASR && modelPath.endsWith("/tinyasr/" + TinyAsrAssets.weights.name)) &&
            TranscribeModel.usesVad(modelPath)

}
