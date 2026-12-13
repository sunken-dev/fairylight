package fairylight.sunken.dev.ui.practice

import androidx.lifecycle.ViewModel
import fairylight.sunken.dev.ui.guest.GuestUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The guide's position. Lives exactly as long as the practice session next to it: it
 * survives rotation, and a new practice world (e.g. after process death) starts the guide
 * from the beginning.
 */
class TutorialViewModel : ViewModel() {
    private val _step = MutableStateFlow(TutorialStep.HOLD_BULB)
    val step: StateFlow<TutorialStep> = _step.asStateFlow()

    fun next() = _step.update { it.next() }

    fun settle(ui: GuestUi) = _step.update { settleTutorialStep(it, ui) }

    fun keepPractising() {
        _step.value = TutorialStep.SANDBOX
    }
}
