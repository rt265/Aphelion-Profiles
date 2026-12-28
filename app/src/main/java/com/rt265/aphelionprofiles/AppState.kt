package com.rt265.aphelionprofiles

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.FileReader

internal enum class ApplyTone {
    NEUTRAL,
    OK,
    ERROR,
}

internal data class ErrorDialog(
    val title: String,
    val message: String,
    val rootIssue: Boolean,
)

private data class RootCheckResult(
    val ok: Boolean,
    val syncResult: Profiles.ApplyResult?,
    val didSync: Boolean,
    val migrated: Boolean,
)

@Stable
internal class AppState(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    var rootChecked by mutableStateOf(false)
    var rootOk by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var status by mutableStateOf(Profiles.Status())
    var automation by mutableStateOf(Automation.State())
    var telemetry by mutableStateOf(Live.Telemetry())
    var applyStatus by mutableStateOf<String?>(null)
    var applyTone by mutableStateOf(ApplyTone.NEUTRAL)
    var errorDialog by mutableStateOf<ErrorDialog?>(null)
    var message by mutableStateOf<String?>(null)
    var appLanguage by mutableStateOf(AppLanguage.current(context))
    val kernel: String = kernelVersion()

    private var pendingInitialSync = false
    private var pendingGrantApply = false
    private var migrationDone = false
    private var refreshing = false
    private var rootCheckJob: Job? = null

    fun selectLanguage(language: AppLanguage) {
        language.apply(context)
        appLanguage = language
    }

    fun onResume() {
        Automation.syncGameWatch(context)
        if (!rootChecked || !rootOk || pendingInitialSync || pendingGrantApply) {
            checkRoot()
        } else {
            refresh()
        }
    }

    fun refresh() {
        if (refreshing) return
        refreshing = true
        scope.launch {
            try {
                val snapshot =
                    withContext(Dispatchers.IO) {
                        val s = Profiles.readStatus()
                        val st = Automation.evaluate(context, true)
                        val t = Live.readTelemetry(context)
                        Triple(s, st, t)
                    }
                status = snapshot.first
                automation = snapshot.second
                telemetry = snapshot.third
            } finally {
                refreshing = false
            }
        }
    }

    private suspend fun ensureMigrated(): Boolean = withContext(Dispatchers.IO) {
        if (migrationDone) return@withContext false
        migrationDone = true
        val migrated = Automation.migrateIfNeeded(context)
        Automation.syncScheduling(context)
        migrated
    }

    fun checkRoot() {
        if (rootCheckJob?.isActive == true) return
        val wantSync = pendingInitialSync
        val wantGrantApply = pendingGrantApply
        pendingInitialSync = false
        rootCheckJob =
            scope.launch {
                val result =
                    withContext(Dispatchers.IO) {
                        val migrated = ensureMigrated()
                        val ok = Shell.isRoot()
                        val syncWanted = wantSync || wantGrantApply || migrated
                        var syncResult: Profiles.ApplyResult? = null
                        var didSync = false
                        if (ok && syncWanted) {
                            try {
                                val st = Automation.evaluate(context, true)
                                val s = Profiles.readStatus()
                                val idx = Profiles.index(st.target)
                                if (s.available && idx >= 0) {
                                    // Run once after migration / a first root grant: it also
                                    // disables the legacy ROM script's automation and syncs
                                    // persist.sys.oneuix.kprofile.
                                    syncResult = Profiles.apply(context, idx, false)
                                    didSync = true
                                }
                            } catch (_: Throwable) {
                            }
                        }
                        RootCheckResult(ok, syncResult, didSync, migrated)
                    }
                rootChecked = true
                rootOk = result.ok
                if (!result.ok) {
                    if (wantSync || result.migrated) pendingInitialSync = true
                } else {
                    pendingGrantApply = false
                }
                val syncResult = result.syncResult
                if (syncResult != null) {
                    applyStatus = syncResult.message
                    applyTone = if (syncResult.ok) ApplyTone.OK else ApplyTone.ERROR
                    if (!syncResult.ok) showApplyError(syncResult)
                } else if (result.didSync) {
                    applyStatus = context.getString(R.string.profile_synced)
                    applyTone = ApplyTone.OK
                }
                refresh()
            }
    }

    fun selectProfile(index: Int) {
        if (busy) return
        scope.launch {
            val s = withContext(Dispatchers.IO) { Profiles.readStatus() }
            if (!s.available) {
                message = context.getString(R.string.snackbar_kernel_interface_missing)
                return@launch
            }
            val st =
                withContext(Dispatchers.IO) {
                    Automation.migrateIfNeeded(context)
                    Automation.setChoice(context, Profiles.IDS[index])
                    Automation.evaluate(context, true)
                }
            if (busy) return@launch
            val target = Profiles.index(st.target)
            applyTarget(
                target,
                false,
                context.getString(
                    R.string.applying_profile,
                    context.getString(Profiles.nameRes(target.coerceAtLeast(0))),
                ),
            )
        }
    }

    fun reapply() {
        if (busy) return
        scope.launch {
            val st = withContext(Dispatchers.IO) { Automation.evaluate(context, true) }
            val target = Profiles.index(st.target)
            if (target >= 0) {
                applyTarget(
                    target,
                    true,
                    context.getString(
                        R.string.reapplying_profile,
                        context.getString(Profiles.nameRes(target)),
                    ),
                )
            }
        }
    }

    private fun applyTarget(
        idx: Int,
        force: Boolean,
        pendingText: String,
    ) {
        if (idx < 0 || busy) return
        busy = true
        applyStatus = pendingText
        applyTone = ApplyTone.NEUTRAL
        refresh()
        scope.launch {
            val r = withContext(Dispatchers.IO) { Profiles.apply(context, idx, force) }
            busy = false
            applyStatus = r.message
            applyTone = if (r.ok) ApplyTone.OK else ApplyTone.ERROR
            refresh()
            if (!r.ok) {
                showApplyError(r)
            } else {
                pendingGrantApply = false
            }
        }
    }

    private fun showApplyError(r: Profiles.ApplyResult) {
        if (r.rootIssue) {
            rootOk = false
            rootChecked = true
        }
        errorDialog =
            ErrorDialog(
                title = context.getString(
                    if (r.rootIssue) R.string.dialog_root_needed_title else R.string.dialog_apply_failed_title,
                ),
                message = r.message,
                rootIssue = r.rootIssue,
            )
    }

    fun dismissErrorDialog() {
        if (errorDialog?.rootIssue == true) {
            pendingGrantApply = false
        }
        errorDialog = null
    }

    fun openRootFromDialog() {
        pendingGrantApply = true
        errorDialog = null
        openRootManager()
    }

    fun onRootClick() {
        if (rootChecked && rootOk) {
            message = context.getString(R.string.snackbar_root_ready)
        } else {
            openRootManager()
        }
    }

    private fun openRootManager() {
        val packages =
            listOf(
                "com.resukisu.resukisu",
                "me.weishu.kernelsu",
                "com.topjohnwu.magisk",
                "io.github.vvb2060.magisk",
            )
        for (pkg in packages) {
            try {
                val launch = context.packageManager.getLaunchIntentForPackage(pkg)
                if (launch != null) {
                    context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return
                }
            } catch (_: Throwable) {
            }
        }
        message = context.getString(R.string.snackbar_open_manager)
    }

    fun setRule(
        key: String,
        enabled: Boolean,
    ) {
        Automation.setRule(context, key, enabled)
        refresh()
        Automation.triggerCheck(context)
    }

    private fun kernelVersion(): String {
        return try {
            BufferedReader(FileReader("/proc/version")).use { reader ->
                val line = reader.readLine() ?: return "?"
                line.split(" ").getOrNull(2) ?: "?"
            }
        } catch (_: Throwable) {
            "?"
        }
    }
}
