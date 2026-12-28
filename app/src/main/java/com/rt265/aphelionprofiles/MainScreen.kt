package com.rt265.aphelionprofiles

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonLocation
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val PROFILE_ICONS =
    listOf(
        R.drawable.ic_t_battery,
        R.drawable.ic_t_balanced,
        R.drawable.ic_t_perf,
        R.drawable.ic_t_gaming,
    )

private val PROFILE_DESC_RES =
    listOf(
        R.string.profile_desc_battery,
        R.string.profile_desc_balanced,
        R.string.profile_desc_performance,
        R.string.profile_desc_gaming,
    )

@Composable
internal fun MainScreen() {
    val activity = LocalContext.current as ComponentActivity
    val appContext = activity.applicationContext
    val scope = rememberCoroutineScope()
    val state = remember(appContext) { AppState(appContext, scope) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    var showLanguageDialog by remember { mutableStateOf(false) }
    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) {}

    DisposableEffect(activity, state) {
        var job: Job? = null

        fun start() {
            job?.cancel()
            job =
                scope.launch {
                    state.onResume()
                    while (isActive) {
                        delay(2000L)
                        state.refresh()
                    }
                }
        }

        fun stop() {
            job?.cancel()
            job = null
        }
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> start()
                    Lifecycle.Event.ON_PAUSE -> stop()
                    else -> Unit
                }
            }
        activity.lifecycle.addObserver(observer)
        if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            start()
        }
        onDispose {
            activity.lifecycle.removeObserver(observer)
            stop()
        }
    }

    LaunchedEffect(state.message) {
        val msg = state.message
        if (msg != null) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Long)
            state.message = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.app_name),
                largeTitle = stringResource(R.string.app_name),
                subtitle = stringResource(R.string.top_bar_subtitle, state.kernel),
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(state = snackbarHostState) },
    ) { padding ->
        val layoutDirection = LocalLayoutDirection.current
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier =
                Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding =
                PaddingValues(
                    start = padding.calculateStartPadding(layoutDirection),
                    end = padding.calculateEndPadding(layoutDirection),
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
            ) {
                item(key = "root") {
                    RootStatusRow(state)
                }
                item(key = "running") {
                    RunningNowCard(state)
                }
                item(key = "telemetry_title") {
                    SmallTitle(stringResource(R.string.section_right_now))
                }
                item(key = "telemetry") {
                    TelemetryCard(state.telemetry)
                }
                item(key = "profiles_title") {
                    SmallTitle(stringResource(R.string.section_profile))
                }
                item(key = "profiles") {
                    ProfilesCard(state)
                }
                item(key = "automation_title") {
                    SmallTitle(stringResource(R.string.section_automation))
                }
                item(key = "automation") {
                    AutomationCard(
                        state = state,
                        onToggle = { key, checked ->
                            if (key == Automation.K_GAME_AUTO && checked &&
                                appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                                PackageManager.PERMISSION_GRANTED
                            ) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            state.setRule(key, checked)
                        },
                    )
                }
                item(key = "language_title") {
                    SmallTitle(stringResource(R.string.section_language))
                }
                item(key = "language") {
                    LanguageCard(
                        state = state,
                        onClick = { showLanguageDialog = true },
                    )
                }
            }
            ErrorDialogHost(state)
            LanguageDialogHost(
                show = showLanguageDialog,
                state = state,
                onDismiss = { showLanguageDialog = false },
            )
        }
    }
}

@Composable
private fun RootStatusRow(state: AppState) {
    val textRes =
        when {
            !state.rootChecked -> R.string.root_checking
            state.rootOk -> R.string.root_ready
            else -> R.string.root_not_granted
        }
    val color =
        when {
            !state.rootChecked -> MiuixTheme.colorScheme.onSurfaceVariantSummary
            state.rootOk -> MiuixTheme.colorScheme.primary
            else -> MiuixTheme.colorScheme.error
        }
    Box(
        modifier =
        Modifier
            .fillMaxWidth()
            .clickable { state.onRootClick() }
            .padding(horizontal = 28.dp, vertical = 8.dp),
    ) {
        Text(
            text = stringResource(textRes),
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = color,
        )
    }
}

