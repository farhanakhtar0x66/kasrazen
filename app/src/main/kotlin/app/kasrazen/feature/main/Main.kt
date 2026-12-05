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

private val tabs = listOf("Today", "Fuel", "Path", "You")

/**
 * The app between sessions: four pages you swipe between, and an exercise page that opens over
 * them. Back closes the exercise page, then returns to Today.
 */
@Composable
fun Main(model: AppModel, dark: Boolean, onToggleDark: () -> Unit) {
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    // Exercise pages opened on top of each other (an alternative from a detail, and so on).
    val stack = remember { mutableStateListOf<String>() }
    val open: (String) -> Unit = { stack += it }
    var setup by remember { mutableStateOf(false) }
    var logging by remember { mutableStateOf<LogStart?>(null) }

    BackHandler(stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }
    BackHandler(stack.isEmpty() && pager.currentPage != 0) { scope.launch { pager.animateScrollToPage(0) } }

    Box(Modifier.fillMaxSize().background(Kz.colors.paper)) {
        Column(Modifier.fillMaxSize()) {
            Tabs(pager, model.today() + 1) { scope.launch { pager.animateScrollToPage(it) } }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 1) { page ->
                when (page) {
                    0 -> Home(model, open, onFuel = { scope.launch { pager.animateScrollToPage(1) } })
                    1 -> FuelPage(model) { logging = it }
                    2 -> PathPage(model, open)
                    else -> YouPage(model, dark, onToggleDark) { setup = true }
                }
            }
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

/** Mono tab labels with a bar under the current one that follows your finger. */
@Composable
private fun Tabs(pager: PagerState, day: Int, onTab: (Int) -> Unit) {
    val f = feel
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = Kz.s5).padding(top = Kz.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { i, name ->
            val near = 1f - abs(pager.currentPage + pager.currentPageOffsetFraction - i).coerceIn(0f, 1f)
            Column(
                Modifier
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { f?.tick(0.3f); onTab(i) }
                    .semantics { selected = pager.currentPage == i }
                    .padding(end = Kz.s5, top = Kz.s2, bottom = Kz.s2),
            ) {
                Txt(name.uppercase(), Kz.type.label.copy(fontSize = Kz.type.label.fontSize * 1.15f), color = Kz.colors.ink.copy(alpha = 0.4f + 0.6f * near))
                Box(
                    Modifier.padding(top = 5.dp).width(18.dp).height(2.dp)
                        .graphicsLayer { scaleX = near; alpha = near; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }
                        .background(Kz.colors.ink, RoundedCornerShape(50)),
                )
            }
        }
        Box(Modifier.weight(1f))
        Txt("DAY $day", Kz.type.label, color = Kz.colors.inkSoft)
    }
}
