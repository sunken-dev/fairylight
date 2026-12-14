package fairylight.sunken.dev.ui.team

import androidx.lifecycle.ViewModel
import fairylight.core.ZoneId
import fairylight.sunken.dev.team.TeamPracticeSession
import kotlinx.coroutines.flow.MutableStateFlow

/** Keeps the team practice world for as long as the practice screen exists, and ends it afterwards. */
class TeamPracticeHolder(val practice: TeamPracticeSession) : ViewModel(practice) {
    val zone = MutableStateFlow<ZoneId?>(null)
}
