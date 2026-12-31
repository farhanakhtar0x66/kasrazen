package app.kasrazen.feature.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.kasrazen.AppModel
import app.kasrazen.feature.fuel.FuelPage
import app.kasrazen.feature.fuel.LogFlow
import app.kasrazen.feature.fuel.LogStart
import app.kasrazen.feature.home.Home
import app.kasrazen.feature.path.ExerciseDetail
import app.kasrazen.feature.you.SettingsPage
import app.kasrazen.feature.you.Setup
import app.kasrazen.feature.you.YouPage
import app.kasrazen.ui.theme.Kz

/**
 * The app between workouts: Home, and the pages it leads to. Exercise pages, logging food and the setup open over
 * them. Back closes what's on top, then returns towards Home.
 */
@Composable
fun Main(model: AppModel) {
    var page by rememberSaveable { mutableStateOf(Page.HOME) }
    // Exercise pages opened on top of each other (an alternative from a detail, and so on).
    val stack = remember { mutableStateListOf<String>() }
    val open: (String) -> Unit = { stack += it }
    var setup by remember { mutableStateOf(false) }
    var logging by remember { mutableStateOf<LogStart?>(null) }
    val still = Kz.reduceMotion
    val back = { page = if (page == Page.SETTINGS) Page.YOU else Page.HOME }

    BackHandler(stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }
    BackHandler(stack.isEmpty() && page != Page.HOME) { back() }

    fun over(forward: Boolean): ContentTransform {
        if (still) return EnterTransition.None togetherWith ExitTransition.None
        // Pages slide over the one they came from, and back off it.
        val slide = tween<androidx.compose.ui.unit.IntOffset>(320, easing = CubicBezierEasing(.2f, .9f, .3f, 1f))
        return if (forward) (slideInHorizontally(slide) { it } togetherWith slideOutHorizontally(slide) { -it / 4 })
        else (slideInHorizontally(slide) { -it / 4 } togetherWith slideOutHorizontally(slide) { it }).apply { targetContentZIndex = -1f }
    }

    Box(Modifier.fillMaxSize().background(Kz.colors.paper)) {
        // What's under an open page is out of reach, for touch and for screen readers.
        val covered = stack.isNotEmpty() || logging != null || setup
        AnimatedContent(page, if (covered) Modifier.clearAndSetSemantics {} else Modifier, transitionSpec = { over(targetState > initialState) }, label = "page") { p ->
            when (p) {
                Page.HOME -> Home(model, open, onFuel = { page = Page.FOOD }, onYou = { page = Page.YOU })
                Page.FOOD -> FuelPage(model, back) { logging = it }
                Page.YOU -> YouPage(model, back, onSettings = { page = Page.SETTINGS }, onFood = { page = Page.FOOD }, onOpen = open)
                Page.SETTINGS -> SettingsPage(model, back) { setup = true }
            }
        }
        AnimatedContent(stack.lastOrNull() to stack.size, transitionSpec = { over(targetState.second > initialState.second) }, label = "exercise") { (id, _) ->
            if (id != null) Cover { ExerciseDetail(model, id, onBack = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }, onOpen = open) }
        }
        val up: AnimatedContentTransitionScope<*>.() -> ContentTransform = {
            if (still) EnterTransition.None togetherWith ExitTransition.None
            else (slideInVertically(tween(300)) { it / 5 } + fadeIn(tween(200))) togetherWith (slideOutVertically(tween(240)) { it / 5 } + fadeOut(tween(180)))
        }
        AnimatedContent(logging, transitionSpec = up, label = "log") { start -> if (start != null) Cover { LogFlow(model, start) { logging = null } } }
        AnimatedContent(setup, transitionSpec = up, label = "setup") { on -> if (on) Cover { Setup(model) { setup = false } } }
    }
}

/** Takes every touch, so none reach the page underneath. */
@Composable
private fun Cover(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) { content() }

private enum class Page { HOME, FOOD, YOU, SETTINGS }
