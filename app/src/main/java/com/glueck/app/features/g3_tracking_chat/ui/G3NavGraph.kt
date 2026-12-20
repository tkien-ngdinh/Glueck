package com.glueck.app.features.g3_tracking_chat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.glueck.app.R
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckPackage
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.popBackStackSafe
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.features.g3_tracking_chat.data.FAMILY_CHANNEL
import com.glueck.app.features.g3_tracking_chat.data.G3Target
import com.glueck.app.features.g3_tracking_chat.data.G3_CHILD_PROFILE
import com.glueck.app.features.g3_tracking_chat.data.G3_DEMO_OWNER
import com.glueck.app.features.g3_tracking_chat.data.G3_DEMO_PROFILE
import com.glueck.app.features.g3_tracking_chat.viewmodel.G3SessionViewModel
import com.glueck.app.features.g3_tracking_chat.viewmodel.VisitViewModel

private data class G3Destination(val screen: ScreenId, val title: Int, val detail: Int, val arg: String)

private val destinations = listOf(
    G3Destination(ScreenId.S06, R.string.g3_visit, R.string.g3_visit_hint, "visit-01"),
    G3Destination(ScreenId.S07, R.string.g3_journal, R.string.g3_journal_hint, G3_DEMO_PROFILE),
    G3Destination(ScreenId.S08, R.string.g3_growth, R.string.g3_growth_hint, G3_CHILD_PROFILE),
    G3Destination(ScreenId.S20, R.string.g3_goals, R.string.g3_goals_hint, G3_DEMO_PROFILE),
    G3Destination(ScreenId.S25, R.string.g3_chat, R.string.g3_chat_hint, FAMILY_CHANNEL),
)

