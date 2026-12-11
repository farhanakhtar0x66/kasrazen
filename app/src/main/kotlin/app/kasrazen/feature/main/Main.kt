package app.kasrazen.feature.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.feature.home.Home
import app.kasrazen.feature.path.ExerciseDetail
import app.kasrazen.feature.path.PathPage
import app.kasrazen.feature.you.YouPage
import app.kasrazen.feature.you.Setup
import app.kasrazen.feature.fuel.FuelPage
import app.kasrazen.feature.fuel.LogFlow
import app.kasrazen.feature.fuel.LogStart
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import app.kasrazen.feel.feel
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.tween
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.Icon

private val tabs = listOf("Today" to Ico.TODAY, "Fuel" to Ico.FUEL, "Path" to Ico.PATH, "You" to Ico.YOU)

/**
 * The app between sessions: four destinations on a Material navigation bar (sign black, the current one on a yellow
 * pill), and an exercise page that opens over them. Back closes the exercise page, then returns to Today.
 */
@Composable
fun Main(model: AppModel, dark: Boolean, onToggleDark: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // Exercise pages opened on top of each other (an alternative from a detail, and so on).
    val stack = remember { mutableStateListOf<String>() }
    val open: (String) -> Unit = { stack += it }
    var setup by remember { mutableStateOf(false) }
    var logging by remember { mutableStateOf<LogStart?>(null) }

    BackHandler(stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }
    BackHandler(stack.isEmpty() && tab != 0) { tab = 0 }

    Box(Modifier.fillMaxSize().background(Kz.colors.paper)) {
        Column(Modifier.fillMaxSize()) {
            // The bar below owns the navigation-bar inset, so pages pad for the status bar only.
            Box(Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.navigationBars)) {
                // Material fade-through between destinations.
                AnimatedContent(tab, transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(90)) }, label = "tab") { page ->
                    when (page) {
                        0 -> Home(model, open, onFuel = { tab = 1 })
                        1 -> FuelPage(model) { logging = it }
                        2 -> PathPage(model, open)
                        else -> YouPage(model, dark, onToggleDark) { setup = true }
                    }
                }
            }
            NavBar(tab) { tab = it }
        }
        AnimatedContent(
            stack.lastOrNull(),
            transitionSpec = {
                val forward = (targetState != null && initialState == null) || stack.size > 1
                (slideInHorizontally { if (forward) it / 4 else -it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { if (forward) -it / 4 else it / 4 } + fadeOut())
            },
            label = "detail",
        ) { id ->
            if (id != null) ExerciseDetail(model, id, onClose = { stack.clear() }, onBack = { stack.removeAt(stack.lastIndex) }, onOpen = open)
        }
        AnimatedContent(logging, transitionSpec = { (slideInVertically { it / 6 } + fadeIn()) togetherWith (slideOutVertically { it / 6 } + fadeOut()) }, label = "log") { start ->
            if (start != null) LogFlow(model, start) { logging = null }
        }
        AnimatedContent(setup, transitionSpec = { (slideInVertically { it / 6 } + fadeIn()) togetherWith (slideOutVertically { it / 6 } + fadeOut()) }, label = "setup") { on ->
            if (on) Setup(model) { setup = false }
        }
    }
}

/** Material navigation bar in sign black; the current destination sits on a sign-yellow pill. */
@Composable
private fun NavBar(current: Int, onTab: (Int) -> Unit) {
    val c = Kz.colors
    val f = feel
    NavigationBar(containerColor = c.key, contentColor = c.ink, tonalElevation = 0.dp) {
        tabs.forEachIndexed { i, (name, icon) ->
            NavigationBarItem(
                selected = current == i,
                onClick = { if (current != i) f?.tick(0.3f); onTab(i) },
                icon = { Icon(icon, tint = if (current == i) c.onBand else c.inkSoft) },
                label = { Txt(name, Kz.type.label, color = if (current == i) c.ink else c.inkSoft) },
                colors = NavigationBarItemDefaults.colors(indicatorColor = c.band),
            )
        }
    }
}
