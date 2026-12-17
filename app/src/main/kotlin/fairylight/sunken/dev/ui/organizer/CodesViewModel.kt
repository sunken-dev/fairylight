package fairylight.sunken.dev.ui.organizer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.event.EventMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Tonight's team code (null while this phone is no team phone); a new version is made in [writes], the app's scope. */
class CodesViewModel(
    mode: StateFlow<EventMode>,
    private val newTeamVersion: suspend () -> Unit,
    private val writes: CoroutineScope,
) : ViewModel() {
    val team: StateFlow<TeamCode?> = mode.map { (it as? EventMode.Team)?.team }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), (mode.value as? EventMode.Team)?.team)

    fun newVersion() {
        writes.launch { newTeamVersion() }
    }
}
