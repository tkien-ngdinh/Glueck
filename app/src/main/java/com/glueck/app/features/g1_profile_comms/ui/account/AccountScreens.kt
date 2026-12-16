package com.glueck.app.features.g1_profile_comms.ui.account

import com.glueck.app.features.g1_profile_comms.ui.common.figmaLabel
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glueck.app.BuildConfig
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.features.g1_profile_comms.ui.common.BackButton
import com.glueck.app.features.g1_profile_comms.ui.common.ChoiceChip
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaCard
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaPage
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g1_profile_comms.ui.common.PillButton
import com.glueck.app.features.g1_profile_comms.ui.common.PillField
import com.glueck.app.features.g1_profile_comms.ui.common.PillStyle
import com.glueck.app.features.g1_profile_comms.ui.common.RingBadge
import com.glueck.app.features.g1_profile_comms.ui.common.accountName
import com.glueck.app.features.g1_profile_comms.ui.common.brandMesh
import com.glueck.app.features.g1_profile_comms.ui.common.figmaText
import com.glueck.app.features.g1_profile_comms.ui.common.isDarkTheme
import com.glueck.app.features.g1_profile_comms.ui.common.sparkleMesh
import com.glueck.app.features.g1_profile_comms.ui.common.warmMesh
import com.glueck.app.features.g1_profile_comms.ui.home.EmailSignInState
import kotlinx.coroutines.delay

/*
 * APP-LOGIN, APP-SIGNUP, APP-FORGOT, APP-RESET-SENT and APP-VERIFY-EMAIL.
 *
 * T01 only offers email sign-in. The other actions open the next frame and say plainly that this
 * build sends no email, so nobody waits for a message that will not arrive.
 */

