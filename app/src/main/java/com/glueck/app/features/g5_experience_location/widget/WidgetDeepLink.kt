package com.glueck.app.features.g5_experience_location.widget

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.glueck.app.MainActivity
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import javax.inject.Inject
import javax.inject.Singleton

const val ACTION_OPEN_WIDGET_TARGET = "com.glueck.app.action.OPEN_WIDGET_TARGET"
const val EXTRA_WIDGET_SCREEN_ID = "com.glueck.app.extra.WIDGET_SCREEN_ID"
const val EXTRA_WIDGET_PROFILE_ID = "com.glueck.app.extra.WIDGET_PROFILE_ID"
const val EXTRA_WIDGET_ACCOUNT_ID = "com.glueck.app.extra.WIDGET_ACCOUNT_ID"
const val EXTRA_WIDGET_ID = "com.glueck.app.extra.WIDGET_ID"

data class PendingWidgetOpen(
    val appWidgetId: Int,
    val screenId: ScreenId,
    val profileId: String,
    val accountId: String,
)

data class WidgetVerifiedRoute(
    val screenId: ScreenId,
    val routeArg: String?,
)

internal val WIDGET_ALLOWED_SCREENS: Set<ScreenId> = setOf(
    ScreenId.S04,
    ScreenId.S06,
    ScreenId.S07,
    ScreenId.S12,
    ScreenId.S13,
    ScreenId.S24,
)

fun openWidgetTargetIntent(
    context: Context,
    appWidgetId: Int,
    screenId: ScreenId,
    profileId: String,
    accountId: String,
): Intent = Intent(context, MainActivity::class.java).apply {
    action = ACTION_OPEN_WIDGET_TARGET
    // Distinct URI per (appWidgetId, screenId) prevents PendingIntent collision on Wide widget buttons.
    data = "glueck://widget/$appWidgetId/${screenId.name}".toUri()
    `package` = context.packageName
    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    putExtra(EXTRA_WIDGET_ID, appWidgetId)
    putExtra(EXTRA_WIDGET_SCREEN_ID, screenId.name)
    putExtra(EXTRA_WIDGET_PROFILE_ID, profileId)
    putExtra(EXTRA_WIDGET_ACCOUNT_ID, accountId)
}

fun Intent.openWidgetTarget(expectedPackage: String): PendingWidgetOpen? {
    if (action != ACTION_OPEN_WIDGET_TARGET) return null
    if (`package` != null && `package` != expectedPackage) return null
    val screenName = getStringExtra(EXTRA_WIDGET_SCREEN_ID)?.takeIf { it.isNotBlank() } ?: return null
    val screenId = ScreenId.entries.firstOrNull { it.name == screenName } ?: return null
    if (screenId !in WIDGET_ALLOWED_SCREENS) return null
    val profileId = getStringExtra(EXTRA_WIDGET_PROFILE_ID)?.takeIf { it.isNotBlank() } ?: return null
    val accountId = getStringExtra(EXTRA_WIDGET_ACCOUNT_ID)?.takeIf { it.isNotBlank() } ?: return null
    val widgetId = getIntExtra(EXTRA_WIDGET_ID, -1)
    return PendingWidgetOpen(
        appWidgetId = widgetId,
        screenId = screenId,
        profileId = profileId,
        accountId = accountId,
    )
}

/**
 * Re-verifies active session identity and C02 permissions at widget tap time before opening
 * any destination screen. Never trusts cached widget extras as proof of authorization.
 */
@Singleton
class WidgetDeepLinkVerifier @Inject constructor(
    private val authRepository: AuthRepository,
    private val accessChecker: AccessChecker,
) {
    suspend fun verify(pending: PendingWidgetOpen): WidgetVerifiedRoute? {
        if (pending.screenId !in WIDGET_ALLOWED_SCREENS) return null
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank() || session.uid != pending.accountId) {
            return null
        }

        val requiredScope = when (pending.screenId) {
            ScreenId.S04 -> CareScope.MEDICATION
            ScreenId.S12 -> CareScope.EMERGENCY_CARD
            ScreenId.S24 -> CareScope.LOCATION_SHARING
            ScreenId.S06 -> CareScope.VISITS_REPORTS
            else -> CareScope.PROFILE_CORE
        }

        val allowed = accessChecker.checkAccess(
            actorId = session.uid,
            profileId = pending.profileId,
            scope = requiredScope,
            action = CareAction.READ,
        ).isSuccess

        if (!allowed) {
            return WidgetVerifiedRoute(screenId = ScreenId.S13, routeArg = null)
        }

        authRepository.setActiveProfileFor(session.uid, pending.profileId)
        val screen = GlueckScreen.byScreenId(pending.screenId)
        val arg = if (screen.argName == "profileId") pending.profileId else screen.defaultSampleArg
        return WidgetVerifiedRoute(screenId = pending.screenId, routeArg = arg)
    }
}
