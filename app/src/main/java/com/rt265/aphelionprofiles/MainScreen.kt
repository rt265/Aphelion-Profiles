package com.rt265.aphelionprofiles

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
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
import top.yukonga.miuix.kmp.preference.RadioButtonLocation
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

private val PROFILE_ICONS =
    listOf(
        R.drawable.ic_t_battery,
        R.drawable.ic_t_balanced,
        R.drawable.ic_t_perf,
        R.drawable.ic_t_gaming,
    )

private val PROFILE_DESC =
    listOf(
        "Slower clock ramp (PELT 32 ms), vfs 80, 30 s vmstat & writeback. sugov margins 10/15/18 %, GED DCS on.",
        "Kernel default. PELT 16 ms, vfs 50, 20 s vmstat, 15 s writeback. Margins 15/20/23 %, GED DCS on.",
        "Fast ramp (PELT 8 ms), vfs 35, 5 s writeback. Margins 20/23/25 %, GED DCS off.",
        "Max ramp and margins (PELT 8 ms, 25/25/25 %), vfs 25, 5 s writeback. Margins max, GED DCS off.",
    )

@Composable
internal fun MainScreen() {
    val activity = LocalContext.current as ComponentActivity
    val appContext = activity.applicationContext
    val scope = rememberCoroutineScope()
    val state = remember(appContext) { AppState(appContext, scope) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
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
                title = "Aphelion Profiles",
                largeTitle = "Aphelion Profiles",
                subtitle = "Kernel ${state.kernel}  ·  native profiles",
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(state = snackbarHostState) },
    ) { padding ->
        val layoutDirection = LocalLayoutDirection.current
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
                SmallTitle("Right now")
            }
            item(key = "telemetry") {
                TelemetryCard(state.telemetry)
            }
            item(key = "profiles_title") {
                SmallTitle("Profile")
            }
            item(key = "profiles") {
                ProfilesCard(state)
            }
            item(key = "automation_title") {
                SmallTitle("Automation")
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
        }
    }

    ErrorDialogHost(state)
}

