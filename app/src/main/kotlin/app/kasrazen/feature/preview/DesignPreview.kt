package app.kasrazen.feature.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.kasrazen.data.AppContainer
import app.kasrazen.engine.Kasrazen
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Effort
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.schedule.SessionPlan
import app.kasrazen.feel.feel
import app.kasrazen.ui.kit.Chip
import app.kasrazen.ui.kit.EffortFaces
import app.kasrazen.ui.kit.FamilyMark
import app.kasrazen.ui.kit.HoldButton
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Odometer
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.SectionHead
import app.kasrazen.ui.kit.SetDots
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.Stepper
import app.kasrazen.ui.kit.WeekDots
import app.kasrazen.ui.kit.code
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/**
 * The design sheet: every kit component on one scrolling page, plus a Today card and a Player
 * screen driven by the real engine and catalog. This is what gets signed off before phase 4.
 */
@Composable
fun DesignPreview(container: AppContainer, dark: Boolean, onToggleDark: () -> Unit) {
    val catalog by produceState<Catalog?>(null) { value = container.catalog.await() }
    val sample = remember(catalog) {
        catalog?.let { c ->
            val k = Kasrazen(c, Profile(experience = Experience.SOME, equipment = setOf(Equip.PULLUP_BAR, Equip.TABLE), minutesPerSession = 40))
            val placed = k.testSlots().mapNotNull { s -> k.placementTest(s)?.let { t -> t.record(8); t.result() } }
            val state = k.createProgram(placed)
            k.nextSession(state, 0)
        }
    }
    var sheet by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Kz.colors.paper)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = Kz.s5),
            verticalArrangement = Arrangement.spacedBy(Kz.s7),
        ) {
            Header(dark, onToggleDark, catalog)
            TypeSection()
            ColorSection()
            KeysSection()
            HoldSection()
            NumbersSection()
            EffortSection()
            if (catalog != null && sample != null) {
                TodaySection(catalog!!, sample)
                PlayerSection(catalog!!, sample)
            }
            Column {
                SectionHead(code("KZN", 9), "Sheet")
                Spacer(Modifier.height(Kz.s4))
                KeyButton("Swap exercise", { sheet = true }, Modifier.fillMaxWidth())
            }
            Footer()
        }
        // Paper scrim under the status bar so content never collides with the clock.
        Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Kz.colors.paper))
        Sheet(sheet, { sheet = false }) {
            Label("Swap", "same level")
            Txt("Push-up alternatives", Kz.type.headline, Modifier.padding(vertical = Kz.s3))
            listOf("Knuckle Push-up" to "wrist-friendly", "Incline Push-up" to "easier", "Ring Push-up" to "needs rings").forEach { (n, why) ->
                Row(Modifier.fillMaxWidth().padding(vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
                    Txt(n, Kz.type.bodyStrong, Modifier.weight(1f)); Label(why)
                }
                Rule()
            }
            Spacer(Modifier.height(Kz.s4))
            KeyButton("Done", { sheet = false }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Header(dark: Boolean, onToggleDark: () -> Unit, catalog: Catalog?) {
    Column(Modifier.padding(top = Kz.s5)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Design sheet v0.1", modifier = Modifier.weight(1f))
            KeyButton(if (dark) "Paper" else "Graphite", onToggleDark, Modifier.width(118.dp), height = 40.dp)
        }
        Spacer(Modifier.height(Kz.s5))
        Txt("KASRA\nZEN", Kz.type.giant.copy(fontSize = Kz.type.giant.fontSize * 0.62f, lineHeight = Kz.type.giant.lineHeight * 0.62f))
        Label("Kasrat (کسرت) × kaizen (改善)", color = Kz.colors.ink)
        Spacer(Modifier.height(Kz.s3))
        Txt("Bodyweight training that moves when you do. One small step at a time, every exercise on its own path.", Kz.type.body, color = Kz.colors.inkSoft)
        Spacer(Modifier.height(Kz.s3))
        Label(catalog?.let { "${it.exercises.size} exercises" } ?: "loading catalog", catalog?.let { "${it.chains.size} ladders" } ?: "", "offline")
    }
}

@Composable
private fun TypeSection() = Column {
    SectionHead(code("KZN", 1), "Type")
    Spacer(Modifier.height(Kz.s4))
    Label("Archivo expanded black · display")
    Txt("Pull-up", Kz.type.display)
    Spacer(Modifier.height(Kz.s3))
    Label("Archivo 112 / 800 · headline")
    Txt("Front lever, tuck", Kz.type.headline)
    Spacer(Modifier.height(Kz.s3))
    Label("Archivo 400 · body")
    Txt("Squeeze glutes, ribs down. Straight line from head to heels. Breathe, don't hold your breath.", Kz.type.body)
    Spacer(Modifier.height(Kz.s3))
    Label("DM Mono 500 · labels")
    Label(code("EXR", 42), "Pull", "LV 7.3", "Intermediate", color = Kz.colors.ink)
}

@Composable
private fun ColorSection() = Column {
    SectionHead(code("KZN", 2), "Color")
    Spacer(Modifier.height(Kz.s4))
    val c = Kz.colors
    Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
        listOf("Paper" to c.paper, "Key" to c.key, "Edge" to c.keyEdge, "Ink" to c.ink, "Soft" to c.inkSoft).forEach { (n, col) -> Swatch(n, col, Modifier.weight(1f)) }
    }
    Spacer(Modifier.height(Kz.s3))
    Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
        listOf("Push" to c.push, "Pull" to c.pull, "Core" to c.core, "Legs" to c.legs, "Disc." to c.discipline).forEach { (n, col) -> Swatch(n, col, Modifier.weight(1f)) }
    }
    Spacer(Modifier.height(Kz.s3))
    Txt("Accents only mark what is active right now. Everything else is ink on paper.", Kz.type.body, color = Kz.colors.inkSoft)
}

