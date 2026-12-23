package com.glueck.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.features.g1_profile_comms.ui.account.ForgotPasswordScreen
import com.glueck.app.features.g1_profile_comms.ui.account.LoginScreen
import com.glueck.app.features.g1_profile_comms.ui.account.ResetSentScreen
import com.glueck.app.features.g1_profile_comms.ui.account.SignUpScreen
import com.glueck.app.features.g1_profile_comms.ui.account.VerifyEmailScreen
import com.glueck.app.features.g1_profile_comms.ui.home.EmailSignInState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.hilt.navigation.compose.hiltViewModel
import com.glueck.app.features.g1_profile_comms.ui.account.AccountViewModel
import com.glueck.app.features.g1_profile_comms.ui.account.getGoogleIdToken
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat

private const val INTRO_PREFS = "glueck_launch_prefs"
private const val INTRO_COMPLETE_KEY = "intro_complete"

@Composable
internal fun GlueckLaunchGate(
    auth: AuthRepository,
    dataSourceMode: DataSourceMode,
    forceEnterApp: Boolean = false,
    account: AccountViewModel = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val holdSplashForCapture = BuildConfig.DEBUG &&
        context.findActivity()?.intent?.getBooleanExtra("issue77_capture_splash", false) == true
    val forceIntroForCapture = BuildConfig.DEBUG &&
        context.findActivity()?.intent?.getBooleanExtra("issue77_capture_intro", false) == true
    val session by auth.currentSession.collectAsStateWithLifecycle()
    val signedIn = session.isSignedIn && !session.needsEmailVerification
    val needsProfile = signedIn && dataSourceMode != DataSourceMode.FAKE && session.activeProfileId == null
    val accountScope = rememberCoroutineScope()
    var profileRetry by remember { mutableIntStateOf(0) }
    var profileFailed by remember(session.uid) { mutableStateOf(false) }
    LaunchedEffect(session.uid, needsProfile, profileRetry, forceEnterApp) {
        if (needsProfile && !forceEnterApp) {
            profileFailed = false
            profileFailed = account.prepareProfile(session).isFailure
        }
    }
    val preferences = remember(context) { context.getSharedPreferences(INTRO_PREFS, 0) }
    val window = remember(context) { context.findActivity()?.window }
    var introComplete by rememberSaveable {
        mutableStateOf(preferences.getBoolean(INTRO_COMPLETE_KEY, false))
    }
    var showSplash by rememberSaveable { mutableStateOf(true) }
    var loginFromIntro by rememberSaveable { mutableStateOf(false) }
    val onAccountScreens = !forceEnterApp && !signedIn &&
        (session.needsEmailVerification || !showSplash && (introComplete || loginFromIntro))
    val immersive = !forceEnterApp && !signedIn && !onAccountScreens

    DisposableEffect(window, view, immersive) {
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val systemBars = WindowInsetsCompat.Type.systemBars()
        val wereVisible = ViewCompat.getRootWindowInsets(view)?.isVisible(systemBars) ?: true
        controller?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (immersive) controller?.hide(systemBars) else controller?.show(systemBars)
        onDispose {
            if (wereVisible == false) controller?.hide(systemBars) else controller?.show(systemBars)
        }
    }

    LaunchedEffect(holdSplashForCapture) {
        delay(if (holdSplashForCapture) 30_000 else 850)
        showSplash = false
    }
    LaunchedEffect(session.isSignedIn, forceIntroForCapture) {
        if (session.isSignedIn && !forceIntroForCapture) {
            introComplete = true
            preferences.edit { putBoolean(INTRO_COMPLETE_KEY, true) }
        }
    }

    when {
        forceEnterApp -> content()
        holdSplashForCapture -> GlueckSplashScreen()
        forceIntroForCapture -> GlueckIntroPager(
            onSkip = {
                preferences.edit { putBoolean(INTRO_COMPLETE_KEY, true) }
                introComplete = true
            },
            onSignIn = {
                preferences.edit { putBoolean(INTRO_COMPLETE_KEY, true) }
                introComplete = true
                loginFromIntro = true
            },
        )
        needsProfile -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (profileFailed) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.g1a_profile_sync_failed))
                    Button(onClick = { profileRetry++ }) { Text(stringResource(R.string.g1a_retry)) }
                    Button(onClick = { accountScope.launch { auth.signOut() } }) {
                        Text(stringResource(R.string.g1a_back_to_login))
                    }
                }
            } else {
                CircularProgressIndicator()
            }
        }
        signedIn -> content()
        showSplash && !session.needsEmailVerification -> GlueckSplashScreen()
        !session.needsEmailVerification && !introComplete && !loginFromIntro -> GlueckIntroPager(
            onSkip = {
                preferences.edit { putBoolean(INTRO_COMPLETE_KEY, true) }
                introComplete = true
            },
            onSignIn = {
                preferences.edit { putBoolean(INTRO_COMPLETE_KEY, true) }
                introComplete = true
                loginFromIntro = true
            },
        )
        else -> GlueckAccountLaunchFlow(
            auth = auth,
            onBack = {
                loginFromIntro = false
                introComplete = false
                preferences.edit { putBoolean(INTRO_COMPLETE_KEY, false) }
            },
        )
    }
}

