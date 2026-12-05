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
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.Stepper
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/** Body numbers and aim, with the resulting day shown live before saving. */
@Composable
fun TargetsSheet(model: AppModel, visible: Boolean, onClose: () -> Unit) {
    val fm = model.fuel
    Sheet(visible, onClose) {
        if (!visible) return@Sheet
        val start = fm.body()
        var w by remember { mutableIntStateOf(start?.weightKg?.toInt() ?: 70) }
        var h by remember { mutableIntStateOf(start?.heightCm?.toInt() ?: 170) }
        var age by remember { mutableIntStateOf(start?.age ?: 25) }
        var male by remember { mutableStateOf(start?.male) }
        var aim by remember { mutableStateOf(fm.aim()) }
        val b = Targets.Body(w.toDouble(), h.toDouble(), age, male)
        val sessions = model.saved.profile?.daysPerWeek ?: 3
        val rest = Targets.day(b, aim, sessions, false)
        val train = Targets.day(b, aim, sessions, true)
        Column(Modifier.heightIn(max = 640.dp).verticalScroll(rememberScrollState())) {
            Label("Fuel targets")
            Txt("Your day", Kz.type.headline)
            Gap(Kz.s2)
            Txt("Rest day ${rest.kcal} kcal · training day ${train.kcal} kcal · protein ${rest.protein} g", Kz.type.mono)
            Gap(Kz.s4)
            Label("Eating for")
            Gap(Kz.s2)
            Column(verticalArrangement = Arrangement.spacedBy(Kz.s2)) {
                listOf(Aim.CUT to ("Lose fat" to "About 450 kcal under"), Aim.MAINTAIN to ("Stay the same" to "Maintenance"),
                    Aim.LEAN_GAIN to ("Build slowly" to "About 200 kcal over"), Aim.GAIN to ("Bulk" to "About 400 kcal over")).forEach { (a, t) ->
                    Choice(t.first, aim == a, { aim = a }, sub = t.second)
                }
            }
            Gap(Kz.s4)
            Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
                listOf(false to "Female", true to "Male", null to "Skip").forEach { (s, t) ->
                    Box(Modifier.weight(1f)) { Choice(t, male == s, { male = s }) }
                }
            }
            Gap(Kz.s3)
            Label("Weight"); Stepper(w, { w = it }, range = 30..200, unit = "kg", width = 150.dp)
            Label("Height"); Stepper(h, { h = it }, range = 120..220, unit = "cm", width = 150.dp)
            Label("Age"); Stepper(age, { age = it }, range = 12..95, unit = "yrs", width = 150.dp)
            Gap(Kz.s4)
            KeyButton("Save targets", {
                model.setFuel(FuelSettings(aim, w.toFloat(), h.toFloat(), age, male))
                onClose()
            }, Modifier.fillMaxWidth(), accent = Kz.colors.push, icon = Ico.CHECK)
        }
    }
}
