package io.github.matu6968.libresposed

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.matu6968.libresposed.ui.AppSection
import io.github.matu6968.libresposed.ui.HexKeypadController
import io.github.matu6968.libresposed.ui.LocalHexKeypad
import io.github.matu6968.libresposed.ui.HomeScreen
import io.github.matu6968.libresposed.ui.LibresposedScaffold
import io.github.matu6968.libresposed.ui.SettingsScreen
import io.github.matu6968.libresposed.ui.theme.LibresposedTheme
import io.github.matu6968.libresposed.utils.AppSettings
import io.github.matu6968.libresposed.utils.ModuleSnapshot
import io.github.matu6968.libresposed.utils.ModuleStatus
import io.github.matu6968.libresposed.utils.RootPermissionRequester
import io.github.matu6968.libresposed.utils.TileRequester
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
class InstructionsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        AppSettings.apply(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        RootPermissionRequester.requestRootAccess()
        setContent {
            LibresposedTheme {
                val scope = rememberCoroutineScope()
                val snackbarHostState = remember { SnackbarHostState() }
                var section by rememberSaveable { mutableStateOf(AppSection.Home) }
                var snapshot by rememberSaveable(stateSaver = ModuleSnapshot.Saver) { mutableStateOf(ModuleSnapshot()) }
                var refresh by remember { mutableIntStateOf(0) }
                val lifecycleOwner = LocalLifecycleOwner.current

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            refresh++
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                LaunchedEffect(refresh) {
                    snapshot = ModuleStatus.load(this@InstructionsActivity)
                }

                val onSection: (AppSection) -> Unit = {
                    section = it
                    // Settings rows depend on state that can change while the app stays in front
                    // (e.g. the QS tile being added from the panel), so refresh when it's opened.
                    if (it == AppSection.Settings) {
                        refresh++
                    }
                }
                val tileAddedMessage = stringResource(R.string.tile_added)
                // One long-running collector rather than an effect keyed on the value: consuming the
                // event changes the value, which would restart a keyed effect and cancel the
                // snackbar it is showing.
                LaunchedEffect(Unit) {
                    TileRequester.tileAddedEvents.collect { added ->
                        if (added) {
                            TileRequester.consumeTileAdded()
                            refresh++  // hides the "Add tile" row
                            snackbarHostState.showSnackbar(tileAddedMessage)
                        }
                    }
                }
                val keypad = remember { HexKeypadController() }
                CompositionLocalProvider(LocalHexKeypad provides keypad) {
                    LibresposedScaffold(section, onSection, snackbarHostState) { padding ->
                        when (section) {
                            AppSection.Home -> HomeScreen(
                                snapshot = snapshot,
                                onSnapshot = { snapshot = it },
                                reload = { ModuleStatus.load(this@InstructionsActivity) },
                                snackbarHostState = snackbarHostState,
                                // The bottom bar's space is already in `padding`; consume it so the
                                // screens' imePadding() only adds what the keyboard covers beyond it.
                                modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                            )
                            AppSection.Settings -> SettingsScreen(
                                snapshot = snapshot,
                                onChanged = { scope.launch { snapshot = ModuleStatus.load(this@InstructionsActivity) } },
                                // The bottom bar's space is already in `padding`; consume it so the
                                // screens' imePadding() only adds what the keyboard covers beyond it.
                                modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                            )
                        }
                    }
                }
            }
        }
    }
}
