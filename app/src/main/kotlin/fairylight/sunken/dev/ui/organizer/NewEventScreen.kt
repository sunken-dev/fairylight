package fairylight.sunken.dev.ui.organizer

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import fairylight.sunken.dev.ui.common.StepProgress
import fairylight.sunken.dev.ui.common.BigButton
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import fairylight.sunken.dev.ui.common.screenTitle
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.Slider
import kotlin.math.roundToInt
import fairylight.sunken.dev.ui.common.StickyBar
import fairylight.sunken.dev.ui.common.ChoiceChips
import fairylight.sunken.dev.ui.common.SectionHeader
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.remember
import androidx.compose.material3.SelectableDates
import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import fairylight.core.event.EventInfo
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import fairylight.core.event.GuestIdentity
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import fairylight.sunken.dev.ui.common.liveArea
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fairylight.sunken.dev.R
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.WeekFields

/** The pages of the "New event" guide, in order. */
private enum class NewEventStep(val title: Int) {
    EVENT(R.string.organizer_step_event),
    ZONES(R.string.organizer_step_zones),
    TEAM(R.string.organizer_step_team),
}

/** The step where a problem is solved; null for one that belongs to creating itself. */
private val NewEventError.step: NewEventStep?
    get() = when (this) {
        NewEventError.NAME_MISSING, NewEventError.NAME_TOO_LONG, NewEventError.END_IN_PAST, NewEventError.TOO_LONG -> NewEventStep.EVENT
        NewEventError.NO_ZONES -> NewEventStep.ZONES
        NewEventError.NO_SCREEN_LOCK, NewEventError.NOT_SAVED -> null
    }

/** A part of a step a problem can lead to: brought into view and focused, so a screen reader says it. */
private class Target {
    val area = BringIntoViewRequester()
    val focus = FocusRequester()
}