@Composable
private fun RunningNowCard(state: AppState) {
    val s = state.status
    val st = state.automation
    val display = statusDisplay(s, st)
    Card(
        modifier =
        Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp)
            .fillMaxWidth(),
        insideMargin = PaddingValues(16.dp),
    ) {
        Text(
            text = stringResource(R.string.section_running_now),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = display.title,
            style = MiuixTheme.textStyles.title2,
            color = MiuixTheme.colorScheme.primary,
        )
        if (display.note.isNotEmpty()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = display.note,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (display.knobs.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = display.knobs,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onBackground,
            )
        }
        if (display.driftNote != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = display.driftNote,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.error,
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { state.reapply() },
                enabled = !state.busy,
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(text = stringResource(R.string.reapply_profile), style = MiuixTheme.textStyles.button)
            }
        }
        state.applyStatus?.let { applyStatus ->
            Spacer(Modifier.height(8.dp))
            val color =
                when (state.applyTone) {
                    ApplyTone.OK -> MiuixTheme.colorScheme.primary
                    ApplyTone.ERROR -> MiuixTheme.colorScheme.error
                    ApplyTone.NEUTRAL -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                }
            Text(
                text = applyStatus,
                style = MiuixTheme.textStyles.footnote1,
                color = color,
            )
        }
    }
}

private data class StatusDisplay(
    val title: String,
    val note: String,
    val knobs: String,
    val driftNote: String?,
)

@Composable
private fun statusDisplay(
    s: Profiles.Status,
    st: Automation.State,
): StatusDisplay {
    if (!s.available || s.profileId !in Profiles.IDS.indices) {
        return StatusDisplay(
            title = stringResource(R.string.status_kernel_missing_title),
            note = stringResource(R.string.status_kernel_missing_note),
            knobs = "",
            driftNote = null,
        )
    }
    val id = s.profileId
    val profileName = stringResource(Profiles.nameRes(id))
    val targetIdx = Profiles.index(st.target)
    val gameActive = st.game
    var gameShown = false
    val ruleActive = st.rule.isNotEmpty() && !st.paused
    var ruleShown = false
    val title =
        when {
            gameActive && id == targetIdx -> {
                gameShown = true
                stringResource(R.string.status_title_game, profileName)
            }

            ruleActive && id == targetIdx -> {
                ruleShown = true
                stringResource(
                    if (st.rule == "low") R.string.status_title_low else R.string.status_title_night,
                    profileName,
                )
            }

            st.paused && id == targetIdx -> {
                stringResource(R.string.status_title_manual, profileName)
            }

            s.drift -> {
                stringResource(R.string.status_title_drift, profileName)
            }

            else -> {
                profileName
            }
        }
    val choiceName = stringResource(Profiles.nameRes(Profiles.index(st.choice).coerceAtLeast(0)))
    val gamingName = stringResource(Profiles.nameRes(Profiles.index("gaming")))
    val batteryName = stringResource(Profiles.nameRes(Profiles.index("battery")))
    var note =
        when {
            gameActive && gameShown -> {
                stringResource(R.string.status_note_back_game, choiceName)
            }

            gameActive -> {
                stringResource(R.string.status_note_switching_gaming, gamingName)
            }

            ruleActive && ruleShown -> {
                if (st.rule == "low") {
                    stringResource(R.string.status_note_back_charge, choiceName)
                } else {
                    stringResource(R.string.status_note_back_morning, choiceName)
                }
            }

            ruleActive -> {
                stringResource(
                    if (st.rule == "low") R.string.status_note_switching_low else R.string.status_note_switching_night,
                    batteryName,
                )
            }

            st.paused -> {
                stringResource(
                    if (st.rule == "low") R.string.status_note_paused_low else R.string.status_note_paused_night,
                )
            }

            else -> {
                stringResource(R.string.status_note_native_active)
            }
        }
    if (s.drift) {
        note += stringResource(R.string.status_note_overridden)
    }
    val knobs =
        stringResource(
            R.string.status_knobs,
            s.peltMult,
            Profiles.halfLife(s.peltMult),
            s.vfs,
            s.vmstat,
            Profiles.seconds(s.dirty),
            s.peltRc,
        )
    val driftNote =
        if (s.drift) {
            stringResource(
                R.string.status_drift_expected,
                profileName,
                Profiles.PELT[id],
                Profiles.halfLife(Profiles.PELT[id]),
                Profiles.VFS[id],
                Profiles.VMSTAT[id],
                Profiles.seconds(Profiles.DIRTY[id]),
            )
        } else {
            null
        }
    return StatusDisplay(title, note, knobs, driftNote)
}

