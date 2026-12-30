package org.scrib.transcriber

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// What the app is made of, and the terms each part comes with. THIRD_PARTY_LICENSES.md says the same.
internal object Licenses {
    // [file] is its text, in assets/licenses.
    data class Part(val name: String, val by: String, val file: String)

    data class Model(val name: String, val by: String, val page: String)

    val APP = listOf(
        Part("Heardnote", "Alex Granados, GPL-3.0 or later", "heardnote.txt"),
        Part("Scrib", "23rd and the Scrib contributors, GPL-3.0 or later", "heardnote.txt")
    )

    val LIBRARIES = listOf(
        Part("transcribe.cpp", "The transcribe.cpp authors, MIT", "transcribe.cpp.txt"),
        Part("ggml", "The ggml authors, MIT", "ggml.txt"),
        Part("whisper.cpp", "Georgi Gerganov, MIT", "whisper.cpp.txt"),
        Part("miniz", "RAD Game Tools, Valve Software, Rich Geldreich and Tenacious Software, MIT", "miniz.txt"),
        Part("libc++", "The LLVM Project, Apache 2.0 with LLVM Exceptions", "libcxx.txt"),
        Part("AndroidX and Jetpack Compose", "The Android Open Source Project, Apache 2.0", "apache-2.0.txt"),
        Part("Material icons", "Google, Apache 2.0", "apache-2.0.txt"),
        Part("Kotlin and its coroutines", "JetBrains and the Kotlin contributors, Apache 2.0", "apache-2.0.txt")
    )

    val MODELS = listOf(
        Model("Whisper", "OpenAI, MIT", "https://huggingface.co/openai/whisper-large-v3-turbo"),
        Model("Parakeet TDT 0.6B v3", "NVIDIA, CC BY 4.0", "https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3"),
        Model("Parakeet Ultra", "Moondream from NVIDIA Parakeet, CC BY 4.0", "https://huggingface.co/moondream/parakeet-ultra"),
        Model("Parakeet TDT CTC 110M", "NVIDIA, CC BY 4.0", "https://huggingface.co/nvidia/parakeet-tdt_ctc-110m"),
        Model("Canary 180M Flash", "NVIDIA, CC BY 4.0", "https://huggingface.co/nvidia/canary-180m-flash"),
        Model(
            "Nemotron 3.5 ASR Streaming 0.6B", "NVIDIA, OpenMDW 1.1",
            "https://huggingface.co/nvidia/nemotron-3.5-asr-streaming-0.6b"
        ),
        Model("SenseVoice Small", "FunAudioLLM, FunASR Model License", "https://huggingface.co/FunAudioLLM/SenseVoiceSmall"),
        Model("GigaAM v3", "ai-sage, MIT", "https://huggingface.co/ai-sage/GigaAM-v3"),
        Model("Moonshine Tiny", "Useful Sensors, MIT", "https://huggingface.co/UsefulSensors/moonshine-tiny"),
        Model("Moonshine Streaming Tiny", "Useful Sensors, MIT", "https://huggingface.co/UsefulSensors/moonshine-streaming-tiny"),
        Model("Silero VAD", "Silero Team, MIT", "https://github.com/snakers4/silero-vad")
    )

    // Shorter lines end where they do on purpose: titles, or one copyright holder per line.
    private const val WRAPPED = 55

    // One list row per paragraph, as the longest of these texts is too much for a single one. Lines
    // wrapped for a wide page are joined, so that they fit the width of the phone.
    fun paragraphs(text: String): List<String> =
        text.replace("\r\n", "\n").split(Regex("\n[ \t]*\n")).map { paragraph ->
            paragraph.lines().map { it.trim() }.filter { it.isNotEmpty() }
                .reduceOrNull { joined, line ->
                    joined + (if (joined.substringAfterLast('\n').length < WRAPPED) "\n" else " ") + line
                }.orEmpty()
        }.filter { it.isNotEmpty() }
}

internal fun LazyListScope.licensesPage(onOpen: (String) -> Unit) {
    fun parts(title: Int, parts: List<Licenses.Part>) {
        item { SettingsSection(title) }
        parts.forEachIndexed { index, part ->
            item {
                if (index > 0) RowDivider()
                SettingsRow(part.name, part.by) { onOpen(part.file) }
            }
        }
    }
    parts(R.string.heardnote_licenses_app, Licenses.APP)
    parts(R.string.heardnote_licenses_libraries, Licenses.LIBRARIES)
    item {
        SettingsSection(R.string.heardnote_settings_models)
        Text(
            stringResource(R.string.heardnote_licenses_models_note), fontSize = 13.sp, lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
        )
    }
    Licenses.MODELS.forEachIndexed { index, model ->
        item {
            val context = LocalContext.current
            if (index > 0) RowDivider()
            SettingsRow(model.name, model.by) { context.openPage(model.page) }
        }
    }
}

internal fun LazyListScope.licenseText(paragraphs: List<String>) {
    items(paragraphs.size) { index ->
        SelectionContainer {
            Text(
                paragraphs[index], fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp)
            )
        }
    }
}

@Composable
internal fun rememberLicense(file: String): List<String> {
    val context = LocalContext.current
    return remember(file) {
        if (file.isEmpty()) emptyList()
        else Licenses.paragraphs(context.assets.open("licenses/$file").bufferedReader().use { it.readText() })
    }
}
