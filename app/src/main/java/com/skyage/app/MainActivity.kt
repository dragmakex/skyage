package com.skyage.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.skyage.app.ui.AddFlightScreen
import com.skyage.app.ui.FlightDetailScreen
import com.skyage.app.ui.HomeScreen
import com.skyage.app.ui.LaunchReveal
import com.skyage.app.ui.VoyageScreen
import com.skyage.app.ui.theme.SkyageTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SkyageTheme {
                val vm: AppViewModel = viewModel()
                LaunchReveal { SkyageRoot(vm) }
            }
        }
    }
}

private sealed interface Screen {
    data object Home : Screen
    data object Add : Screen
    data class Detail(val key: String) : Screen
    data object Voyage : Screen
}

/** Rotation rebuilds the activity; the screen the user was on has to survive that. */
private val ScreenSaver = listSaver<Screen, String>(
    save = {
        when (it) {
            Screen.Home -> listOf("home")
            Screen.Add -> listOf("add")
            Screen.Voyage -> listOf("voyage")
            is Screen.Detail -> listOf("detail", it.key)
        }
    },
    restore = {
        when (it.firstOrNull()) {
            "add" -> Screen.Add
            "voyage" -> Screen.Voyage
            "detail" -> Screen.Detail(it.getOrElse(1) { "" })
            else -> Screen.Home
        }
    },
)

@Composable
private fun SkyageRoot(vm: AppViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var screen by rememberSaveable(stateSaver = ScreenSaver) { mutableStateOf<Screen>(Screen.Home) }

    // Keep the live snapshot fresh while the UI is on screen, and only then: a background poll
    // spends the day's anonymous requests on positions nobody is looking at. The gate is explicit
    // because a bare effect keeps ticking behind the launcher on any device that does not freeze
    // cached processes.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(state.ready, lifecycleOwner) {
        if (!state.ready) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // Coming back to a stale sheet asks for a snapshot straight away; the client's own
            // 60 s cache decides whether that costs a request.
            vm.refresh(force = false)
            while (true) {
                delay(vm.pollIntervalMs())
                vm.refresh(force = true)
            }
        }
    }

    BackHandler(enabled = screen != Screen.Home) { screen = Screen.Home }

    // One transition for every screen in the app: a screen opened from Home rises while Home sinks
    // a little behind it, and going back reverses the pair, so the direction always reads as where
    // the user went rather than as a page swap.
    AnimatedContent(
        targetState = screen,
        transitionSpec = {
            val depth = when {
                initialState is Screen.Home -> 1
                targetState is Screen.Home -> -1
                else -> 0
            }
            val enter = fadeIn(tween(240)) + slideInVertically(tween(300)) { it / 14 * depth }
            val exit = fadeOut(tween(160)) + slideOutVertically(tween(240)) { -it / 22 * depth }
            enter togetherWith exit
        },
        label = "screen",
    ) { current ->
        when (current) {
            Screen.Home -> HomeScreen(
                state = state,
                airports = vm.allAirports(),
                onAdd = { screen = Screen.Add },
                onOpen = { key -> screen = Screen.Detail(key) },
                onVoyage = { screen = Screen.Voyage },
                onRefresh = { vm.refresh(force = true) },
            )

            Screen.Voyage -> VoyageScreen(
                trips = state.trips,
                airports = vm.allAirports(),
                onBack = { screen = Screen.Home },
            )

            Screen.Add -> AddFlightScreen(
                state = state,
                onBack = { screen = Screen.Home },
                onSearchAirports = { vm.searchAirports(it) },
                onResolve = { vm.resolve(it) },
                onSave = { parsed, origin, dest, flightDate ->
                    val ok = vm.addFlight(parsed, origin, dest, flightDate)
                    if (ok) vm.refresh()
                    ok
                },
                onDismissMessage = { vm.dismissMessage() },
            )

            is Screen.Detail -> {
                val view = vm.viewFor(current.key)
                // A deleted flight can leave a stale detail on the stack; the navigation has to
                // move out of composition, not from inside the recomposition it is reacting to.
                if (view == null) {
                    LaunchedEffect(current.key) { screen = Screen.Home }
                } else {
                    FlightDetailScreen(
                        view = view,
                        airports = vm.allAirports(),
                        onBack = { screen = Screen.Home },
                        onRefresh = { vm.refresh(force = true) },
                        onDelete = {
                            vm.removeFlight(current.key)
                            screen = Screen.Home
                        },
                    )
                }
            }
        }
    }
}