@Composable
private fun TelemetryCard(telemetry: Live.Telemetry) {
    Card(
        modifier =
        Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp)
            .fillMaxWidth(),
        insideMargin = PaddingValues(16.dp),
    ) {
        Text(
            text = stringResource(R.string.telemetry_temps, deg(telemetry.cpuTemp), deg(telemetry.battTemp)),
            style = MiuixTheme.textStyles.title3,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.telemetry_clocks_label),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = telemetry.clocks.ifEmpty { "—" },
            style = MiuixTheme.textStyles.body1,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = powerText(telemetry),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun deg(value: Float): String = if (value.isNaN()) "—" else stringResource(R.string.temperature_format, value)

@Composable
private fun powerText(t: Live.Telemetry): String {
    val power =
        when {
            t.watts.isNaN() -> ""
            t.plugged -> stringResource(R.string.power_charging, kotlin.math.abs(t.watts))
            else -> stringResource(R.string.power_using, kotlin.math.abs(t.watts))
        }
    if (t.batteryPct < 0) return power
    return stringResource(R.string.battery_percent, t.batteryPct) + "  ·  " + power
}

@Composable
private fun ProfilesCard(state: AppState) {
    val s = state.status
    val st = state.automation
    val choiceIdx = Profiles.index(st.choice)
    Card(
        modifier =
        Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp)
            .fillMaxWidth(),
    ) {
        for (i in Profiles.IDS.indices) {
            if (i > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 56.dp, end = 16.dp),
                )
            }
            val active = s.available && s.profileId == i
            val tag = profileTag(i, s, st)
            RadioButtonPreference(
                title = stringResource(Profiles.nameRes(i)),
                summary = stringResource(PROFILE_DESC_RES[i]),
                selected = i == choiceIdx,
                onClick = { state.selectProfile(i) },
                startAction = {
                    Icon(
                        painter = painterResource(PROFILE_ICONS[i]),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint =
                        if (active) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantActions
                        },
                    )
                },
                radioButtonLocation = RadioButtonLocation.End,
                bottomAction =
                if (tag.isNotEmpty()) {
                    {
                        Text(
                            text = tag,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun profileTag(
    index: Int,
    s: Profiles.Status,
    st: Automation.State,
): String {
    val choiceIdx = Profiles.index(st.choice)
    val activeIdx = if (s.available) s.profileId else -1
    val targetIdx = Profiles.index(st.target)
    val gameActive = st.game
    val ruleActive = st.rule.isNotEmpty() && !st.paused
    val active = index == activeIdx
    val choice = index == choiceIdx
    return if (active) {
        when {
            gameActive && index == targetIdx -> {
                stringResource(R.string.tag_active_game)
            }

            ruleActive && index == targetIdx -> {
                stringResource(if (st.rule == "low") R.string.tag_active_low else R.string.tag_active_night)
            }

            st.paused && index == targetIdx -> {
                stringResource(R.string.tag_active_manual)
            }

            s.drift -> {
                stringResource(R.string.tag_active_drift)
            }

            else -> {
                stringResource(R.string.tag_active_now)
            }
        }
    } else if (choice) {
        if (gameActive || st.rule.isNotEmpty()) {
            stringResource(if (st.paused && !gameActive) R.string.tag_your_choice_paused else R.string.tag_your_choice)
        } else {
            stringResource(R.string.tag_selected)
        }
    } else {
        ""
    }
}

@Composable
private fun AutomationCard(
    state: AppState,
    onToggle: (String, Boolean) -> Unit,
) {
    val st = state.automation
    Card(
        modifier =
        Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp)
            .fillMaxWidth(),
    ) {
        SwitchPreference(
            title = stringResource(R.string.automation_game_title),
            summary = stringResource(R.string.automation_game_summary),
            checked = st.gameAuto,
            onCheckedChange = { onToggle(Automation.K_GAME_AUTO, it) },
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        SwitchPreference(
            title = stringResource(R.string.automation_low_title),
            summary = stringResource(R.string.automation_low_summary),
            checked = st.lowRule,
            onCheckedChange = { onToggle(Automation.K_RULE_LOW, it) },
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        SwitchPreference(
            title = stringResource(R.string.automation_night_title),
            summary = stringResource(R.string.automation_night_summary),
            checked = st.nightRule,
            onCheckedChange = { onToggle(Automation.K_RULE_NIGHT, it) },
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        SwitchPreference(
            title = stringResource(R.string.automation_144_title),
            summary = stringResource(R.string.automation_144_summary),
            checked = st.game144,
            onCheckedChange = { onToggle(Automation.K_GAME_144, it) },
        )
    }
}

@Composable
private fun LanguageCard(
    state: AppState,
    onClick: () -> Unit,
) {
    Card(
        modifier =
        Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp)
            .fillMaxWidth(),
    ) {
        ArrowPreference(
            title = stringResource(R.string.app_language),
            summary = stringResource(languageLabelRes(state.appLanguage)),
            onClick = onClick,
        )
    }
}

private fun languageLabelRes(language: AppLanguage): Int = when (language) {
    AppLanguage.SYSTEM -> R.string.language_follow_system
    AppLanguage.SIMPLIFIED_CHINESE -> R.string.language_simplified_chinese
    AppLanguage.ENGLISH -> R.string.language_english
}

@Composable
private fun LanguageDialogHost(
    show: Boolean,
    state: AppState,
    onDismiss: () -> Unit,
) {
    val options = listOf(AppLanguage.SYSTEM, AppLanguage.SIMPLIFIED_CHINESE, AppLanguage.ENGLISH)
    OverlayDialog(
        show = show,
        title = stringResource(R.string.app_language),
        onDismissRequest = onDismiss,
        content = {
            Card(modifier = Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, option ->
                    if (index > 0) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                    RadioButtonPreference(
                        title = stringResource(languageLabelRes(option)),
                        selected = state.appLanguage == option,
                        onClick = {
                            state.selectLanguage(option)
                            onDismiss()
                        },
                        radioButtonLocation = RadioButtonLocation.End,
                    )
                }
            }
        },
    )
}

@Composable
private fun ErrorDialogHost(state: AppState) {
    val dialog = state.errorDialog
    OverlayDialog(
        show = dialog != null,
        title = dialog?.title,
        summary = dialog?.message,
        onDismissRequest = { state.dismissErrorDialog() },
        content = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (dialog?.rootIssue == true) {
                    TextButton(
                        text = stringResource(R.string.dialog_close),
                        onClick = { state.dismissErrorDialog() },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(20.dp))
                    TextButton(
                        text = stringResource(R.string.dialog_open_baka),
                        onClick = { state.openRootFromDialog() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                } else {
                    TextButton(
                        text = stringResource(R.string.dialog_ok),
                        onClick = { state.dismissErrorDialog() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        },
    )
}