@Composable
private fun GlueckSplashScreen() {
    Image(
        painter = painterResource(R.drawable.launch_splash),
        contentDescription = stringResource(R.string.launch_splash_description),
        contentScale = ContentScale.FillBounds,
        modifier = Modifier.fillMaxSize(),
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun GlueckIntroPager(
    onSkip: () -> Unit,
    onSignIn: () -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val spacing = GlueckTheme.spacing
    val firstArtwork = painterResource(R.drawable.intro_01_hero)
    val artworkWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val artHeight = artworkWidth /
        (firstArtwork.intrinsicSize.width / firstArtwork.intrinsicSize.height)
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val pageBackground = if (isLight) Color(0xFFF4F4F5) else Color(0xFF131212)
    val titleColor = if (isLight) Color(0xFF101827) else Color(0xFFF5F5F7)
    val bodyColor = if (isLight) Color(0xFF667085) else Color(0xFF9A9AA1)
    val selectedDotColor = if (isLight) Color(0xFF101827) else Color(0xFFF5F5F7)
    val unselectedDotColor = Color(0xFFD0D5DD)
    val primaryButtonColor = if (isLight) Color(0xFF101827) else Color(0xFF006B6D)
    val secondaryButtonColor = if (isLight) Color.White else Color(0xFF1C1C1E)
    val secondaryButtonContentColor = if (isLight) Color(0xFF101827) else Color(0xFFF5F5F7)
    val secondaryButtonBorder = if (isLight) Color(0xFFE5E7EB) else Color(0xFF2E2E32)

    Column(
        modifier = Modifier.fillMaxSize().background(pageBackground),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth().height(artHeight),
            beyondViewportPageCount = 1,
        ) { page ->
            IntroPageArtwork(page = page, onSkip = onSkip)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 24.dp)
                .padding(top = 24.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(3) { page ->
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(
                                    if (page == pagerState.currentPage) selectedDotColor else unselectedDotColor,
                                )
                                .size(width = if (page == pagerState.currentPage) 24.dp else 7.dp, height = 7.dp),
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    text = stringResource(
                        listOf(R.string.launch_intro_1_title, R.string.launch_intro_2_title, R.string.launch_intro_3_title)[pagerState.currentPage],
                    ),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 28.sp,
                        lineHeight = 36.sp,
                        letterSpacing = (-0.56).sp,
                    ),
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = stringResource(
                        listOf(R.string.launch_intro_1_body, R.string.launch_intro_2_body, R.string.launch_intro_3_body)[pagerState.currentPage],
                    ),
                    style = GlueckTextStyles.body15Regular,
                    color = bodyColor,
                )
            }
            Column {
                Button(
                    onClick = {
                        if (pagerState.currentPage < 2) scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        else onSignIn()
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primaryButtonColor,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                ) {
                    Text(
                        stringResource(if (pagerState.currentPage == 2) R.string.launch_start else R.string.launch_continue),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Spacer(Modifier.height(spacing.sm))
                Button(
                    onClick = onSignIn,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = secondaryButtonColor,
                        contentColor = secondaryButtonContentColor,
                    ),
                    border = BorderStroke(1.dp, secondaryButtonBorder),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) {
                    Text(stringResource(R.string.launch_sign_in), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun IntroPageArtwork(page: Int, onSkip: () -> Unit) {
    val skipDescription = stringResource(R.string.launch_skip)
    val image = listOf(R.drawable.intro_01_hero, R.drawable.intro_02_hero, R.drawable.intro_03_hero)[page]
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Image(
            painter = painterResource(image),
            contentDescription = stringResource(
                listOf(R.string.launch_intro_1_description, R.string.launch_intro_2_description, R.string.launch_intro_3_description)[page],
            ),
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 48.dp, end = 24.dp)
                .size(48.dp)
                .semantics {
                    contentDescription = skipDescription
                    role = Role.Button
                }
                .clickable(onClick = onSkip),
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private enum class LaunchAccountStep {
    LOGIN, SIGN_UP, FORGOT, RESET_SENT, VERIFY_EMAIL,
}

@Composable
internal fun GlueckAccountLaunchFlow(
    auth: AuthRepository,
    onBack: () -> Unit,
    initialRoute: String = "login",
    initialEmail: String = "",
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val session by auth.currentSession.collectAsStateWithLifecycle()
    var step by rememberSaveable {
        mutableStateOf(when (initialRoute) {
            "signup" -> LaunchAccountStep.SIGN_UP
            "forgot" -> LaunchAccountStep.FORGOT
            "reset-sent" -> LaunchAccountStep.RESET_SENT
            "verify" -> LaunchAccountStep.VERIFY_EMAIL
            else -> LaunchAccountStep.LOGIN
        })
    }
    var pendingEmail by rememberSaveable { mutableStateOf(initialEmail) }
    var state by remember { mutableStateOf(EmailSignInState()) }
    var resendRound by rememberSaveable { mutableIntStateOf(0) }

    fun show(next: LaunchAccountStep) {
        state = EmailSignInState()
        step = next
    }

    fun submit(error: Int = R.string.launch_sign_in_error, action: suspend () -> Int?) {
        if (state.busy) return
        state = EmailSignInState(busy = true)
        scope.launch {
            val message = try {
                action()
            } catch (cancelled: GetCredentialCancellationException) {
                null
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error
            }
            state = EmailSignInState(messageRes = message)
        }
    }

    fun leaveVerification(next: LaunchAccountStep) = submit {
        if (session.needsEmailVerification) auth.signOut().getOrThrow()
        show(next)
        null
    }

    val google: () -> Unit = {
        submit(R.string.g1a_google_failed) {
            val activity = context.findActivity()
            val token = activity?.let { getGoogleIdToken(it) }
            if (token == null) {
                R.string.g1a_google_config_missing
            } else {
                auth.signInWithGoogle(token).getOrThrow()
                null
            }
        }
    }

    // Firebase creates a session before the verification email is sent.
    val visibleStep = if (session.needsEmailVerification) LaunchAccountStep.VERIFY_EMAIL else step
    when (visibleStep) {
        LaunchAccountStep.LOGIN -> LoginScreen(
            state = state,
            onBack = onBack,
            onSignIn = { email, password -> submit { auth.signInWithEmail(email, password).getOrThrow(); null } },
            onDemoSignIn = { role -> submit { auth.signInDemo(role).getOrThrow(); null } },
            onSignUp = { show(LaunchAccountStep.SIGN_UP) },
            onForgot = { show(LaunchAccountStep.FORGOT) },
            onGoogle = google,
        )
        LaunchAccountStep.SIGN_UP -> SignUpScreen(
            state = state,
            onBack = { show(LaunchAccountStep.LOGIN) },
            onLogin = { show(LaunchAccountStep.LOGIN) },
            onCreate = { email, password, name ->
                submit(R.string.g1a_signup_failed) {
                    auth.registerEmail(email, password, name).getOrThrow()
                    val sent = auth.sendEmailVerification().isSuccess
                    if (sent) resendRound++
                    if (sent) null else R.string.g1a_send_failed
                }
            },
            onGoogle = google,
        )
        LaunchAccountStep.FORGOT -> ForgotPasswordScreen(
            state = state,
            onBack = { show(LaunchAccountStep.LOGIN) },
            onLogin = { show(LaunchAccountStep.LOGIN) },
            onSend = { email ->
                submit(R.string.g1a_send_failed) {
                    auth.sendPasswordReset(email).getOrThrow()
                    pendingEmail = email
                    step = LaunchAccountStep.RESET_SENT
                    null
                }
            },
        )
        LaunchAccountStep.RESET_SENT -> ResetSentScreen(
            email = pendingEmail,
            state = state,
            onBack = { show(LaunchAccountStep.FORGOT) },
            onLogin = { show(LaunchAccountStep.LOGIN) },
            onResend = {
                submit(R.string.g1a_send_failed) {
                    auth.sendPasswordReset(pendingEmail).getOrThrow()
                    R.string.g1a_reset_resent
                }
            },
        )
        LaunchAccountStep.VERIFY_EMAIL -> VerifyEmailScreen(
            email = session.email.ifBlank { pendingEmail },
            state = state,
            resendRound = resendRound,
            onBack = { leaveVerification(LaunchAccountStep.LOGIN) },
            onVerified = {
                submit {
                    if (auth.refreshEmailVerification().getOrThrow()) null else R.string.g1a_verify_pending
                }
            },
            onChangeEmail = { leaveVerification(LaunchAccountStep.SIGN_UP) },
            onResend = {
                submit(R.string.g1a_send_failed) {
                    auth.sendEmailVerification().getOrThrow()
                    resendRound++
                    R.string.g1a_verification_sent
                }
            },
        )
    }
}
