package app.kasrazen

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kasrazen.engine.model.Body
import app.kasrazen.feature.figure.LocalBody
import app.kasrazen.feature.main.Main
import app.kasrazen.feature.onboarding.Onboarding
import app.kasrazen.feature.session.Player
import app.kasrazen.feature.session.Summary
import app.kasrazen.feel.LocalFeel
import app.kasrazen.ui.theme.KasrazenTheme
import app.kasrazen.ui.theme.Kz

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as KasrazenApp).container
        setContent {
            val model: AppModel = viewModel(factory = AppModel.Factory(container))
            val system = isSystemInDarkTheme()
            val dark = model.ui == Ui.Loading || (model.dark ?: system)
            // Status/nav bar icons follow the in-app theme, not just the system one.
            val cover = remember { mutableStateOf(true) }
            val darkBars = dark || (model.ui == Ui.Onboarding && cover.value)
            LaunchedEffect(darkBars) {
                val t = android.graphics.Color.TRANSPARENT
                val style = if (darkBars) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            KasrazenTheme(dark = dark) {
                CompositionLocalProvider(LocalFeel provides container.feel, app.kasrazen.feel.LocalVoice provides container.voice,
                    LocalBody provides (model.saved.profile?.body ?: Body())) {
                    Box(Modifier.fillMaxSize().background(Kz.colors.paper)) {
                        when (val ui = model.ui) {
                            Ui.Loading -> Unit
                            Ui.Onboarding -> Onboarding(model) { cover.value = it }
                            Ui.Home -> Main(model, dark) { model.toggleDark(system) }
                            is Ui.Session -> Player(model, ui.run)
                            is Ui.Summary -> Summary(model, ui)
                        }
                    }
                }
            }
        }
    }
}