@Composable
private fun Swatch(name: String, color: Color, modifier: Modifier) = Column(modifier) {
    Box(Modifier.fillMaxWidth().height(56.dp).background(color, RoundedCornerShape(10.dp)).border(1.dp, Kz.colors.ink.copy(alpha = 0.12f), RoundedCornerShape(10.dp)))
    Spacer(Modifier.height(Kz.s1))
    Label(name)
}

@Composable
private fun KeysSection() = Column {
    SectionHead(code("KZN", 3), "Keys")
    Spacer(Modifier.height(Kz.s4))
    Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
        KeyButton("Skip", {}, Modifier.weight(1f))
        KeyButton("Log set", {}, Modifier.weight(1f), accent = Kz.colors.push)
    }
    Spacer(Modifier.height(Kz.s5))
    var v by remember { mutableIntStateOf(8) }
    Label("Stepper")
    Spacer(Modifier.height(Kz.s2))
    Stepper(v, { v = it }, range = 0..50, unit = "reps")
}

@Composable
private fun HoldSection() = Column {
    SectionHead(code("KZN", 4), "Hold to confirm")
    Spacer(Modifier.height(Kz.s4))
    var n by remember { mutableIntStateOf(0) }
    HoldButton("Begin session", { n++ }, Modifier.fillMaxWidth())
    Spacer(Modifier.height(Kz.s3))
    Label("Held $n×", "let go early and it rewinds")
}

@Composable
private fun NumbersSection() = Column {
    SectionHead(code("KZN", 5), "Numbers")
    Spacer(Modifier.height(Kz.s4))
    var reps by remember { mutableIntStateOf(8) }
    Row(verticalAlignment = Alignment.Bottom) {
        Odometer(reps, Kz.type.giant)
        Txt("REPS", Kz.type.label, Modifier.padding(start = Kz.s2, bottom = 28.dp))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
        KeyButton("−1", { if (reps > 0) reps-- }, Modifier.weight(1f))
        KeyButton("+1", { reps++ }, Modifier.weight(1f))
        KeyButton("+10", { reps += 10 }, Modifier.weight(1f))
    }
    Spacer(Modifier.height(Kz.s5))
    Label("Sets"); Spacer(Modifier.height(Kz.s2)); SetDots(total = 4, done = 1)
    Spacer(Modifier.height(Kz.s4))
    Label("This week"); Spacer(Modifier.height(Kz.s2)); WeekDots(target = 4, done = 2)
}

@Composable
private fun EffortSection() = Column {
    SectionHead(code("KZN", 6), "How did that feel?")
    Spacer(Modifier.height(Kz.s4))
    var e by remember { mutableStateOf<Effort?>(Effort.SOLID) }
    EffortFaces(e, { e = it })
    Spacer(Modifier.height(Kz.s3))
    Txt(
        when (e) { Effort.EASY -> "Two or more left in the tank."; Effort.SOLID -> "Hard, one rep left at most."; Effort.MAX -> "Couldn't do another."; null -> "" },
        Kz.type.body, color = Kz.colors.inkSoft,
    )
}