/** APP-LOGIN. The password lives only in this composition and is cleared once it is passed on. */
@Composable
fun LoginScreen(
    state: EmailSignInState,
    onBack: () -> Unit,
    onSignIn: (email: String, password: String) -> Unit,
    onDemoSignIn: (CareRole) -> Unit,
    onSignUp: () -> Unit,
    onForgot: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var remember by rememberSaveable { mutableStateOf(true) }
    var notice by rememberSaveable { mutableStateOf<Int?>(null) }
    var demoRoles by rememberSaveable { mutableStateOf(false) }

    AccountPage(
        onBack = onBack,
        testTag = "account_login",
        // Emulator and fake builds keep the five T01 roles one tap away; a cloud build has no shortcut.
        onBrandMark = if (BuildConfig.USE_FIREBASE_CLOUD) null else ({ demoRoles = true }),
        footer = {
            FooterLink(R.string.g1a_login_footer, R.string.g1a_signup_title, onSignUp)
        },
    ) {
        BrandHeading(R.string.g1a_login_title, -0.99f, R.string.g1a_login_subtitle, -0.34f)
        FigmaCard {
            Segments(onSignUp)
            Gap(16)
            PillField(
                label = stringResource(R.string.g1a_email),
                value = email,
                onValueChange = { email = it },
                placeholder = stringResource(R.string.g1a_email_hint),
                enabled = !state.busy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            )
            Gap(16)
            PillField(
                label = stringResource(R.string.g1a_password),
                value = password,
                onValueChange = { password = it },
                placeholder = stringResource(R.string.g1a_password_hint),
                enabled = !state.busy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
                labelEnd = {
                    Text(
                        stringResource(R.string.g1a_forgot_link),
                        style = figmaText(13, FontWeight.SemiBold, -0.5f),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.clickable(role = Role.Button, onClick = onForgot),
                    )
                },
            )
            // The 48dp row is centred on the frame's 20dp one, so it needs no gaps of its own.
            RememberRow(remember) { remember = it }
            state.messageRes?.let { Hint(stringResource(it)) }
            PillButton(
                text = stringResource(R.string.g1a_login),
                onClick = {
                    onSignIn(email.trim(), password)
                    password = ""
                },
                enabled = email.isNotBlank() && password.isNotEmpty(),
                loading = state.busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Gap(22)
        GoogleButton(177.dp) { notice = R.string.g1a_google_unavailable }
        notice?.let { Hint(stringResource(it)) }
    }
    if (demoRoles) {
        DemoAccounts(onDismiss = { demoRoles = false }) {
            demoRoles = false
            onDemoSignIn(it)
        }
    }
}

/** APP-SIGNUP. */
@Composable
fun SignUpScreen(onBack: () -> Unit, onLogin: () -> Unit, onCreate: (email: String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var agreed by rememberSaveable { mutableStateOf(false) }
    var notice by rememberSaveable { mutableStateOf<Int?>(null) }

    AccountPage(
        onBack = onBack,
        testTag = "account_signup",
        footer = { FooterLink(R.string.g1a_signup_footer, R.string.g1a_login, onLogin) },
    ) {
        BrandHeading(R.string.g1a_signup_title, -0.78f, R.string.g1a_signup_subtitle, -0.33f)
        FigmaCard {
            GoogleButton(159.dp) { notice = R.string.g1a_google_unavailable }
            notice?.let { Hint(stringResource(it)) }
            Gap(16)
            OrDivider()
            Gap(18)
            PillField(
                label = stringResource(R.string.g1a_name),
                value = name,
                onValueChange = { name = it },
                placeholder = stringResource(R.string.g1a_name_hint),
            )
            Gap(16)
            PillField(
                label = stringResource(R.string.g1a_email),
                value = email,
                onValueChange = { email = it },
                placeholder = stringResource(R.string.g1a_email_hint),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            )
            Gap(16)
            PillField(
                label = stringResource(R.string.g1a_password),
                value = password,
                onValueChange = { password = it },
                placeholder = stringResource(R.string.g1a_password_hint),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
            )
            TermsRow(agreed, { agreed = it }) { notice = R.string.g1a_terms_unavailable }
            PillButton(
                text = stringResource(R.string.g1a_signup_title),
                onClick = {
                    password = ""
                    onCreate(email.trim())
                },
                enabled = name.isNotBlank() && looksLikeEmail(email) && password.isNotEmpty() && agreed,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** APP-FORGOT. */
@Composable
fun ForgotPasswordScreen(onBack: () -> Unit, onLogin: () -> Unit, onSend: (email: String) -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }
    AccountPage(
        onBack = onBack,
        testTag = "account_forgot",
        brandMark = false,
        bottom = 41.dp,
        footer = {
            FooterLink(
                R.string.g1a_forgot_footer,
                R.string.g1a_back_to_login,
                onLogin,
                color = if (isDarkTheme) Color(0xFF8BE2E3) else Color(0xFF005556),
                prefixColor = figmaLabel,
            )
        },
    ) {
        BadgeHeading(R.drawable.ic_g1_key, R.string.g1a_forgot_title, -0.79f, badgeTop = 42)
        Subtitle(stringResource(R.string.g1a_forgot_subtitle), -0.4f, size = 14, color = figmaLabel)
        // The frame's two 14sp lines are 20dp apart, 2dp more than their line boxes.
        Gap(31)
        FigmaCard(padding = PaddingValues(start = 18.dp, end = 18.dp, top = 28.dp, bottom = 18.dp)) {
            PillField(
                label = stringResource(R.string.g1a_email),
                value = email,
                onValueChange = { email = it },
                placeholder = stringResource(R.string.g1a_email_hint),
                containerColor = Color.White.copy(alpha = if (isDarkTheme) 0.08f else 0.85f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            )
            Gap(16)
            PillButton(
                text = stringResource(R.string.g1a_send_link),
                onClick = { onSend(email.trim()) },
                enabled = looksLikeEmail(email),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** APP-RESET-SENT. */
@Composable
fun ResetSentScreen(email: String, onBack: () -> Unit, onLogin: () -> Unit) {
    var resent by rememberSaveable { mutableStateOf(false) }
    NoEmailToast()
    AccountPage(
        onBack = onBack,
        testTag = "account_reset_sent",
        brandMark = false,
        footer = {
            FooterLink(R.string.g1a_reset_footer, R.string.g1a_resend, { resent = true })
        },
    ) {
        BadgeHeading(R.drawable.ic_g1_lock, R.string.g1a_reset_title, -0.67f, badgeTop = 38, titleTop = 31)
        Subtitle(stringResource(R.string.g1a_reset_subtitle, email), -0.2f)
        Gap(26)
        FigmaCard(padding = PaddingValues(start = 18.dp, end = 18.dp, top = 38.dp, bottom = 18.dp)) {
            Text(
                stringResource(R.string.g1a_next_step),
                style = figmaText(13, FontWeight.Medium, -0.41f),
                color = figmaLabel,
            )
            Gap(10)
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, GlueckTheme.colors.cardBorder),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Box(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), Alignment.CenterStart) {
                    Text(
                        stringResource(R.string.g1a_open_link_step),
                        style = figmaText(16, FontWeight.Normal),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Gap(55)
            PillButton(
                text = stringResource(R.string.g1a_go_login),
                onClick = onLogin,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // Only after the user asked again, so the frame's default layout stays as drawn.
        if (resent) Hint(stringResource(R.string.g1a_no_email_sent))
    }
}

/** APP-VERIFY-EMAIL. */
@Composable
fun VerifyEmailScreen(email: String, onBack: () -> Unit, onVerified: () -> Unit, onChangeEmail: () -> Unit) {
    var round by rememberSaveable { mutableIntStateOf(0) }
    var seconds by rememberSaveable { mutableIntStateOf(RESEND_SECONDS) }
    LaunchedEffect(round) {
        while (seconds > 0) {
            delay(1_000)
            seconds--
        }
    }
    NoEmailToast()
    AccountPage(onBack = onBack, testTag = "account_verify", brandMark = false) {
        BadgeHeading(R.drawable.ic_g1_message, R.string.g1a_verify_title, -0.76f, badgeTop = 38, titleTop = 31)
        Subtitle(stringResource(R.string.g1a_verify_subtitle), -0.26f)
        Text(
            email,
            style = figmaText(15, FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
        )
        Gap(26)
        FigmaCard(padding = PaddingValues(start = 18.dp, end = 18.dp, top = 28.dp, bottom = 18.dp)) {
            SpamHint()
            Gap(16)
            PillButton(
                text = stringResource(R.string.g1a_verified),
                onClick = onVerified,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Gap(25)
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(25.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (seconds > 0) {
                Row {
                    Text(
                        stringResource(R.string.g1a_resend_after),
                        style = figmaText(14, FontWeight.Normal, -0.45f),
                        color = GlueckTheme.colors.textMuted,
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        "0:%02d".format(seconds),
                        style = figmaText(14, FontWeight.Bold, -0.35f),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            } else {
                LinkText(R.string.g1a_resend) {
                    seconds = RESEND_SECONDS
                    round++
                }
            }
            LinkText(R.string.g1a_change_email, onClick = onChangeEmail)
        }
        if (round > 0) Hint(stringResource(R.string.g1a_no_email_sent))
    }
}

/** Says on arrival that nothing was sent, without taking room in the frame's layout. */
@Composable
private fun NoEmailToast() {
    val context = LocalContext.current
    val text = stringResource(R.string.g1a_no_email_sent)
    LaunchedEffect(Unit) { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
}

private const val RESEND_SECONDS = 24

private fun looksLikeEmail(value: String): Boolean =
    value.trim().let { it.indexOf('@') > 0 && !it.endsWith('@') }

/** Back button, optional brand mark and the frame's 24dp side margins. */
@Composable
private fun AccountPage(
    onBack: () -> Unit,
    testTag: String,
    brandMark: Boolean = true,
    onBrandMark: (() -> Unit)? = null,
    bottom: Dp = 37.dp,
    footer: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val demoLabel = stringResource(R.string.g1_home_signed_out)
    FigmaPage(modifier = Modifier.testTag(testTag), horizontal = 24.dp, bottom = bottom, footer = footer) {
        Box(Modifier.fillMaxWidth().height(48.dp)) {
            BackButton(onBack)
            if (brandMark) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 2.dp)
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .brandMesh()
                        .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                        .then(
                            if (onBrandMark == null) {
                                Modifier
                            } else {
                                Modifier
                                    .testTag("account_demo_roles")
                                    .clickable(onClickLabel = demoLabel, role = Role.Button, onClick = onBrandMark)
                                    .semantics { contentDescription = demoLabel }
                            },
                        ),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_nav_tracking),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
        content()
    }
}

@Composable
private fun ColumnScope.BrandHeading(
    @StringRes title: Int,
    titleTracking: Float,
    @StringRes subtitle: Int,
    subtitleTracking: Float,
) {
    Gap(21)
    Title(title, titleTracking)
    Gap(7)
    Subtitle(stringResource(subtitle), subtitleTracking)
    Gap(24)
}

@Composable
private fun ColumnScope.BadgeHeading(
    @DrawableRes icon: Int,
    @StringRes title: Int,
    titleTracking: Float,
    badgeTop: Int,
    titleTop: Int = 27,
) {
    Gap(badgeTop)
    RingBadge(icon, { warmMesh() }, modifier = Modifier.align(Alignment.CenterHorizontally))
    Gap(titleTop)
    Title(title, titleTracking)
    Gap(7)
}

@Composable
private fun Title(@StringRes text: Int, tracking: Float) {
    Text(
        stringResource(text),
        style = figmaText(28, FontWeight.Bold, tracking),
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Subtitle(
    text: String,
    tracking: Float,
    size: Int = 15,
    color: Color = GlueckTheme.colors.textMuted,
) {
    Text(
        text,
        style = figmaText(size, FontWeight.Normal, tracking),
        color = color,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = figmaText(13, FontWeight.Normal, -0.4f),
        color = GlueckTheme.colors.textMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

@Composable
private fun LinkText(@StringRes text: Int, color: Color = Color.Unspecified, onClick: () -> Unit) {
    Text(
        stringResource(text),
        style = figmaText(14, FontWeight.SemiBold, -0.5f),
        color = if (color == Color.Unspecified) MaterialTheme.colorScheme.onBackground else color,
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FooterLink(
    @StringRes prefix: Int,
    @StringRes action: Int,
    onClick: () -> Unit,
    color: Color = Color.Unspecified,
    prefixColor: Color = GlueckTheme.colors.textMuted,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    ) {
        Text(
            stringResource(prefix),
            style = figmaText(14, FontWeight.Normal, -0.4f),
            color = prefixColor,
        )
        LinkText(action, color, onClick)
    }
}

/** "Log in | Create account" switch at the top of the sign-in card. */
@Composable
private fun Segments(onSignUp: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = if (isDarkTheme) Color(0xFF28282B) else Color(0xFFF2F4F7),
        modifier = Modifier.fillMaxWidth(),
    ) {
        // 40dp segments as framed; Compose still gives them a 48dp touch target.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Row(Modifier.padding(4.dp)) {
                Segment(R.string.g1a_login, selected = true, onClick = {})
                Segment(R.string.g1a_signup_title, selected = false, onClick = onSignUp)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Segment(
    @StringRes text: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 40.dp)
            .semantics {
                role = Role.Tab
                this.selected = selected
            },
    ) {
        Box(Modifier.padding(8.dp), Alignment.Center) {
            Text(
                stringResource(text),
                style = figmaText(14, FontWeight.SemiBold, -0.7f),
                color = if (selected) MaterialTheme.colorScheme.onSurface else figmaLabel,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CheckBoxMark(checked: Boolean, modifier: Modifier = Modifier) {
    // Slate 900 in light, #17B26A in dark, as the frames fill it.
    val fill = GlueckTheme.colors.switchActiveTrack
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(20.dp)
            .background(if (checked) fill else Color.Transparent, RoundedCornerShape(6.dp))
            .border(1.5.dp, if (checked) fill else GlueckTheme.colors.textMuted, RoundedCornerShape(6.dp)),
    ) {
        if (checked) {
            Icon(
                painterResource(R.drawable.ic_g1_check_small),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

@Composable
private fun RememberRow(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = GlueckTheme.spacing.minTouchTarget)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
    ) {
        Text(
            stringResource(R.string.g1a_remember),
            style = figmaText(14, FontWeight.Medium, -0.41f),
            color = GlueckTheme.colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        CheckBoxMark(checked)
    }
}

/** The box and the plain words tick the box; the two document names are links of their own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TermsRow(checked: Boolean, onChange: (Boolean) -> Unit, onOpenDocument: () -> Unit) {
    val description = listOf(
        R.string.g1a_terms_agree,
        R.string.g1a_terms,
        R.string.g1a_terms_and,
        R.string.g1a_privacy,
    ).map { stringResource(it) }.joinToString(" ")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = GlueckTheme.spacing.minTouchTarget),
    ) {
        CheckBoxMark(
            checked,
            Modifier
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
                .semantics { contentDescription = description },
        )
        Spacer(Modifier.width(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val toggle = Modifier.clickable { onChange(!checked) }
            val link = Modifier.clickable(role = Role.Button, onClick = onOpenDocument)
            listOf(
                Triple(R.string.g1a_terms_agree, false, -0.47f),
                Triple(R.string.g1a_terms, true, -0.72f),
                Triple(R.string.g1a_terms_and, false, -0.67f),
                Triple(R.string.g1a_privacy, true, -0.48f),
            ).forEach { (text, isLink, tracking) ->
                Text(
                    stringResource(text),
                    style = figmaText(13, if (isLink) FontWeight.SemiBold else FontWeight.Normal, tracking),
                    color = if (isLink) MaterialTheme.colorScheme.onSurface else GlueckTheme.colors.textMuted,
                    modifier = if (isLink) link else toggle,
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.GoogleButton(width: Dp, onClick: () -> Unit) {
    PillButton(
        text = stringResource(R.string.g1a_google),
        onClick = onClick,
        style = PillStyle.Outline,
        textSize = 15,
        icon = R.drawable.ic_g1_google,
        iconTint = Color.Unspecified,
        modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(min = width),
    )
}

@Composable
private fun OrDivider() {
    val line = GlueckTheme.colors.cardBorder
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(1.dp).background(line))
        Text(
            stringResource(R.string.g1a_or_email),
            style = figmaText(13, FontWeight.Normal, -0.5f),
            color = GlueckTheme.colors.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 9.dp),
        )
        Box(Modifier.weight(1f).height(1.dp).background(line))
    }
}

@Composable
private fun SpamHint() {
    val dark = isDarkTheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .background(
                if (dark) Color(0xFF078A89).copy(alpha = 0.10f) else Color(0xFFF5F8FF),
                RoundedCornerShape(20.dp),
            )
            .border(
                1.dp,
                if (dark) Color(0xFF007678).copy(alpha = 0.35f) else Color(0xFFE0E7FF),
                RoundedCornerShape(20.dp),
            )
            .padding(horizontal = 13.dp, vertical = 8.dp),
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).sparkleMesh(), Alignment.Center) {
            Icon(painterResource(R.drawable.ic_sparkle), null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.g1a_spam_hint),
            style = figmaText(13, FontWeight.Normal, -0.45f),
            color = GlueckTheme.colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
    }
}

/** APP-LOGIN quick pick of the five T01 roles, opened from the brand mark. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun DemoAccounts(onDismiss: () -> Unit, onSignIn: (CareRole) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            Text(
                stringResource(R.string.g1_home_signed_out),
                style = figmaText(13, FontWeight.Normal, -0.4f),
                color = GlueckTheme.colors.textMuted,
            )
            Gap(8)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CareRole.entries.forEach { role ->
                    ChoiceChip(
                        label = accountName("fake-${role.name.lowercase()}-001"),
                        selected = false,
                        onClick = { onSignIn(role) },
                    )
                }
            }
        }
    }
}