/**
 * A guide in three steps: the event, its zones, how the team works. "Next" stays on a step with a
 * problem; swiping does not, so "Create event" on the last step turns back to the first problem.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewEventScreen(
    viewModel: NewEventViewModel,
    deviceSecure: () -> Boolean,
    onCreated: () -> Unit,
    onBack: () -> Unit,
    keyboardOpen: Boolean = WindowInsets.isImeVisible,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val created by viewModel.created.collectAsStateWithLifecycle()
    LaunchedEffect(created) { if (created) onCreated() }
    val steps = NewEventStep.entries
    val pager = rememberPagerState { steps.size }
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val focusManager = LocalFocusManager.current
    suspend fun showPage(page: Int) = if (reducedMotion) pager.scrollToPage(page) else pager.animateScrollToPage(page)
    val turnTo = { page: Int ->
        focusManager.clearFocus()
        scope.launch { showPage(page) }
        Unit
    }
    // The step a swipe ended on, so the bar does not change mid-drag.
    val step = steps[pager.settledPage.coerceIn(steps.indices)]

    var zoneInput by rememberSaveable { mutableStateOf("") }
    var zoneProblem by rememberSaveable { mutableStateOf<ZoneProblem?>(null) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    // Problems show from a step on once "Next" or "Create event" was tapped there; -1: nowhere yet.
    var tried by rememberSaveable { mutableIntStateOf(-1) }
    var failedTaps by remember { mutableIntStateOf(0) }
    val nameTarget = remember { Target() }
    val endTarget = remember { Target() }
    val zonesTarget = remember { Target() }
    fun shown(vararg errors: NewEventError) = state.errors.firstOrNull { it in errors && (it.step ?: NewEventStep.TEAM).ordinal <= tried }
    // A tap that fails turns to the first problem and moves the focus there.
    LaunchedEffect(failedTaps) {
        if (failedTaps == 0) return@LaunchedEffect
        val errors = viewModel.state.value.errors
        val target = when {
            NewEventError.NAME_MISSING in errors || NewEventError.NAME_TOO_LONG in errors -> nameTarget
            NewEventError.END_IN_PAST in errors || NewEventError.TOO_LONG in errors -> endTarget
            NewEventError.NO_ZONES in errors -> zonesTarget
            else -> return@LaunchedEffect
        }
        val page = (if (target === zonesTarget) NewEventStep.ZONES else NewEventStep.EVENT).ordinal
        if (pager.currentPage != page) showPage(page)
        target.area.bringIntoView()
        target.focus.requestFocus()
    }
    val addZone = {
        zoneProblem = viewModel.addZone(zoneInput)
        if (zoneProblem == null) zoneInput = ""
    }
    // A zone typed but not added counts too; false when it cannot be added.
    val takeTypedZone = {
        if (zoneInput.isNotBlank()) addZone()
        zoneProblem == null || zoneInput.isBlank()
    }
    val next: () -> Unit = {
        tried = maxOf(tried, step.ordinal)
        if (step != NewEventStep.ZONES || takeTypedZone()) {
            if (viewModel.state.value.errors.any { it.step == step }) failedTaps++ else turnTo(step.ordinal + 1)
        }
    }
    val create: () -> Unit = {
        tried = steps.lastIndex
        if (takeTypedZone()) {
            viewModel.create(deviceSecure())
            failedTaps++
        } else {
            turnTo(NewEventStep.ZONES.ordinal)
        }
    }
    val back = { if (step.ordinal > 0) turnTo(step.ordinal - 1) else onBack() }
    BackHandler(enabled = step.ordinal > 0) { back() }
    val zone = ZoneId.systemDefault()
    val end = Instant.ofEpochMilli(state.endMillis).atZone(zone)
    val window = LocalWindowInfo.current.containerDpSize
    // A phone held sideways: the question and the step count move into the title row, to leave height for the step.
    val low = window.width > window.height && window.height < 480.dp

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            val progress = @Composable { modifier: Modifier ->
                StepProgress(
                    pager,
                    dots = steps.size,
                    done = { it <= pager.currentPage },
                    count = stringResource(R.string.setup_step_of, step.ordinal + 1, steps.size),
                    title = stringResource(step.title),
                    onTurn = turnTo,
                    modifier = modifier,
                )
            }
            // The keyboard leaves so little height on a low screen that the title row would cover the field.
            if (!(low && keyboardOpen)) Column {
                CenterAlignedTopAppBar(
                    colors = transparentBarColors(),
                    modifier = Modifier.screenTitle(stringResource(R.string.organizer_new_event)),
                    title = { Text(stringResource(if (low) step.title else R.string.organizer_new_event)) },
                    navigationIcon = {
                        IconButton(onClick = back) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                        }
                    },
                    actions = { if (low) progress(Modifier.padding(horizontal = 16.dp)) },
                )
                if (!low) progress(Modifier.padding(horizontal = 16.dp))
            }
        },
        bottomBar = {
            val createErrorText = shown(NewEventError.NO_SCREEN_LOCK, NewEventError.NOT_SAVED)?.let { errorText(it) }
            // Held sideways the keyboard leaves no room for the bar as well.
            StickyBar(aboveKeyboard = window.height > window.width) {
                // The problem's live region is there from the start, so its first problem is announced too.
                Column(Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().liveArea()) {
                        if (createErrorText != null) {
                            Text(
                                createErrorText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            )
                        }
                    }
                    if (step == steps.last()) {
                        BigButton(stringResource(R.string.organizer_create), create)
                    } else {
                        BigButton(stringResource(R.string.action_next), next)
                    }
                }
            }
        },
    ) { padding ->
        HorizontalPager(pager, Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) { page ->
            Column(
                Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (!low) Text(stringResource(steps[page].title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                when (steps[page]) {
                    NewEventStep.EVENT -> EventStep(
                        state = state,
                        viewModel = viewModel,
                        end = end,
                        nameError = shown(NewEventError.NAME_MISSING, NewEventError.NAME_TOO_LONG)?.let { errorText(it) },
                        endError = shown(NewEventError.END_IN_PAST, NewEventError.TOO_LONG)?.let { errorText(it) },
                        nameTarget = nameTarget,
                        endTarget = endTarget,
                        onPickDate = { pickDate = true },
                        onPickTime = { pickTime = true },
                    )
                    NewEventStep.ZONES -> ZonesStep(
                        state = state,
                        viewModel = viewModel,
                        input = zoneInput,
                        onInput = {
                            zoneInput = it.take(EventInfo.MAX_NEW_ZONE_LENGTH)
                            zoneProblem = null
                        },
                        onAdd = addZone,
                        problem = zoneProblem?.let { zoneProblemText(it) } ?: shown(NewEventError.NO_ZONES)?.let { errorText(it) },
                        target = zonesTarget,
                    )
                    NewEventStep.TEAM -> TeamStep(state, viewModel)
                }
            }
        }
    }

    if (pickDate) {
        val range = remember { viewModel.endDates(zone) }
        val sideways = window.width > window.height
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = end.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            yearRange = range.start.year..range.endInclusive.year,
            // Only today up to a month ahead can be picked, so there is nothing to refuse later.
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate() in range

                override fun isSelectableYear(year: Int): Boolean = year in range.start.year..range.endInclusive.year
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { utc ->
                        val date = Instant.ofEpochMilli(utc).atZone(ZoneOffset.UTC).toLocalDate()
                        viewModel.setEnd(date.atTime(end.toLocalTime()).atZone(zone).toInstant().toEpochMilli())
                    }
                    pickDate = false
                }) { Text(stringResource(R.string.organizer_ok)) }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        ) {
            // Scrolls where the dialog is lower than the calendar (held sideways), so no week hides under the buttons.
            val scroll = rememberScrollState()
            if (sideways) {
                // Held sideways the calendar goes without the big title and date, and opens scrolled to the
                // chosen week. Typing the date waits for a tap, so no keyboard covers the dialog by itself.
                val firstDayOfWeek = WeekFields.of(LocalConfiguration.current.locales[0]).firstDayOfWeek
                val weekHeight = with(LocalDensity.current) { CalendarWeekHeight.roundToPx() }
                LaunchedEffect(scroll.maxValue) {
                    if (scroll.maxValue == 0 || scroll.value != 0) return@LaunchedEffect
                    val day = dateState.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: end.toLocalDate()
                    val cell = (day.withDayOfMonth(1).dayOfWeek.value - firstDayOfWeek.value + 7) % 7 + day.dayOfMonth - 1
                    // The month grid closes the content and always holds six weeks. Scrolls only as far as the
                    // chosen week needs, so the month and the weekdays stay in view whenever they fit beside it.
                    val weekBottom = scroll.maxValue + scroll.viewportSize - (CalendarWeeks - 1 - cell / 7) * weekHeight
                    scroll.scrollTo((weekBottom - scroll.viewportSize).coerceIn(0, scroll.maxValue))
                }
                DatePicker(state = dateState, modifier = Modifier.verticalScroll(scroll), title = null, headline = null, focusRequester = null)
            } else {
                DatePicker(state = dateState, modifier = Modifier.verticalScroll(scroll))
            }
        }
    }

    if (pickTime) {
        val timeState = rememberTimePickerState(initialHour = end.hour, initialMinute = end.minute, is24Hour = true)
        // Material's time picker dialog: as wide as the clock beside the time needs when held sideways.
        TimePickerDialog(
            onDismissRequest = { pickTime = false },
            title = { Text(stringResource(R.string.organizer_end)) },
            confirmButton = {
                TextButton(onClick = {
                    val time = LocalTime.of(timeState.hour, timeState.minute)
                    viewModel.setEnd(end.toLocalDate().atTime(time).atZone(zone).toInstant().toEpochMilli())
                    pickTime = false
                }) { Text(stringResource(R.string.organizer_ok)) }
            },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        ) { TimePicker(state = timeState) }
    }
}

/** A heading with its [hint] right below and the [content] they are about. */
@Composable
private fun Section(title: String, hint: @Composable () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            SectionHeader(title)
            hint()
        }
        content()
    }
}

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
private fun EventStep(
    state: NewEventState,
    viewModel: NewEventViewModel,
    end: ZonedDateTime,
    nameError: String?,
    endError: String?,
    nameTarget: Target,
    endTarget: Target,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit,
) {
    OutlinedTextField(
        value = state.name,
        onValueChange = viewModel::setName,
        label = { Text(stringResource(R.string.organizer_name)) },
        isError = nameError != null,
        supportingText = nameError?.let { { Text(it) } },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().bringIntoViewRequester(nameTarget.area).focusRequester(nameTarget.focus),
    )
    Section(
        stringResource(R.string.organizer_end),
        hint = { Hint(pluralStringResource(R.plurals.organizer_expiry, EXPIRY_HOURS, EXPIRY_HOURS)) },
        modifier = Modifier.bringIntoViewRequester(endTarget.area),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onPickDate,
                // Focusable also by touch, so a failed tap can move the focus here.
                modifier = Modifier.focusRequester(endTarget.focus).focusProperties { canFocus = true }.semantics { if (endError != null) error(endError) },
            ) {
                Text(end.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))
            }
            OutlinedButton(onClick = onPickTime) { Text(end.format(fairylight.sunken.dev.ui.team.CLOCK_24H)) }
        }
        if (endError != null) Text(endError, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
    // Both can be on. At least one stays on: the last one keeps its selected look, and switching it off only says so.
    var triedNoIdentity by rememberSaveable { mutableStateOf(false) }
    val pickIdentity = { identity: GuestIdentity? ->
        triedNoIdentity = identity == null
        identity?.let(viewModel::setIdentity)
    }
    Section(
        stringResource(R.string.organizer_identity),
        hint = {
            Hint(
                stringResource(if (triedNoIdentity) R.string.organizer_identity_one_on else R.string.organizer_identity_hint),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        },
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val name = state.identity.allowsName
            val number = state.identity.allowsNumber
            IdentityChip(stringResource(R.string.identity_name), name) { pickIdentity(GuestIdentity.of(name = !name, number = number)) }
            IdentityChip(stringResource(R.string.identity_wrist_number), number) { pickIdentity(GuestIdentity.of(name = name, number = !number)) }
        }
    }
}

