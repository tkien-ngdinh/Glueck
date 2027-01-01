package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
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
import com.glueck.app.core.notification.ReminderAction
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.navigateToTopLevelRoute
import com.glueck.app.core.navigation.popBackStackSafe
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.features.g2_medication.data.DEMO_CHANGE_SET_ID
import com.glueck.app.features.g2_medication.data.DEMO_HOUSEHOLD_ID
import com.glueck.app.features.g2_medication.data.DEMO_PROFILE_ID
import com.glueck.app.features.g2_medication.data.LATEST_TRANSITION
import com.glueck.app.features.g2_medication.data.demoStockMovement
import com.glueck.app.features.g1_profile_comms.ui.common.BackButton
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaPage
import com.glueck.app.features.g1_profile_comms.ui.common.Gap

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
                }
                G2SecondaryButton(transition.titleRes, {
                    navController.navigateToScreen(transition, if (viewModel.demo) DEMO_CHANGE_SET_ID else LATEST_TRANSITION)
                })
            }
            if (session.isSignedIn && !viewModel.demo) {
                var householdId by rememberSaveable(session.uid) { mutableStateOf("") }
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
        val paper by viewModel.paper.state.collectAsStateWithLifecycle()
        val ready = (screen as? UiState.Success)?.data == true
        FigmaPage {
            if (!ready) {
                BackButton(back)
                Gap(14)
            }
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
                        scope = viewModel::setScope,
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
                    ), awaitingRetry = (pending as? UiState.Success)?.data == true, paper = viewModel.paper.actions(paper), onBack = back)
                    PaperDialog(paper, viewModel.paper::page, viewModel.paper::close)
                }
            }
        }
    }
    composable(today.routePattern, today.navArguments) { entry ->
        val focusedOccurrence by entry.savedStateHandle.getStateFlow<String?>("reminderOccurrence", null).collectAsStateWithLifecycle()
        val reminderAction by entry.savedStateHandle.getStateFlow<String?>("reminderAction", null).collectAsStateWithLifecycle()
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
                    { selectedOccurrence = it },
                    selectedScheduleTab,
                    { selectedScheduleTab = it },
                    query = query,
                    inventoryAction = inventoryAction,
                )

                if (schedule.maySchedule && focusedOccurrence != null) ScheduleFromPrescription(schedule, action, viewModel)
            }
        }
        // Every write reads the schedule again. The page stays on the last one meanwhile, so a failed write keeps its form.
        var shown by remember { mutableStateOf<DaySchedule?>(null) }
        LaunchedEffect(screen) { if (screen != UiState.Loading) shown = (screen as? UiState.Success)?.data }
        val day = shown
        val row = day?.row(selectedOccurrence)
        if (day != null && row != null) key(row.occurrence.occurrenceId) {
            IntakePage(
                row, day,
                if (screen == UiState.Loading) action.copy(busyId = action.busyId ?: "reload") else action,
                OpenedFromReminder(reminderAction?.let(ReminderAction::valueOf)).takeIf { row.occurrence.occurrenceId == focusedOccurrence },
                IntakeCallbacks(
                    confirm = { viewModel.confirm(it.occurrenceId, it.scheduleVersion) },
                    snooze = { viewModel.snooze(it.occurrenceId, it.scheduleVersion) },
                    correct = { dose, reason -> viewModel.correct(dose.occurrenceId, dose.scheduleVersion, reason) },
                    revise = { dose, at, text -> viewModel.reviseSchedule(dose.occurrenceId, dose.scheduleVersion, at, text) },
                ),
            ) {
                selectedOccurrence = null
                entry.savedStateHandle["reminderOccurrence"] = null
                entry.savedStateHandle["reminderAction"] = null
            }
        }
    }
    composable(stock.routePattern, stock.navArguments) {
        val viewModel = hiltViewModel<HouseholdInventoryViewModel>()
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        val purchases by viewModel.purchases.collectAsStateWithLifecycle()
        val action by viewModel.action.collectAsStateWithLifecycle()
        val pending by viewModel.pending.collectAsStateWithLifecycle()
        val stockActions by viewModel.stockActions.collectAsStateWithLifecycle()
        val supply by viewModel.supply.collectAsStateWithLifecycle()
        val stockHistory by viewModel.history.collectAsStateWithLifecycle()
        val receipts by viewModel.receipts.collectAsStateWithLifecycle()
        val paper by viewModel.paper.state.collectAsStateWithLifecycle()
        val home = hiltViewModel<G2HomeViewModel>()
        val inventoryDemo = home.demo
        val stockCallbacks = (stockActions as? UiState.Success)?.data?.let { allowed ->
            StockCallbacks(
                mayWrite = allowed.mayWrite, canIssue = allowed.recipientProfileId != null, busy = action.busyId != null,
                issue = viewModel::issue, transfer = viewModel::transfer, stocktake = viewModel::stocktake,
                history = viewModel::openHistory,
            )
        }
        // A real household does not say which profile a receipt belongs to, so the active one is used.
        val session by home.session.collectAsStateWithLifecycle()
        val importProfile = if (inventoryDemo) DEMO_PROFILE_ID else session.activeProfileId
        val openImport: (() -> Unit)? = importProfile?.let { id -> { navController.navigateToScreen(importScreen, id) } }
        InventoryPage(inventoryDemo, openImport) {
            G2RetryPending(pending, action.busyId != null, viewModel::retryPending)
            G2Content(screen, R.string.g2_empty_stock, viewModel::reload) {
                HouseholdInventoryContent(
                    it,
                    movement = demoStockMovement.takeIf { inventoryDemo },
                    onAddLot = openImport,
                    onProfiles = if (inventoryDemo) ({ navController.navigateToTopLevelRoute(AppRoute.ProfilesComms) }) else null,
                    stock = stockCallbacks,
                    history = stockHistory,
                    onCloseHistory = viewModel::closeHistory,
                    supply = supply,
                    receipts = (receipts as? UiState.Success)?.data.orEmpty(),
                    paper = viewModel.paper.actions(paper),
                )
                PaperDialog(paper, viewModel.paper::page, viewModel.paper::close)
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
        val action by viewModel.action.collectAsStateWithLifecycle()
        val pending by viewModel.pending.collectAsStateWithLifecycle()
        val drafts by viewModel.drafts.collectAsStateWithLifecycle()
        val paper by viewModel.paper.state.collectAsStateWithLifecycle()
        val data = (screen as? UiState.Success)?.data
        val review = data?.review
        if (review != null) {
            TransitionReviewPage(
                review, data.mayWrite, action, waiting = (pending as? UiState.Success)?.data == true,
                callbacks = TransitionCallbacks(
                    draft = drafts::of, save = viewModel::save, apply = viewModel::apply, reload = viewModel::reload,
                    openSchedule = { navController.navigateToScreen(today, it) },
                ),
                onBack = back,
                paper = viewModel.paper.actions(paper),
            ) { G2RetryPending(pending, action.busyId != null, viewModel::retryPending) }
            PaperDialog(paper, viewModel.paper::page, viewModel.paper::close)
        } else {
            TransitionPage(back, data?.demo) {
                G2RetryPending(pending, action.busyId != null, viewModel::retryPending)
                G2Content(screen, if (viewModel.demo) R.string.g2_empty_changeset else R.string.g2_s17_empty, viewModel::reload) {
                    it.demo?.let { demo -> PrescriptionTransitionContent(demo) }
                }
            }
        }
    }
    composable(vaccination.routePattern, vaccination.navArguments) { entry ->
        val focusedId by entry.savedStateHandle.getStateFlow<String?>("reminderOccurrence", null).collectAsStateWithLifecycle()
        val viewModel = hiltViewModel<VaccinationLogViewModel>()
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        val work by viewModel.action.collectAsStateWithLifecycle()
        val pending by viewModel.pending.collectAsStateWithLifecycle()
        val paper by viewModel.paper.state.collectAsStateWithLifecycle()
        // Once a page is open the dialog shows its own error.
        val action = work.copy(errorRes = work.errorRes ?: paper?.takeIf { it.image == null }?.error?.g2ErrorRes())
        var vaxTab by rememberSaveable { mutableStateOf(0) }
        var vaxSearching by rememberSaveable { mutableStateOf(false) }
        var vaxQuery by rememberSaveable { mutableStateOf("") }
        var vaxBell by rememberSaveable { mutableStateOf(false) }
        val vaxData = (screen as? UiState.Success)?.data
        S04Page(
            demo = vaxData?.demo == true, title = R.string.screen_s21_title,
            searching = vaxSearching, onToggleSearch = { vaxSearching = !vaxSearching; if (!vaxSearching) vaxQuery = "" },
            query = vaxQuery, onQueryChange = { vaxQuery = it },
            // The dot marks planned doses in the FAKE log; a real profile reports reminder problems in its own panel.
            remindersDegraded = vaxData?.demo == true && vaxData.log.planned.isNotEmpty(), onBell = { vaxBell = !vaxBell },
        ) {
            G2Content(screen, R.string.g2_empty_vax, viewModel::reload) { data ->
                if (data.demo) {
                    S04ReminderPermissions(inexact = false, expanded = vaxBell, showReady = true)
                    VaccinationFigmaContent(data, action, vaxTab, { vaxTab = it }, vaxQuery, viewModel::attach, viewModel::retryAttachment, viewModel::openCertificate)
                } else {
                    S04ReminderPermissions(inexact = false, expanded = vaxBell, showReady = true)
                    G2RetryPending(pending, action.busyId != null, viewModel::retryPending)
                    if (data.reminderError) G2SecondaryButton(R.string.action_retry, viewModel::reload)
                    SavedVaccinations(data, action, focusedId, viewModel::add, viewModel::remind, viewModel::openCertificate, viewModel::change,
                        viewModel::review)
                }
                PaperDialog(paper, viewModel.paper::page, viewModel.paper::close)
            }
        }
    }
}