@Composable
private fun TodaySection(catalog: Catalog, plan: SessionPlan) = Column {
    SectionHead(code("KZN", 7), "Today card")
    Spacer(Modifier.height(Kz.s4))
    Column(
        Modifier.fillMaxWidth().background(Kz.colors.key, RoundedCornerShape(22.dp)).border(1.dp, Kz.colors.ink.copy(alpha = 0.1f), RoundedCornerShape(22.dp)).padding(Kz.s5),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Session 01", "≈ ${plan.estMinutes} min", modifier = Modifier.weight(1f))
            WeekDots(3, 0)
        }
        Spacer(Modifier.height(Kz.s3))
        Txt("Full body,\nday one", Kz.type.display.copy(fontSize = Kz.type.display.fontSize * 0.8f, lineHeight = Kz.type.display.lineHeight * 0.8f))
        Spacer(Modifier.height(Kz.s3))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Kz.s2), verticalArrangement = Arrangement.spacedBy(Kz.s2)) {
            Chip("Calibration", accent = Kz.colors.push)
            Chip("${plan.items.size} exercises")
        }
        Spacer(Modifier.height(Kz.s4))
        plan.items.forEach { p ->
            val ex = catalog.ex(p.exerciseId)
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                FamilyMark(ex.family)
                Column(Modifier.weight(1f)) {
                    Txt(ex.name, Kz.type.bodyStrong, maxLines = 1)
                    Label(p.slot.name.replace('_', ' '), "LV ${"%.1f".format(ex.level)}")
                }
                Txt(target(p.sets, p.targets.firstOrNull() ?: 0, p.metric), Kz.type.mono)
            }
            Rule()
        }
        Spacer(Modifier.height(Kz.s5))
        HoldButton("Start", {}, Modifier.fillMaxWidth(), height = 64.dp)
    }
}

@Composable
private fun PlayerSection(catalog: Catalog, plan: SessionPlan) = Column {
    SectionHead(code("KZN", 8), "Player")
    Spacer(Modifier.height(Kz.s4))
    val item = plan.items.firstOrNull() ?: return@Column
    val ex = catalog.ex(item.exerciseId)
    var done by remember { mutableIntStateOf(0) }
    val f = feel
    Column(
        Modifier.fillMaxWidth().height(520.dp).background(Kz.colors.paper, RoundedCornerShape(22.dp)).border(1.dp, Kz.colors.ink.copy(alpha = 0.2f), RoundedCornerShape(22.dp))
            .clickable(remember { MutableInteractionSource() }, null) { done = (done + 1) % (item.sets + 1); f?.press() }
            .padding(Kz.s5),
    ) {
        Label(code("EXR", ex.step + 1), ex.family.name, "LV ${"%.1f".format(ex.level)}")
        Txt(ex.name, Kz.type.headline, Modifier.padding(top = Kz.s1))
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Odometer(item.targets.getOrElse(done.coerceAtMost(item.sets - 1)) { 0 }, Kz.type.giant)
                Txt(unit(item.metric), Kz.type.label)
            }
        }
        SetDots(item.sets, done)
        Spacer(Modifier.height(Kz.s3))
        ex.cues.take(2).forEach { Txt("— $it", Kz.type.body, color = Kz.colors.inkSoft) }
        Spacer(Modifier.height(Kz.s4))
        Label("Tap anywhere when the set is done", color = Kz.colors.ink)
    }
}

@Composable
private fun Footer() = Column(Modifier.padding(bottom = Kz.s7)) {
    Rule()
    Spacer(Modifier.height(Kz.s3))
    Label("Progressions: r/bodyweightfitness, u/shellerik")
    Label("Skill-tree idea: u/KNightNox")
    Label("Archivo · DM Mono — SIL Open Font License")
}

private fun target(sets: Int, t: Int, m: Metric) = when (m) {
    Metric.HOLD, Metric.HOLD_PER_SIDE -> "$sets × ${t}s"
    Metric.DISTANCE_TIME -> "${t}s bouts"
    else -> "$sets × $t"
}

private fun unit(m: Metric) = when (m) {
    Metric.HOLD -> "SECONDS"; Metric.HOLD_PER_SIDE -> "SECONDS / SIDE"; Metric.REPS_PER_SIDE -> "REPS / SIDE"
    Metric.DISTANCE_TIME -> "SECONDS"; Metric.ROUNDS -> "SECONDS / ROUND"; Metric.SKILL_ATTEMPTS -> "ATTEMPTS"; Metric.REPS -> "REPS"
}
