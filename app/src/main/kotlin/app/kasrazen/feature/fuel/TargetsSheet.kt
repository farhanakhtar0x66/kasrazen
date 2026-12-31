package app.kasrazen.feature.fuel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.data.FuelSettings
import app.kasrazen.fuel.Aim
import app.kasrazen.fuel.Targets
import app.kasrazen.ui.kit.Choice
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.NumberSlider
import app.kasrazen.ui.kit.Segmented
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.Stepper
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlin.math.roundToInt

/** Body numbers and aim, with the resulting day shown live before saving. */
@Composable
fun TargetsSheet(model: AppModel, visible: Boolean, onClose: () -> Unit) {
    val fm = model.fuel
    Sheet(visible, onClose) {
        if (!visible) return@Sheet
        val start = fm.body()
        var w by remember { mutableIntStateOf(start?.weightKg?.roundToInt() ?: 70) }
        var h by remember { mutableIntStateOf(start?.heightCm?.toInt() ?: 170) }
        var age by remember { mutableIntStateOf(start?.age ?: 25) }
        var male by remember { mutableStateOf(start?.male) }
        var aim by remember { mutableStateOf(fm.aim()) }
        val b = Targets.Body(w.toDouble(), h.toDouble(), age, male)
        val picked = Targets.safe(b, aim)
        val sessions = model.saved.profile?.daysPerWeek ?: 3
        val rest = Targets.day(b, aim, sessions, false)
        val train = Targets.day(b, aim, sessions, true)
        Column(Modifier.heightIn(max = 640.dp).verticalScroll(rememberScrollState())) {
            Txt("Targets", Kz.type.headline)
            Gap(Kz.s2)
            Txt("${rest.kcal} kcal on rest days, ${train.kcal} when you train, ${rest.protein} g protein", Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s3)
            Column(verticalArrangement = Arrangement.spacedBy(Kz.s2)) {
                listOf(Aim.CUT to ("Lose fat" to "Up to 450 kcal under"), Aim.MAINTAIN to ("Stay the same" to "Maintenance"),
                    Aim.LEAN_GAIN to ("Build slowly" to "About 200 kcal over"), Aim.GAIN to ("Bulk" to "About 400 kcal over")).filter { it.first != Aim.CUT || Targets.canCut(b) }.forEach { (a, t) ->
                    Choice(t.first, picked == a, { aim = a }, sub = t.second)
                }
            }
            Gap(Kz.s4)
            Segmented(listOf("f" to "Female", "m" to "Male", "" to "Skip"), when (male) { true -> "m"; false -> "f"; null -> "" }, { male = when (it) { "m" -> true; "f" -> false; else -> null } }, says = "Sex")
            Gap(Kz.s3)
            NumberSlider("Weight", w, 30..200, "kg") { w = it }
            NumberSlider("Height", h, 120..220, "cm") { h = it }
            NumberSlider("Age", age, 13..95, "years") { age = it }
            Gap(Kz.s4)
            KeyButton("Save targets", {
                model.setFuel(FuelSettings(picked, if (w == start?.weightKg?.roundToInt()) start.weightKg.toFloat() else w.toFloat(), h.toFloat(), age, male))
                onClose()
            }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, )
        }
    }
}
