package com.glueck.app.features.g1_profile_comms.ui.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.DisclaimerBanner
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.features.g1_profile_comms.ui.common.ActionRow
import com.glueck.app.features.g1_profile_comms.ui.common.BodyText
import com.glueck.app.features.g1_profile_comms.ui.common.CardColumn
import com.glueck.app.features.g1_profile_comms.ui.common.ChoiceChip
import com.glueck.app.features.g1_profile_comms.ui.common.G1Screen
import com.glueck.app.features.g1_profile_comms.ui.common.SectionTitle
import com.glueck.app.features.g1_profile_comms.ui.common.accountName

@Composable
fun G1HomeRoute(
    onOpen: (GlueckScreen, String?) -> Unit,
    viewModel: G1HomeViewModel = hiltViewModel(),
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val emailSignIn by viewModel.emailSignIn.collectAsStateWithLifecycle()
    G1HomeScreen(session, emailSignIn, viewModel::signIn, viewModel::signInWithEmail, viewModel::signOut, onOpen)
}

@Composable
private fun G1HomeScreen(
    session: UserSession,
    emailSignIn: EmailSignInState,
    onSignIn: (CareRole) -> Unit,
    onEmailSignIn: (String, String) -> Unit,
    onSignOut: () -> Unit,
    onOpen: (GlueckScreen, String?) -> Unit,
) {
    G1Screen(titleRes = R.string.module_g1_title, onBack = null) {
        CardColumn {
            SectionTitle(R.string.g1_home_session)
            BodyText(
                if (session.isSignedIn) {
                    stringResource(R.string.g1_home_signed_in_as, accountName(session.uid))
                } else {
                    stringResource(R.string.g1_home_signed_out)
                },
            )
            ActionRow {
                CareRole.entries.forEach { role ->
                    ChoiceChip(
                        label = accountName("fake-${role.name.lowercase()}-001"),
                        selected = session.isSignedIn && session.defaultRole == role,
                        onClick = { onSignIn(role) },
                    )
                }
            }
            if (session.isSignedIn) {
                GlueckButton(
                    text = stringResource(R.string.g1_home_sign_out),
                    onClick = onSignOut,
                    variant = GlueckButtonVariant.Secondary,
                )
            }
        }

        EmailSignInCard(emailSignIn, onEmailSignIn)

        // The profile screens follow the T01 active profile; the argument is only where they start.
        val profileId = session.activeProfileId ?: GlueckScreen.S01ProfileTimeline.defaultSampleArg
        Destination(GlueckScreen.S01ProfileTimeline) { onOpen(it, profileId) }
        Destination(GlueckScreen.S11TwoWayCall) { onOpen(it, it.defaultSampleArg) }
        Destination(GlueckScreen.S16PrivateSpace) { onOpen(it, null) }
        Destination(GlueckScreen.S18HelpRequest) { onOpen(it, it.defaultSampleArg) }
        Destination(GlueckScreen.S19OfflinePacks) { onOpen(it, profileId) }
        DisclaimerBanner()
    }
}

/** Real Firebase account sign-in (T01); the demo chips above are for the emulator only. */
@Composable
private fun EmailSignInCard(state: EmailSignInState, onSignIn: (String, String) -> Unit) {
    // Plain remember, not rememberSaveable: the password must not end up in saved instance state.
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    CardColumn {
        SectionTitle(R.string.g1_home_email_title)
        GlueckTextField(
            value = email,
            onValueChange = { email = it },
            label = stringResource(R.string.g1_home_email_label),
            enabled = !state.busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        GlueckTextField(
            value = password,
            onValueChange = { password = it },
            label = stringResource(R.string.g1_home_password_label),
            enabled = !state.busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
        )
        state.messageRes?.let { BodyText(stringResource(it), muted = true) }
        GlueckButton(
            text = stringResource(R.string.g1_home_email_sign_in),
            onClick = {
                onSignIn(email, password)
                password = ""
            },
            enabled = !state.busy && email.isNotBlank() && password.isNotEmpty(),
        )
    }
}

@Composable
private fun Destination(screen: GlueckScreen, onClick: (GlueckScreen) -> Unit) {
    GlueckCard(onClick = { onClick(screen) }) {
        Text(
            text = "${screen.screenId.name} · ${stringResource(screen.titleRes)}",
            style = MaterialTheme.typography.titleSmall,
        )
        BodyText(stringResource(screen.summaryRes), muted = true)
    }
}
