package app.kasrazen.feature.fuel

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import app.kasrazen.fuel.SeenItem
import androidx.compose.ui.Alignment
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.kasrazen.data.fuel.ai.DeviceClass
import app.kasrazen.data.fuel.ai.GemmaVision
import app.kasrazen.data.fuel.ai.ModelStore
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import app.kasrazen.ui.kit.Label as Caps

/** One-time setup for photo logging: what the download is, its progress, and what went wrong if it stopped. */
@Composable
internal fun ModelCard(store: ModelStore, state: ModelStore.State, device: DeviceClass) {
    Caps("Photo logging", "one-time setup")
    Txt("Download the food model", Kz.type.headline)
    Gap(Kz.s2)
    Txt("Gemma 4 E2B, about 2.6 GB, downloaded once over Wi-Fi. It runs on this phone: photos never leave it, and logging works offline afterwards.",
        Kz.type.body, color = Kz.colors.inkSoft)
    if (device.tight) {
        Gap(Kz.s2)
        Txt("This phone has %.1f GB of RAM. Photo logging will work, but each plate may take 20–40 seconds.".format(device.ramGb), Kz.type.body, color = Kz.colors.inkSoft)
    }
    Gap(Kz.s4)
    when (state) {
        is ModelStore.State.Downloading -> {
            Bar((state.done.toDouble() / state.total).toFloat(), color = Kz.colors.push, height = 10.dp)
            Gap(Kz.s2)
            Caps("%.1f of %.1f GB".format(state.done / 1e9, state.total / 1e9), if (state.waitingForWifi) "waiting for Wi-Fi" else "downloading")
            Gap(Kz.s2)
            Txt("You can leave this screen; it carries on in the background.", Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s2)
            TextAction("Cancel download", { store.cancel() })
        }
        else -> {
            (state as? ModelStore.State.Failed)?.let { Txt(it.reason, Kz.type.body, color = Kz.colors.pull); Gap(Kz.s3) }
            KeyButton("Download on Wi-Fi", { store.start(allowMobile = false) }, Modifier.fillMaxWidth(), accent = Kz.colors.push, height = 64.dp)
            Gap(Kz.s2)
            TextAction("Use mobile data instead (2.6 GB)", { store.start(allowMobile = true) })
        }
    }
    Gap(Kz.s4)
    Txt("Barcode and Label work now, without the model.", Kz.type.body, color = Kz.colors.inkSoft)
}

/** Lite Mode: the phone can't hold the vision model, so the camera does packets only. */
@Composable
internal fun LiteNote(device: DeviceClass) {
    Caps("Lite mode")
    Txt("Photo logging needs more memory", Kz.type.headline)
    Gap(Kz.s2)
    Txt("The food model needs about 4 GB of RAM and this phone has %.1f GB. Barcodes, nutrition labels, search and your saved plates all still work.".format(device.ramGb),
        Kz.type.body, color = Kz.colors.inkSoft)
}

/**
 * What's happening after the shutter, over the frozen photo: the step, a running clock, and each food as soon as
 * the model has written it, so the wait shows progress instead of a spinner.
 */
@Composable
internal fun Reading(stage: String, phase: GemmaVision.Phase, seen: List<SeenItem>, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "reading")
    val a by t.animateFloat(0.45f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
    var secs by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); secs++ } }
    val text = when {
        phase == GemmaVision.Phase.LOADING -> "Waking the food model"
        seen.isNotEmpty() -> "Still looking"
        else -> stage
    }
    Column(modifier.fillMaxWidth().padding(Kz.s3).background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(14.dp)).padding(Kz.s3)) {
        seen.forEach { s ->
            Row(Modifier.fillMaxWidth().padding(bottom = Kz.s1)) {
                Txt(s.displayName.replaceFirstChar { it.uppercase() }, Kz.type.body, Modifier.weight(1f), color = Color.White, maxLines = 1)
                Txt("${s.grams.roundToInt()} g", Kz.type.mono, color = Color.White.copy(alpha = 0.8f))
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt("$text…", Kz.type.body, Modifier.weight(1f).alpha(a), color = Color.White)
            if (secs > 0) Txt("$secs s", Kz.type.mono, color = Color.White.copy(alpha = 0.6f))
        }
    }
}
