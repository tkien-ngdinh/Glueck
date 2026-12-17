package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.ui.UiState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.glueck.app.R
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.navigateToTopLevelRoute
import com.glueck.app.core.navigation.popBackStackSafe
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.features.g2_medication.data.DEMO_CHANGE_SET_ID
import com.glueck.app.features.g2_medication.data.DEMO_HOUSEHOLD_ID
import com.glueck.app.features.g2_medication.data.DEMO_PROFILE_ID

/** G2 tab and five destinations using the route IDs and arguments from #35. */
fun NavGraphBuilder.g2MedicationGraph(navController: NavController) {
    val back: () -> Unit = { navController.popBackStackSafe() }
    val importScreen = GlueckScreen.byScreenId(ScreenId.S03)
    val today = GlueckScreen.byScreenId(ScreenId.S04)
    val stock = GlueckScreen.byScreenId(ScreenId.S05)
    val transition = GlueckScreen.byScreenId(ScreenId.S17)
    val vaccination = GlueckScreen.byScreenId(ScreenId.S21)
    val openInventory: (String) -> Unit = { navController.navigateToScreen(stock, it) }

    composable(AppRoute.Medication.route) {
        val viewModel = hiltViewModel<G2HomeViewModel>()
        val session by viewModel.session.collectAsStateWithLifecycle()
        val profileId = session.activeProfileId
        G2Page(AppRoute.Medication.labelRes, onBack = null) {
            if (!session.isSignedIn || profileId == null) {
                G2Card {
                    G2Feedback(R.string.g2_sign_in)
                    GlueckButton(
                        stringResource(AppRoute.ProfilesComms.labelRes),
                        onClick = { navController.navigateToTopLevelRoute(AppRoute.ProfilesComms) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                listOf(importScreen, today, vaccination).forEach { screen ->
                    G2SecondaryButton(screen.titleRes, { navController.navigateToScreen(screen, profileId) })
                }
                if (viewModel.demo) {
                    G2SecondaryButton(stock.titleRes, { openInventory(DEMO_HOUSEHOLD_ID) })
                    G2SecondaryButton(transition.titleRes, { navController.navigateToScreen(transition, DEMO_CHANGE_SET_ID) })
                }
            }
            if (session.isSignedIn && !viewModel.demo) {
                var householdId by remember(session.uid) { mutableStateOf("") }
                G2Field(R.string.g2_household_id, householdId) { householdId = it }
                G2SecondaryButton(stock.titleRes, { openInventory(householdId.trim()) },
                    enabled = householdId.isNotBlank() && '/' !in householdId)
            }
        }
    }
    composable(importScreen.routePattern, importScreen.navArguments) {
        val viewModel = hiltViewModel<MedicationImportViewModel>()
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        val form by viewModel.form.collectAsStateWithLifecycle()
        val pending by viewModel.pending.collectAsStateWithLifecycle()
        G2BarePage(back, showBack = !((screen as? UiState.Success)?.data == true)) {
            G2Content(screen, R.string.g2_unavailable, viewModel::reload) { mayWrite ->
                if (!mayWrite) {
                    G2Feedback(R.string.g2_import_read_only, error = true)
                } else {
                    G2RetryPending(pending, form.saving, viewModel::retryPending)
                    MedicationImportContent(form, ImportActions(
                        kind = viewModel::setKind,
                        name = viewModel::setName,
                        ingredient = viewModel::setIngredient,
                        strength = viewModel::setStrength,
                        form = viewModel::setForm,
                        search = viewModel::search,
                        retryDav = viewModel::retryDav,
                        select = viewModel::select,
                        clearMatch = viewModel::clearMatch,
                        chooseLine = viewModel::useOcrLine,
                        editLine = viewModel::editOcrLine,
                        skipLine = viewModel::skipOcrLine,
                        retryOcr = viewModel::retryOcr,
                        household = viewModel::setHousehold,
                        attach = viewModel::pickAttachment,
                        keepEvidence = viewModel::keepEvidence,
                        startCamera = viewModel::startCamera,
                        cameraResult = viewModel::cameraResult,
                        cameraFailed = viewModel::cameraFailed,
                        pickerFailed = viewModel::pickerFailed,
                        save = viewModel::save,
                        reset = viewModel::reset,
                    ), awaitingRetry = (pending as? UiState.Success)?.data == true, onBack = back)
                }
            }
        }
    }
    composable(today.routePattern, today.navArguments) { entry ->
        val focusedOccurrence by entry.savedStateHandle.getStateFlow<String?>("reminderOccurrence", null).collectAsStateWithLifecycle()
        var selectedOccurrence by rememberSaveable { mutableStateOf<String?>(null) }
        var selectedScheduleTab by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
        LaunchedEffect(focusedOccurrence) {
            focusedOccurrence?.let { selectedOccurrence = it }
        }
        val viewModel = hiltViewModel<MedicationTodayViewModel>()
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        val action by viewModel.action.collectAsStateWithLifecycle()
        val pending by viewModel.pending.collectAsStateWithLifecycle()
        val registrations by viewModel.registrations.collectAsStateWithLifecycle()
        var searching by rememberSaveable { mutableStateOf(false) }
        var query by rememberSaveable { mutableStateOf("") }
        var remindersOpen by rememberSaveable { mutableStateOf(false) }
        var remindersDegraded by remember { mutableStateOf(false) }
        val inventoryAction = if (viewModel.demo) ({ openInventory(DEMO_HOUSEHOLD_ID) }) else null
        S04Page(
            demo = viewModel.demo,
            searching = searching,
            onToggleSearch = { searching = !searching; if (!searching) query = "" },
            query = query,
            onQueryChange = { query = it },
            remindersDegraded = remindersDegraded,
            onBell = { remindersOpen = !remindersOpen },
        ) {
            action.errorRes?.let { G2Feedback(it, error = true) }
            G2Content(screen, R.string.g2_empty_intakes, viewModel::reload) { schedule ->
                G2RetryPending(pending, action.busyId != null, viewModel::retryPending)
                S04ReminderPermissions(expanded = remindersOpen, onDegraded = { remindersDegraded = it }, showReady = true, inexact = registrations.any { reminder ->
                    reminder.timing == com.glueck.app.core.contracts.ReminderTiming.INEXACT && schedule.rows.any { row ->
                        reminder.reminder.occurrenceId == reminder.scheduleId + "/" + row.occurrence.occurrenceId
                    }
                })
                if (schedule.reminderError) {
                    G2Feedback(R.string.g2_saved_reminder_error, error = true)
                    G2SecondaryButton(R.string.action_retry, viewModel::reload)
                }
                if (schedule.maySchedule && focusedOccurrence == null) ScheduleFromPrescription(schedule, action, viewModel)
                S04ScheduleSections(
                    schedule,
                    selectedOccurrence,
                    { occurrenceId ->
                        selectedOccurrence = occurrenceId
                        if (occurrenceId == null && focusedOccurrence != null) entry.savedStateHandle["reminderOccurrence"] = null
                    },
                    selectedScheduleTab,
                    { selectedScheduleTab = it },
                    query = query,
                    inventoryAction = inventoryAction,
                ) { section ->
                MedicationTodayContent(
                    section,
                    action,
                    onConfirm = { viewModel.confirm(it.occurrenceId, it.scheduleVersion) },
                    onSnooze = { viewModel.snooze(it.occurrenceId, it.scheduleVersion) },
                    now = LocalG2ReviewTime.current,
                    focusedOccurrence = focusedOccurrence,
                    onRevise = { row, at, dose -> viewModel.reviseSchedule(row.occurrenceId, row.scheduleVersion, at, dose) },
                )
                }

                if (schedule.maySchedule && focusedOccurrence != null) ScheduleFromPrescription(schedule, action, viewModel)
            }
        }
    }
    composable(stock.routePattern, stock.navArguments) {
        val viewModel = hiltViewModel<HouseholdInventoryViewModel>()
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        val purchases by viewModel.purchases.collectAsStateWithLifecycle()
        val action by viewModel.action.collectAsStateWithLifecycle()
        val pending by viewModel.pending.collectAsStateWithLifecycle()
        val inventoryDemo = hiltViewModel<G2HomeViewModel>().demo
        G2TitlePage(R.string.g2_s05_title, demo = inventoryDemo) {
            G2RetryPending(pending, action.busyId != null, viewModel::retryPending)
            G2Content(screen, R.string.g2_empty_stock, viewModel::reload) {
                HouseholdInventoryContent(it, onAddLot = if (inventoryDemo) ({ navController.navigateToScreen(importScreen, DEMO_PROFILE_ID) }) else null)
            }
            action.errorRes?.let { G2Feedback(it, error = true) }
            (purchases as? UiState.Error)?.messageResId?.let { G2Feedback(it, error = true) }
            (purchases as? UiState.Success)?.data?.forEach { draft ->
                key(draft.id) { PurchaseDraftForm(draft, action, viewModel::post) }
            }
        }
    }
    composable(transition.routePattern, transition.navArguments) {
        val viewModel = hiltViewModel<PrescriptionTransitionViewModel>()
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        S17Page(back, bottom = { S17Actions() }) {
            G2Content(screen, R.string.g2_empty_changeset, viewModel::reload) { PrescriptionTransitionContent(it) }
        }
    }
    composable(vaccination.routePattern, vaccination.navArguments) { entry ->
        val focusedId by entry.savedStateHandle.getStateFlow<String?>("reminderOccurrence", null).collectAsStateWithLifecycle()
        val viewModel = hiltViewModel<VaccinationLogViewModel>()
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        val action by viewModel.action.collectAsStateWithLifecycle()
        val pending by viewModel.pending.collectAsStateWithLifecycle()
        val preview by viewModel.preview.collectAsStateWithLifecycle()
        var vaxTab by rememberSaveable { mutableStateOf(0) }
        var vaxSearching by rememberSaveable { mutableStateOf(false) }
        var vaxQuery by rememberSaveable { mutableStateOf("") }
        var vaxBell by rememberSaveable { mutableStateOf(false) }
        val vaxData = (screen as? UiState.Success)?.data
        S04Page(
            demo = vaxData?.demo == true, title = R.string.screen_s21_title,
            searching = vaxSearching, onToggleSearch = { vaxSearching = !vaxSearching; if (!vaxSearching) vaxQuery = "" },
            query = vaxQuery, onQueryChange = { vaxQuery = it },
            remindersDegraded = false, onBell = { vaxBell = !vaxBell },
        ) {
            G2Content(screen, R.string.g2_empty_vax, viewModel::reload) { data ->
                var open by remember { mutableStateOf<Pair<String, DocumentRevisionRef>?>(null) }
                val openCertificate: (String, DocumentRevisionRef) -> Unit = { id, ref ->
                    open = id to ref
                    viewModel.openCertificate(id, ref)
                }
                if (data.demo) {
                    VaccinationFigmaContent(data, action, vaxTab, { vaxTab = it }, vaxQuery, viewModel::attach, viewModel::retryAttachment, openCertificate)
                } else {
                    S04ReminderPermissions(inexact = false)
                    S04ReminderPermissions(inexact = false, expanded = vaxBell, showReady = true)
                    G2RetryPending(pending, action.busyId != null, viewModel::retryPending)
                    if (data.reminderError) G2SecondaryButton(R.string.action_retry, viewModel::reload)
                    SavedVaccinations(data, action, focusedId, viewModel::add, viewModel::remind, openCertificate, viewModel::change)
                }
                preview?.let { image ->
                    CertificateDialog(image, viewModel::closeCertificate) { page ->
                        open?.let { (id, ref) -> viewModel.openCertificate(id, ref, page) }
                    }
                }
            }
        }
    }
}
