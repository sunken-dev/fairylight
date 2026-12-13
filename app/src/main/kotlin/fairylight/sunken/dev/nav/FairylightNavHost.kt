package fairylight.sunken.dev.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import fairylight.sunken.dev.AppContainer
import fairylight.sunken.dev.R
import fairylight.sunken.dev.haptics.VibratorReplyHaptics
import fairylight.sunken.dev.ui.guest.GuestHomeScreen
import fairylight.sunken.dev.ui.guest.GuestHomeViewModel
import fairylight.sunken.dev.ui.guest.Utf8Sealer
import fairylight.sunken.dev.ui.common.PlaceholderScreen
import fairylight.sunken.dev.ui.settings.SettingsScreen

@Composable
fun FairylightNavHost(start: Route, container: AppContainer) {
    val appContext = LocalContext.current.applicationContext
    val backStack = rememberNavBackStack(start)
    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<Route.Welcome> {
                PlaceholderScreen(stringResource(R.string.app_name), stringResource(R.string.action_next), showLogo = true) {
                    backStack.replaceAll(Route.GuestHome)
                }
            }
            entry<Route.Setup> {
                PlaceholderScreen(stringResource(R.string.settings_setup), stringResource(R.string.navigate_back)) {
                    backStack.removeLastOrNull()
                }
            }
            entry<Route.Practice> {
                PlaceholderScreen(stringResource(R.string.settings_practice), stringResource(R.string.navigate_back)) {
                    backStack.removeLastOrNull()
                }
            }
            entry<Route.GuestHome> {
                val vm = viewModel {
                    GuestHomeViewModel(
                        node = container.realNode,
                        tracker = container.realTracker,
                        sealer = Utf8Sealer,
                        saved = createSavedStateHandle(),
                        haptics = VibratorReplyHaptics(appContext),
                    )
                }
                val ui by vm.ui.collectAsStateWithLifecycle()
                GuestHomeScreen(
                    ui = ui,
                    practiceBanner = false,
                    onBulbTriggered = vm::onBulbTriggered,
                    onWristNumberSubmitted = vm::onWristNumberSubmitted,
                    onOpenSettings = { backStack.add(Route.Settings) },
                )
            }
            entry<Route.Settings> {
                SettingsScreen(
                    onBack = { backStack.removeLastOrNull() },
                    onPractice = { backStack.add(Route.Practice) },
                    onSetupGuide = { backStack.add(Route.Setup) },
                )
            }
        },
    )
}

/** Clears the back stack and shows [route], e.g. when a flow finishes. */
fun NavBackStack<NavKey>.replaceAll(route: Route) {
    clear()
    add(route)
}
