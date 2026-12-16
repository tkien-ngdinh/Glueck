package com.glueck.app.features.g1_profile_comms.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.navigateToTopLevelRoute
import com.glueck.app.core.ui.HideBottomBar
import com.glueck.app.core.navigation.popBackStackSafe
import com.glueck.app.features.g1_profile_comms.ui.call.CallRoute
import com.glueck.app.features.g1_profile_comms.ui.help.HelpRoute
import com.glueck.app.features.g1_profile_comms.ui.account.ForgotPasswordScreen
import com.glueck.app.features.g1_profile_comms.ui.account.LoginScreen
import com.glueck.app.features.g1_profile_comms.ui.account.ResetSentScreen
import com.glueck.app.features.g1_profile_comms.ui.account.SignUpScreen
import com.glueck.app.features.g1_profile_comms.ui.account.VerifyEmailScreen
import com.glueck.app.features.g1_profile_comms.ui.home.G1HomeViewModel
import com.glueck.app.features.g1_profile_comms.ui.offline.OfflinePackRoute
import com.glueck.app.features.g1_profile_comms.ui.privacy.PrivateSpaceRoute
import com.glueck.app.features.g1_profile_comms.ui.profile.ProfileRoute

/** The G1 tab, its five screens and the account screens. Route patterns stay those of [GlueckScreen]. */
fun NavGraphBuilder.g1ProfileCommsGraph(navController: NavController) {
    val back: () -> Unit = { navController.popBackStackSafe() }
    // Look screens up through the companion: touching a GlueckScreen object before the companion
    // is initialized makes `allScreens` contain null and crashes the app at start.
    val profile = GlueckScreen.byScreenId(ScreenId.S01)
    val call = GlueckScreen.byScreenId(ScreenId.S11)
    val privacy = GlueckScreen.byScreenId(ScreenId.S16)
    val help = GlueckScreen.byScreenId(ScreenId.S18)
    val offline = GlueckScreen.byScreenId(ScreenId.S19)

    val openScreen: (GlueckScreen, String?) -> Unit = { screen, arg -> navController.navigateToScreen(screen, arg) }
    val toLogin: () -> Unit = { navController.popBackStack(AppRoute.ProfilesComms.route, inclusive = false) }
    fun open(route: String) = navController.navigate(route) { launchSingleTop = true }

    // The tab is APP-LOGIN while signed out and S01 once there is a session.
    composable(AppRoute.ProfilesComms.route) {
        ProfilesTab(
            onOpen = openScreen,
            onSignedInByEmail = { navController.navigateToTopLevelRoute(AppRoute.FamilyHome) },
            onLeave = { navController.navigateToTopLevelRoute(AppRoute.FamilyHome) },
            onSignUp = { open(AccountRoutes.SIGN_UP) },
            onForgot = { open(AccountRoutes.FORGOT) },
        )
    }
    composable(AccountRoutes.SIGN_UP) {
        SignUpScreen(onBack = back, onLogin = toLogin, onCreate = { open(AccountRoutes.verify(it)) })
    }
    composable(AccountRoutes.FORGOT) {
        ForgotPasswordScreen(onBack = back, onLogin = toLogin, onSend = { open(AccountRoutes.resetSent(it)) })
    }
    composable(AccountRoutes.RESET_SENT, arguments = AccountRoutes.emailArguments) { entry ->
        ResetSentScreen(email = entry.arguments?.getString("email").orEmpty(), onBack = back, onLogin = toLogin)
    }
    composable(AccountRoutes.VERIFY, arguments = AccountRoutes.emailArguments) { entry ->
        VerifyEmailScreen(
            email = entry.arguments?.getString("email").orEmpty(),
            onBack = back,
            onVerified = toLogin,
            onChangeEmail = back,
        )
    }
    g1Screen(profile) { ProfileRoute(onOpen = openScreen) }
    g1Screen(call) { CallRoute(onBack = back) }
    g1Screen(privacy) { PrivateSpaceRoute(onBack = back) }
    g1Screen(help) {
        HelpRoute(
            onBack = back,
            onOpenCall = { navController.navigateToScreen(call, it) },
            onOpenChat = {
                val chat = GlueckScreen.byScreenId(ScreenId.S25)
                navController.navigateToScreen(chat, chat.defaultSampleArg)
            },
        )
    }
    g1Screen(offline) { OfflinePackRoute(onBack = back) }
}

@Composable
private fun ProfilesTab(
    onOpen: (GlueckScreen, String?) -> Unit,
    onSignedInByEmail: () -> Unit,
    onLeave: () -> Unit,
    onSignUp: () -> Unit,
    onForgot: () -> Unit,
    viewModel: G1HomeViewModel = hiltViewModel(),
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val emailSignIn by viewModel.emailSignIn.collectAsStateWithLifecycle()
    // Only the email form leads on to the home tab; a demo role stays here and shows S01.
    var emailSubmitted by rememberSaveable { mutableStateOf(false) }

    if (session.isSignedIn) {
        if (emailSubmitted) {
            LaunchedEffect(Unit) {
                emailSubmitted = false
                onSignedInByEmail()
            }
        }
        ProfileRoute(onOpen = onOpen)
    } else {
        HideBottomBar()
        LoginScreen(
            state = emailSignIn,
            onBack = onLeave,
            onSignIn = { email, password ->
                emailSubmitted = true
                viewModel.signInWithEmail(email, password)
            },
            onDemoSignIn = {
                emailSubmitted = false
                viewModel.signIn(it)
            },
            onSignUp = onSignUp,
            onForgot = onForgot,
        )
    }
}

/** Account frames that have their own route. None of them ever carries a password. */
object AccountRoutes {
    const val SIGN_UP = "account/signup"
    const val FORGOT = "account/forgot"
    const val RESET_SENT = "account/reset-sent?email={email}"
    const val VERIFY = "account/verify?email={email}"

    val emailArguments = listOf(
        navArgument("email") {
            type = NavType.StringType
            defaultValue = ""
        },
    )

    fun resetSent(email: String) = "account/reset-sent?email=${Uri.encode(email)}"

    fun verify(email: String) = "account/verify?email=${Uri.encode(email)}"
}

/** Routes whose frames draw their own header, so the shell's top bar stays away. */
fun isG1FullScreenRoute(route: String?): Boolean = route != null && (
    route == AppRoute.ProfilesComms.route ||
        route.startsWith("account/") ||
        listOf(ScreenId.S01, ScreenId.S11, ScreenId.S16, ScreenId.S18, ScreenId.S19)
            .any { GlueckScreen.byScreenId(it).routePattern == route }
    )

/** The only G1 routes whose frames keep the bottom bar. */
fun isG1RouteWithBottomBar(route: String?): Boolean =
    route == AppRoute.ProfilesComms.route || route == GlueckScreen.byScreenId(ScreenId.S01).routePattern

private fun NavGraphBuilder.g1Screen(
    screen: GlueckScreen,
    content: @Composable () -> Unit,
) {
    composable(route = screen.routePattern, arguments = screen.navArguments) { content() }
}
