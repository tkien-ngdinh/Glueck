package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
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

/** G2 tab and five destinations using the route IDs and arguments from #35. */
fun NavGraphBuilder.g2MedicationGraph(navController: NavController) {
    val back: () -> Unit = { navController.popBackStackSafe() }
    val importScreen = GlueckScreen.byScreenId(ScreenId.S03)
    val today = GlueckScreen.byScreenId(ScreenId.S04)
    val stock = GlueckScreen.byScreenId(ScreenId.S05)
    val transition = GlueckScreen.byScreenId(ScreenId.S17)
    val vaccination = GlueckScreen.byScreenId(ScreenId.S21)
    val openInventory: () -> Unit = { navController.navigateToScreen(stock, DEMO_HOUSEHOLD_ID) }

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
                listOf(
                    importScreen to profileId,
                    today to profileId,
                    stock to DEMO_HOUSEHOLD_ID,
                    transition to DEMO_CHANGE_SET_ID,
                    vaccination to profileId,
                ).forEach { (screen, id) ->
                    G2SecondaryButton(screen.titleRes, { navController.navigateToScreen(screen, id) })
                }
            }
        }
    }
    composable(importScreen.routePattern, importScreen.navArguments) {
        val viewModel = hiltViewModel<MedicationImportViewModel>()
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        val form by viewModel.form.collectAsStateWithLifecycle()
        G2Page(importScreen.titleRes, back) {
            G2Content(screen, R.string.g2_unavailable, viewModel::reload) {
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
                    ocr = viewModel::simulateOcr,
                    attach = viewModel::pickAttachment,
                    save = viewModel::save,
                    reset = viewModel::reset,
                ))
            }
        }
    }
    composable(today.routePattern, today.navArguments) { entry ->
        val focusedOccurrence by entry.savedStateHandle.getStateFlow<String?>("reminderOccurrence", null).collectAsStateWithLifecycle()
        val viewModel = hiltViewModel<MedicationTodayViewModel>()
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        val action by viewModel.action.collectAsStateWithLifecycle()
        val registrations by viewModel.registrations.collectAsStateWithLifecycle()
        G2Page(today.titleRes, back) {
            G2Content(screen, R.string.g2_empty_intakes, viewModel::reload) { schedule ->
                S04ReminderPermissions(inexact = registrations.any { reminder ->
                    reminder.timing == com.glueck.app.core.contracts.ReminderTiming.INEXACT && schedule.rows.any { row ->
                        reminder.reminder.occurrenceId == reminder.scheduleId + "/" + row.occurrence.occurrenceId
                    }
                })
                MedicationTodayContent(
                    schedule,
                    action,
                    onConfirm = { viewModel.confirm(it.occurrenceId, it.scheduleVersion) },
                    onSnooze = { viewModel.snooze(it.occurrenceId, it.scheduleVersion) },
                    onInventory = openInventory,
                    focusedOccurrence = focusedOccurrence,
                )
            }
        }
    }
    composable(stock.routePattern, stock.navArguments) {
        val viewModel = hiltViewModel<HouseholdInventoryViewModel>()
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        G2Page(stock.titleRes, back) {
            G2Content(screen, R.string.g2_empty_stock, viewModel::reload) { HouseholdInventoryContent(it) }
        }
    }
    composable(transition.routePattern, transition.navArguments) {
        val viewModel = hiltViewModel<PrescriptionTransitionViewModel>()
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        G2Page(transition.titleRes, back) {
            G2Content(screen, R.string.g2_empty_changeset, viewModel::reload) { PrescriptionTransitionContent(it) }
        }
    }
    composable(vaccination.routePattern, vaccination.navArguments) {
        val viewModel = hiltViewModel<VaccinationLogViewModel>()
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        val action by viewModel.action.collectAsStateWithLifecycle()
        G2Page(vaccination.titleRes, back) {
            G2Content(screen, R.string.g2_empty_vax, viewModel::reload) {
                VaccinationLogContent(it, action, viewModel::attach, viewModel::retryAttachment)
            }
        }
    }
}
