package fairylight.sunken.dev.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import fairylight.sunken.dev.AppContainer
import fairylight.sunken.dev.haptics.VibratorReplyHaptics
import fairylight.sunken.dev.ui.guest.GuestHomeScreen
import fairylight.sunken.dev.ui.guest.GuestHomeViewModel
import fairylight.sunken.dev.ui.guest.Utf8Sealer
import fairylight.sunken.dev.ui.practice.PracticeScreen
import fairylight.sunken.dev.ui.practice.TutorialStep
import fairylight.sunken.dev.ui.practice.settleTutorialStep
import kotlinx.coroutines.launch
import fairylight.sunken.dev.ui.setup.SetupBanner
import fairylight.sunken.dev.ui.setup.SetupRoute
import fairylight.sunken.dev.ui.setup.rememberSetupStatus
import fairylight.sunken.dev.ui.welcome.WelcomeScreen
import kotlinx.coroutines.flow.first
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
                WelcomeScreen(onStart = { backStack.add(Route.Setup) })
            }
            entry<Route.Setup> {
                val scope = rememberCoroutineScope()
                SetupRoute(container.setupChecker, container.settings) {
                    scope.launch {
                        container.settings.setSetupDone(true)
                        if (backStack.firstOrNull() == Route.Welcome) {
                            val tutorialDone = container.settings.tutorialDone.first()
                            backStack.replaceAll(if (tutorialDone) Route.GuestHome else Route.Practice)
                        } else {
                            backStack.removeLastOrNull()
                        }
                    }
                }
            }
            entry<Route.Practice> {
                val vm = viewModel {
                    val session = container.newPracticeSession()
                    GuestHomeViewModel(
                        node = session.guestNode,
                        tracker = session.tracker,
                        sealer = Utf8Sealer,
                        saved = null,
                        haptics = VibratorReplyHaptics(appContext),
                        closeables = listOf(session),
                    )
                }
                val ui by vm.ui.collectAsStateWithLifecycle()
                var step by rememberSaveable { mutableStateOf(TutorialStep.HOLD_BULB) }
                LaunchedEffect(ui, step) {
                    step = settleTutorialStep(step, ui)
                    if (step == TutorialStep.DONE) container.appScope.launch { container.settings.setTutorialDone(true) }
                }
                fun leave() {
                    if (backStack.size > 1) backStack.removeLastOrNull() else backStack.replaceAll(Route.GuestHome)
                }
                fun finish() {
                    container.appScope.launch { container.settings.setTutorialDone(true) }
                    leave()
                }
                PracticeScreen(
                    ui = ui,
                    step = step,
                    onBulbTriggered = vm::onBulbTriggered,
                    onWristNumberSubmitted = vm::onWristNumberSubmitted,
                    onNext = { step = step.next() },
                    onSkip = { finish() },
                    onFinish = { finish() },
                    onKeepPractising = { step = TutorialStep.SANDBOX },
                    onClose = { leave() },
                )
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
                val setup = rememberSetupStatus(container.setupChecker, container.settings)
                GuestHomeScreen(
                    ui = ui,
                    practiceBanner = false,
                    onBulbTriggered = vm::onBulbTriggered,
                    onWristNumberSubmitted = vm::onWristNumberSubmitted,
                    onOpenSettings = { backStack.add(Route.Settings) },
                    banner = { SetupBanner(setup.step, onFix = { backStack.add(Route.Setup) }) },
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