@Composable
private fun RootStatusRow(state: AppState) {
    val text: String
    val color =
        when {
            !state.rootChecked -> {
                text = "Root: checking…"
                MiuixTheme.colorScheme.onSurfaceVariantSummary
            }

            state.rootOk -> {
                text = "Root: ready (KernelSU)  ·  tap to manage"
                MiuixTheme.colorScheme.primary
            }

            else -> {
                text = "Root: not granted  ·  tap to open BakaSU Manager"
                MiuixTheme.colorScheme.error
            }
        }
    Box(
        modifier =
        Modifier
            .fillMaxWidth()
            .clickable { state.onRootClick() }
            .padding(horizontal = 28.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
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
            text = "Running now",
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
                Text(text = "Re-apply profile", style = MiuixTheme.textStyles.button)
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

private fun statusDisplay(
    s: Profiles.Status,
    st: Automation.State,
): StatusDisplay {
    if (!s.available || s.profileId !in Profiles.NAMES.indices) {
        return StatusDisplay(
            title = "Kernel interface not found",
            note = "This app needs Aphelion kernel v1.9+ with /sys/kernel/aphelion_profile.",
            knobs = "",
            driftNote = null,
        )
    }
    val id = s.profileId
    val targetIdx = Profiles.index(st.target)
    val gameActive = st.game
    var gameShown = false
    val ruleActive = st.rule.isNotEmpty() && !st.paused
    var ruleShown = false
    val suffix =
        when {
            gameActive && id == targetIdx -> {
                gameShown = true
                " • Game"
            }

            ruleActive && id == targetIdx -> {
                ruleShown = true
                " • " + if (st.rule == "low") "Low battery" else "Night"
            }

            st.paused && id == targetIdx -> {
                " • Manual"
            }

            s.drift -> {
                " • Drift"
            }

            else -> {
                ""
            }
        }
    val title = Profiles.NAMES[id] + suffix
    val choiceName = Profiles.NAMES[Profiles.index(st.choice).coerceAtLeast(0)]
    var note =
        when {
            gameActive && gameShown -> {
                "Back to $choiceName when you leave the game."
            }

            gameActive -> {
                "Switching to Gaming (game on screen)…"
            }

            ruleActive && ruleShown -> {
                if (st.rule == "low") {
                    "Back to $choiceName when you charge or go above 20 %."
                } else {
                    "Back to $choiceName at 07:00."
                }
            }

            ruleActive -> {
                "Switching to Battery (${if (st.rule == "low") "low battery" else "night"})…"
            }

            st.paused -> {
                "A ${if (st.rule == "low") "low-battery" else "night"}" +
                    " rule is active; your pick wins until the rule ends."
            }

            else -> {
                "Native kernel profile active."
            }
        }
    if (s.drift) {
        note += " Another tweaker/script has overridden the live values."
    }
    val knobs =
        "PELT ×${s.peltMult} (${Profiles.halfLife(s.peltMult)})" +
            "  ·  vfs_cache_pressure ${s.vfs}\n" +
            "vmstat ${s.vmstat} s  ·  dirty_writeback ${Profiles.seconds(s.dirty)}" +
            "  ·  pelt_rc ${s.peltRc}"
    val driftNote =
        if (s.drift) {
            "Expected for ${Profiles.NAMES[id]}:  PELT ×${Profiles.PELT[id]}" +
                " (${Profiles.halfLife(Profiles.PELT[id])}), vfs ${Profiles.VFS[id]}" +
                ", vmstat ${Profiles.VMSTAT[id]} s, dirty ${Profiles.seconds(Profiles.DIRTY[id])}." +
                " Tap Re-apply to restore."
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
            text = "CPU ${deg(telemetry.cpuTemp)}     Battery ${deg(telemetry.battTemp)}",
            style = MiuixTheme.textStyles.title3,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Core clocks (small · big · prime)",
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

private fun deg(value: Float): String = if (value.isNaN()) "—" else String.format(Locale.US, "%.0f °C", value)

private fun powerText(t: Live.Telemetry): String {
    val power =
        if (t.watts.isNaN()) {
            ""
        } else if (t.plugged) {
            String.format(Locale.US, "Charging %.1f W", kotlin.math.abs(t.watts))
        } else {
            String.format(Locale.US, "Using %.1f W", kotlin.math.abs(t.watts))
        }
    return (if (t.batteryPct >= 0) "${t.batteryPct} %  ·  " else "") + power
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
                title = Profiles.NAMES[i],
                summary = PROFILE_DESC[i],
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
                "Active now • Game"
            }

            ruleActive && index == targetIdx -> {
                "Active now • " + if (st.rule == "low") "Low battery" else "Night"
            }

            st.paused && index == targetIdx -> {
                "Active now • Manual"
            }

            s.drift -> {
                "Active now • Drift"
            }

            else -> {
                "Active now"
            }
        }
    } else if (choice) {
        if (gameActive || st.rule.isNotEmpty()) {
            if (st.paused && !gameActive) "Your choice (rule paused)" else "Your choice"
        } else {
            "Selected"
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
            title = "Gaming while playing",
            summary = "Uses the Gaming profile while a game is on screen, then returns to your profile.",
            checked = st.gameAuto,
            onCheckedChange = { onToggle(Automation.K_GAME_AUTO, it) },
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        SwitchPreference(
            title = "Battery when low",
            summary = "Below 20 % and not charging, Battery is used until you plug in.",
            checked = st.lowRule,
            onCheckedChange = { onToggle(Automation.K_RULE_LOW, it) },
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        SwitchPreference(
            title = "Battery at night",
            summary = "From 00:00 to 07:00.",
            checked = st.nightRule,
            onCheckedChange = { onToggle(Automation.K_RULE_NIGHT, it) },
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        SwitchPreference(
            title = "144 Hz in games",
            summary = "Games run at the panel's highest refresh rate, everything else keeps your setting.",
            checked = st.game144,
            onCheckedChange = { onToggle(Automation.K_GAME_144, it) },
        )
    }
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
                        text = "Close",
                        onClick = { state.dismissErrorDialog() },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(20.dp))
                    TextButton(
                        text = "Open BakaSU",
                        onClick = { state.openRootFromDialog() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                } else {
                    TextButton(
                        text = "OK",
                        onClick = { state.dismissErrorDialog() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        },
    )
}
