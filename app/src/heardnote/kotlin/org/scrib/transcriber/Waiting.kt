package org.scrib.transcriber

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

// Runs only while the app is on the screen, and again every time it comes back.
@Composable
internal fun WhileVisible(vararg keys: Any?, block: suspend CoroutineScope.() -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, *keys) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED, block) }
}

// Work of unknown length. It can last for minutes, so it takes a few steps a second instead of
// drawing every frame.
@Composable
internal fun WaitingBar(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    var step by remember { mutableIntStateOf(0) }
    WhileVisible {
        while (true) {
            delay(STEP_MS)
            step = (step + 1) % STEPS
        }
    }
    Canvas(modifier.fillMaxWidth().height(4.dp).progressSemantics()) {
        val gap = 4.dp.toPx()
        val pitch = (size.width + gap) / STEPS
        for (i in 0 until STEPS) {
            val from = pitch * i + size.height / 2
            drawLine(
                if (i == step) cs.primary else cs.secondaryContainer, Offset(from, center.y),
                Offset(maxOf(from, from + pitch - gap - size.height), center.y), size.height, StrokeCap.Round
            )
        }
    }
}

private const val STEPS = 6
private const val STEP_MS = 350L