@Composable
private fun IdentityChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (selected) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
    )
}

/** The help point comes first: with many zones it would be out of sight below them. */
@Composable
private fun ZonesStep(state: NewEventState, viewModel: NewEventViewModel, input: String, onInput: (String) -> Unit, onAdd: () -> Unit, problem: String?, target: Target) {
    Section(stringResource(R.string.organizer_help_point), hint = { Hint(stringResource(R.string.organizer_help_point_hint)) }) {
        HelpPointField(state.zones, state.helpPoint, viewModel::setHelpPoint)
    }
    Column {
        SectionHeader(stringResource(R.string.organizer_zones))
        // The input sits above the list, so adding zones never moves it.
        Row(Modifier.bringIntoViewRequester(target.area), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = onInput,
                label = { Text(stringResource(R.string.organizer_add_zone)) },
                isError = problem != null,
                supportingText = {
                    Text(problem ?: pluralStringResource(R.plurals.organizer_zone_count, EventInfo.MAX_NEW_ZONE_LENGTH, state.zones.size, EventInfo.MAX_NEW_ZONES, EventInfo.MAX_NEW_ZONE_LENGTH))
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onAdd() }),
                modifier = Modifier.weight(1f).focusRequester(target.focus),
            )
            Button(onClick = onAdd, enabled = state.zones.size < EventInfo.MAX_NEW_ZONES, modifier = Modifier.padding(top = 12.dp)) { Text(stringResource(R.string.organizer_add)) }
        }
        Spacer(Modifier.height(8.dp))
        state.zones.forEach { zone ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(zone, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { viewModel.removeZone(zone) }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.organizer_remove_zone, zone))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HelpPointField(zones: List<String>, helpPoint: String?, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val none = stringResource(R.string.organizer_help_point_none)
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = helpPoint ?: none,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (zones + null).forEach { zone ->
                DropdownMenuItem(
                    text = { Text(zone ?: none) },
                    onClick = {
                        open = false
                        onSelect(zone)
                    },
                )
            }
        }
    }
}

