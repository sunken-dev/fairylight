package fairylight.sunken.dev.ui.organizer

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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material3.InputChip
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewEventScreen(viewModel: NewEventViewModel, deviceSecure: () -> Boolean, onCreated: () -> Unit, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val created by viewModel.created.collectAsStateWithLifecycle()
    LaunchedEffect(created) { if (created) onCreated() }
    var zoneInput by rememberSaveable { mutableStateOf("") }
    var zoneProblem by rememberSaveable { mutableStateOf<ZoneProblem?>(null) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    var triedToCreate by rememberSaveable { mutableStateOf(false) }
    var createTaps by rememberSaveable { mutableIntStateOf(0) }
    var triedNoIdentity by rememberSaveable { mutableStateOf(false) }
    val nameArea = remember { BringIntoViewRequester() }
    val endArea = remember { BringIntoViewRequester() }
    val zonesArea = remember { BringIntoViewRequester() }
    val nameFocus = remember { FocusRequester() }
    val endFocus = remember { FocusRequester() }
    val zonesFocus = remember { FocusRequester() }
    fun shown(vararg errors: NewEventError) = if (triedToCreate) state.errors.firstOrNull { it in errors } else null
    val nameError = shown(NewEventError.NAME_MISSING, NewEventError.NAME_TOO_LONG)
    val endError = shown(NewEventError.END_IN_PAST, NewEventError.TOO_LONG)
    val zonesError = shown(NewEventError.NO_ZONES)
    val createError = shown(NewEventError.NO_SCREEN_LOCK, NewEventError.NOT_SAVED)
    // A tap on Create that fails brings the first problem into view and moves the focus there, so a
    // screen reader says it; the bar itself names the rest.
    LaunchedEffect(createTaps) {
        if (createTaps == 0) return@LaunchedEffect
        val errors = viewModel.state.value.errors
        val (area, focus) = when {
            errors.any { it == NewEventError.NAME_MISSING || it == NewEventError.NAME_TOO_LONG } -> nameArea to nameFocus
            errors.any { it == NewEventError.END_IN_PAST || it == NewEventError.TOO_LONG } -> endArea to endFocus
            NewEventError.NO_ZONES in errors -> zonesArea to zonesFocus
            else -> return@LaunchedEffect
        }
        area.bringIntoView()
        focus.requestFocus()
    }
    val zone = ZoneId.systemDefault()
    val end = Instant.ofEpochMilli(state.endMillis).atZone(zone)

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                colors = transparentBarColors(),
                modifier = Modifier.screenTitle(stringResource(R.string.organizer_new_event)),
                title = { Text(stringResource(R.string.organizer_new_event)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                },
            )
        },
        // Always in reach, however many zones the list holds.
        bottomBar = {
            val createErrorText = createError?.let { errorText(it) }
            StickyBar {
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
                    Button(
                        onClick = {
                            triedToCreate = true
                            viewModel.create(deviceSecure())
                            createTaps++
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.organizer_create)) }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = state.name,
                onValueChange = viewModel::setName,
                label = { Text(stringResource(R.string.organizer_name)) },
                isError = nameError != null,
                supportingText = nameError?.let { { Text(errorText(it)) } },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().bringIntoViewRequester(nameArea).focusRequester(nameFocus),
            )
            Column(Modifier.bringIntoViewRequester(endArea), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SectionHeader(stringResource(R.string.organizer_end))
                val endErrorText = endError?.let { errorText(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { pickDate = true },
                        // Focusable also by touch, so a failed Create can move the focus here.
                        modifier = Modifier.focusRequester(endFocus).focusProperties { canFocus = true }.semantics { if (endErrorText != null) error(endErrorText) },
                    ) {
                        Text(end.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))
                    }
                    OutlinedButton(onClick = { pickTime = true }) {
                        Text(end.format(fairylight.sunken.dev.ui.team.CLOCK_24H))
                    }
                }
                if (endErrorText != null) {
                    Text(endErrorText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
            Text(
                pluralStringResource(R.plurals.organizer_expiry, EXPIRY_HOURS, EXPIRY_HOURS),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SectionHeader(stringResource(R.string.organizer_identity))
            // Name first; both can be on. At least one stays on: the last one keeps its selected look,
            // and switching it off only says so.
            val pickIdentity = { identity: GuestIdentity? ->
                triedNoIdentity = identity == null
                identity?.let(viewModel::setIdentity)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.identity.allowsName,
                    onClick = { pickIdentity(GuestIdentity.of(name = !state.identity.allowsName, number = state.identity.allowsNumber)) },
                    label = { Text(stringResource(R.string.identity_name)) },
                    leadingIcon = if (state.identity.allowsName) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                )
                FilterChip(
                    selected = state.identity.allowsNumber,
                    onClick = { pickIdentity(GuestIdentity.of(name = state.identity.allowsName, number = !state.identity.allowsNumber)) },
                    label = { Text(stringResource(R.string.identity_wrist_number)) },
                    leadingIcon = if (state.identity.allowsNumber) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                )
            }
            Text(
                stringResource(R.string.organizer_identity_hint) + if (triedNoIdentity) " " + stringResource(R.string.organizer_identity_one_on) else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Row(
                Modifier.fillMaxWidth().toggleable(value = state.reporterPicksZone, role = Role.Switch, onValueChange = viewModel::setReporterPicksZone),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.organizer_reporter_zone), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.organizer_reporter_zone_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = state.reporterPicksZone, onCheckedChange = null)
            }
            Row(
                Modifier.fillMaxWidth().toggleable(value = state.publicAlerts, role = Role.Switch, onValueChange = viewModel::setPublicAlerts),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.organizer_public_alerts), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.organizer_public_alerts_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = state.publicAlerts, onCheckedChange = null)
            }
            Row(
                Modifier.fillMaxWidth().toggleable(value = state.teamChat, role = Role.Switch, onValueChange = viewModel::setTeamChat),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.organizer_team_chat), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.organizer_team_chat_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = state.teamChat, onCheckedChange = null)
            }
            Row(
                Modifier.fillMaxWidth().toggleable(value = state.missingPersons, role = Role.Switch, onValueChange = viewModel::setMissingPersons),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.organizer_missing_persons), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.organizer_missing_persons_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = state.missingPersons, onCheckedChange = null)
            }
            Row(
                Modifier.fillMaxWidth().toggleable(value = state.silentAlarms, role = Role.Switch, onValueChange = viewModel::setSilentAlarms),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.organizer_silent_alarms), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.organizer_silent_alarms_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = state.silentAlarms, onCheckedChange = null)
            }
            // The opposite of silent alarms; the view model keeps only one of the two on.
            Row(
                Modifier.fillMaxWidth().toggleable(value = state.loudAlarms, role = Role.Switch, onValueChange = viewModel::setLoudAlarms),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.organizer_loud_alarms), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.organizer_loud_alarms_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = state.loudAlarms, onCheckedChange = null)
            }
            // Greyed out while alarms are silent: there is no sound to choose then.
            Row(
                Modifier.fillMaxWidth().toggleable(
                    value = state.defaultAlarmSound && !state.silentAlarms,
                    enabled = !state.silentAlarms,
                    role = Role.Switch,
                    onValueChange = viewModel::setDefaultAlarmSound,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val dim = if (state.silentAlarms) 0.38f else 1f
                Column(Modifier.weight(1f).alpha(dim)) {
                    Text(stringResource(R.string.organizer_default_alarm_sound), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.organizer_default_alarm_sound_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = state.defaultAlarmSound && !state.silentAlarms, enabled = !state.silentAlarms, onCheckedChange = null)
            }
            Column {
                Text(
                    pluralStringResource(R.plurals.organizer_heartbeat, state.heartbeatMinutes, state.heartbeatMinutes),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(stringResource(R.string.organizer_heartbeat_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            SectionHeader(stringResource(R.string.organizer_zones))
            // The input sits above the list, so adding zones never moves it.
            Row(Modifier.bringIntoViewRequester(zonesArea), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val add = {
                    zoneProblem = viewModel.addZone(zoneInput)
                    if (zoneProblem == null) zoneInput = ""
                }
                OutlinedTextField(
                    value = zoneInput,
                    onValueChange = {
                        zoneInput = it.take(EventInfo.MAX_NEW_ZONE_LENGTH)
                        zoneProblem = null
                    },
                    label = { Text(stringResource(R.string.organizer_add_zone)) },
                    isError = zoneProblem != null || zonesError != null,
                    supportingText = {
                        Text(
                            zoneProblem?.let { zoneProblemText(it) }
                                ?: zonesError?.let { errorText(it) }
                                ?: pluralStringResource(R.plurals.organizer_zone_count, EventInfo.MAX_NEW_ZONE_LENGTH, state.zones.size, EventInfo.MAX_NEW_ZONES, EventInfo.MAX_NEW_ZONE_LENGTH),
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    modifier = Modifier.weight(1f).focusRequester(zonesFocus),
                )
                Button(onClick = add, enabled = state.zones.size < EventInfo.MAX_NEW_ZONES, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.organizer_add)) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.zones.forEach { z ->
                    InputChip(
                        selected = false,
                        onClick = { viewModel.removeZone(z) },
                        label = { Text(z) },
                        trailingIcon = {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.organizer_remove_zone, z))
                        },
                    )
                }
            }
            SectionHeader(stringResource(R.string.organizer_help_point))
            Text(stringResource(R.string.organizer_help_point_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ChoiceChips(
                options = state.zones + null,
                selected = state.helpPoint,
                label = { it ?: stringResource(R.string.organizer_help_point_none) },
                onSelect = viewModel::setHelpPoint,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (pickDate) {
        val range = remember { viewModel.endDates(zone) }
        val window = LocalWindowInfo.current.containerDpSize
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