fun NavGraphBuilder.g3TrackingChatGraph(navController: NavController) {
    val back: () -> Unit = { navController.popBackStackSafe() }
    composable(AppRoute.HealthTracking.route) {
        G3SessionGate(stringResource(R.string.g3_home), requiresOwner = false, supportsLive = true) { session, demo ->
            G3Page(stringResource(R.string.g3_home)) {
                if (demo) G3Note(stringResource(R.string.g3_demo_data))
                // Keep every G3 screen discoverable. Screens without a live data source route to
                // an explicit unavailable state rather than disappearing from navigation.
                val available = destinations
                Column {
                    available.forEachIndexed { index, destination ->
                        if (index != 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Surface(
                            onClick = {
                                // S06 and S25 are keyed by visit / channel, not by profile.
                                val arg = if (demo || destination.screen == ScreenId.S25 || destination.screen == ScreenId.S06) destination.arg
                                else requireNotNull(session.activeProfileId)
                                navController.navigateToScreen(GlueckScreen.byScreenId(destination.screen), arg)
                            },
                            color = MaterialTheme.colorScheme.background,
                        ) {
                            val spacing = GlueckTheme.spacing
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = spacing.minTouchTarget * 1.4f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                    Text(stringResource(destination.title), style = MaterialTheme.typography.titleMedium)
                                    G3Note(stringResource(destination.detail))
                                }
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
    GlueckScreen.allScreens.filter { it.packageOwner == GlueckPackage.G3 }.forEach { screen ->
        val destination = destinations.first { it.screen == screen.screenId }
        composable(screen.routePattern, arguments = screen.navArguments) { entry ->
            val arg = screen.argName?.let { entry.arguments?.getString(it) }.orEmpty()
            val title = stringResource(destination.title)
            G3SessionGate(title, back, requiresOwner = screen.screenId != ScreenId.S06, supportsLive = screen.screenId.supportsLive) { session, demo ->
                if (!demo) {
                    val target = G3Target(session.uid, requireNotNull(session.activeProfileId))
                    val validArg = when (screen.screenId) {
                        ScreenId.S06 -> arg.isNotBlank()
                        ScreenId.S25 -> arg == FAMILY_CHANNEL
                        else -> arg == target.profileId
                    }
                    if (!validArg) {
                        G3Page(title, back) { G3Empty(stringResource(R.string.g3_permission)) }
                    } else key(target) {
                        when (screen.screenId) {
                            ScreenId.S06 -> {
                                val visit: VisitViewModel = hiltViewModel(key = "visit-${target.accountId}-${target.profileId}")
                                VisitRoute(
                                    profileId = target.profileId,
                                    visitId = arg,
                                    back = back,
                                    vm = visit,
                                    onOpenC17 = { navController.navigateToScreen(GlueckScreen.S17PrescriptionTransition) },
                                )
                            }
                            ScreenId.S07 -> LiveJournalRoute(target, back, g3ProfileName(target))
                            ScreenId.S08 -> LiveMaternalScreen(target, back, g3ProfileName(target), openVaccination = {
                                navController.navigateToScreen(GlueckScreen.S21VaccinationLog, target.profileId)
                            })
                            ScreenId.S25 -> LiveChatRoute(target, back)
                            else -> error("Unexpected live G3 screen: ${screen.screenId}")
                        }
                    }
                    return@G3SessionGate
                }
                when (screen.screenId) {
                    ScreenId.S06 -> {
                        val profileId = session.activeProfileId
                        if (profileId == null) {
                            G3Page(title, back) { G3Empty(stringResource(R.string.g3_permission)) }
                        } else {
                            val visit: VisitViewModel = hiltViewModel(key = "visit-${session.uid}-$profileId")
                            VisitRoute(
                                profileId = profileId,
                                visitId = arg,
                                back = back,
                                vm = visit,
                                onOpenC17 = { navController.navigateToScreen(GlueckScreen.S17PrescriptionTransition) },
                            )
                        }
                    }
                    ScreenId.S07 -> ProfileDemoRoute(arg, destination, back) { HealthJournalRoute(back) }
                    ScreenId.S08 -> ProfileDemoRoute(arg, destination, back) { MaternalChildRoute(back) }
                    ScreenId.S20 -> ProfileDemoRoute(arg, destination, back) { GoalsRoute(back) }
                    ScreenId.S25 -> ChatRoute(arg, back)
                    else -> error("Unexpected G3 screen: ${screen.screenId}")
                }
            }
        }
    }
}

@Composable
private fun ProfileDemoRoute(arg: String, destination: G3Destination, back: () -> Unit, content: @Composable () -> Unit) {
    val sample = GlueckScreen.byScreenId(destination.screen).defaultSampleArg
    if (arg == destination.arg || arg == sample) content()
    else G3Page(stringResource(destination.title), back) { G3Empty(stringResource(R.string.g3_missing_profile)) }
}

private val ScreenId.supportsLive: Boolean
    get() = this == ScreenId.S06 || this == ScreenId.S07 || this == ScreenId.S08 || this == ScreenId.S25

@Composable
private fun G3SessionGate(
    title: String,
    back: (() -> Unit)? = null,
    requiresOwner: Boolean = true,
    supportsLive: Boolean,
    viewModel: G3SessionViewModel = hiltViewModel(),
    content: @Composable (UserSession, Boolean) -> Unit,
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        when {
            !viewModel.isDemo -> {
                when {
                    !supportsLive -> G3Page(title, back) { G3Empty(stringResource(R.string.g3_source_unavailable)) }
                    !session.isSignedIn || session.activeProfileId == null ->
                        G3Page(title, back) { G3Empty(stringResource(R.string.g3_permission)) }
                    else -> content(session, false)
                }
            }
            !session.isSignedIn -> G3Page(title, back) {
                G3Note(stringResource(R.string.g3_demo_prompt))
                GlueckButton(stringResource(R.string.g3_open_demo), viewModel::openDemo)
            }
            requiresOwner && (session.uid != G3_DEMO_OWNER || session.activeProfileId != G3_DEMO_PROFILE) ->
                G3Page(title, back) { G3Empty(stringResource(R.string.g3_demo_owner_required)) }
            else -> content(session, true)
        }
    }
}

@Composable
private fun g3ProfileName(target: G3Target, vm: G3LiveViewModel = hiltViewModel()): String? {
    val name by produceState<String?>(null, target) {
        value = vm.profiles.profile(target.profileId).getOrNull()?.displayName?.takeIf(String::isNotBlank)
    }
    return name
}