@Composable
private fun TeamStep(state: NewEventState, viewModel: NewEventViewModel) {
    Section(stringResource(R.string.organizer_ring), hint = { Hint(stringResource(state.ring.hint)) }) {
        RingChoice(state.ring, viewModel::setRing)
    }
    SwitchRow(R.string.organizer_public_alerts, R.string.organizer_public_alerts_hint, state.publicAlerts, viewModel::setPublicAlerts)
    SwitchRow(R.string.organizer_team_chat, R.string.organizer_team_chat_hint, state.teamChat, viewModel::setTeamChat)
    SwitchRow(R.string.organizer_missing_persons, R.string.organizer_missing_persons_hint, state.missingPersons, viewModel::setMissingPersons)
    var more by rememberSaveable { mutableStateOf(false) }
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { more = !more }.semantics {
                if (more) collapse { more = false; true } else expand { more = true; true }
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.organizer_more), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            Icon(if (more) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
    if (more) MoreOptions(state, viewModel)
}

private val AlertRing.label: Int
    get() = when (this) {
        AlertRing.SILENT -> R.string.organizer_ring_silent
        AlertRing.PERSONAL -> R.string.organizer_ring_personal
        AlertRing.LOUD -> R.string.organizer_ring_loud
    }

private val AlertRing.hint: Int
    get() = when (this) {
        AlertRing.SILENT -> R.string.organizer_ring_silent_hint
        AlertRing.PERSONAL -> R.string.organizer_ring_personal_hint
        AlertRing.LOUD -> R.string.organizer_ring_loud_hint
    }

/** One bar of three; with large text, where the bar would break the words, pills that wrap. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RingChoice(ring: AlertRing, onSelect: (AlertRing) -> Unit) {
    if (LocalDensity.current.fontScale > 1.1f) {
        ChoiceChips(AlertRing.entries, ring, label = { stringResource(it.label) }, onSelect = onSelect)
        return
    }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        AlertRing.entries.forEachIndexed { index, choice ->
            SegmentedButton(
                selected = choice == ring,
                onClick = { onSelect(choice) },
                shape = SegmentedButtonDefaults.itemShape(index, AlertRing.entries.size),
                icon = {},
            ) { Text(stringResource(choice.label)) }
        }
    }
}

@Composable
private fun SwitchRow(title: Int, hint: Int, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f).alpha(if (enabled) 1f else 0.38f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Hint(stringResource(hint))
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

@Composable
private fun MoreOptions(state: NewEventState, viewModel: NewEventViewModel) {
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) { view.bringIntoView() }
    Column(Modifier.bringIntoViewRequester(view), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        SwitchRow(R.string.organizer_reporter_zone, R.string.organizer_reporter_zone_hint, state.reporterPicksZone, viewModel::setReporterPicksZone)
        // Greyed out while alerts are silent: there is no sound to choose then.
        SwitchRow(
            R.string.organizer_default_alarm_sound, R.string.organizer_default_alarm_sound_hint,
            checked = state.defaultAlarmSound && !state.silentAlarms, onChange = viewModel::setDefaultAlarmSound, enabled = !state.silentAlarms,
        )
        Column {
            Text(pluralStringResource(R.plurals.organizer_heartbeat, state.heartbeatMinutes, state.heartbeatMinutes), style = MaterialTheme.typography.titleMedium)
            Hint(stringResource(R.string.organizer_heartbeat_hint))
            val range = EventInfo.HEARTBEAT_MINUTES
            val name = stringResource(R.string.history_network)
            val value = pluralStringResource(R.plurals.organizer_heartbeat_value, state.heartbeatMinutes, state.heartbeatMinutes)
            Slider(
                modifier = Modifier.semantics {
                    contentDescription = name
                    stateDescription = value
                },
                value = state.heartbeatMinutes.toFloat(),
                onValueChange = { viewModel.setHeartbeatMinutes(it.roundToInt()) },
                valueRange = range.first.toFloat()..range.last.toFloat(),
                steps = range.last - range.first - 1,
            )
        }
    }
}

fun identityLabel(identity: GuestIdentity): Int = when (identity) {
    GuestIdentity.WRIST_NUMBER -> R.string.identity_wrist_number
    GuestIdentity.NAME -> R.string.identity_name
    GuestIdentity.NAME_OR_NUMBER -> R.string.identity_name_or_number
}

@Composable
private fun errorText(error: NewEventError): String = when (error) {
    NewEventError.NAME_MISSING -> stringResource(R.string.organizer_error_name)
    NewEventError.NAME_TOO_LONG -> pluralStringResource(R.plurals.organizer_error_name_long, EventInfo.MAX_NAME_LENGTH, EventInfo.MAX_NAME_LENGTH)
    NewEventError.END_IN_PAST -> stringResource(R.string.organizer_error_past)
    NewEventError.TOO_LONG -> stringResource(R.string.organizer_error_too_long)
    NewEventError.NO_ZONES -> stringResource(R.string.organizer_error_zones)
    NewEventError.NO_SCREEN_LOCK -> stringResource(R.string.scan_no_screen_lock)
    NewEventError.NOT_SAVED -> stringResource(R.string.scan_not_saved)
}

@Composable
private fun zoneProblemText(problem: ZoneProblem): String = when (problem) {
    ZoneProblem.BLANK -> stringResource(R.string.organizer_zone_blank)
    ZoneProblem.DUPLICATE -> stringResource(R.string.organizer_zone_duplicate)
    ZoneProblem.TOO_LONG -> pluralStringResource(R.plurals.organizer_zone_long, EventInfo.MAX_NEW_ZONE_LENGTH, EventInfo.MAX_NEW_ZONE_LENGTH)
    ZoneProblem.TOO_MANY -> pluralStringResource(R.plurals.organizer_zone_many, EventInfo.MAX_NEW_ZONES, EventInfo.MAX_NEW_ZONES)
}

/** Material's date picker: each week of the month grid is this tall, and the grid always holds this many weeks. */
private val CalendarWeekHeight = 48.dp
private const val CalendarWeeks = 6

private val EXPIRY_HOURS = (fairylight.core.event.EventRules.EXPIRY_AFTER_END / 3_600_000L).toInt()
