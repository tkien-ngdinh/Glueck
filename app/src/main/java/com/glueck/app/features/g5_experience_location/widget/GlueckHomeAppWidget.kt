package com.glueck.app.features.g5_experience_location.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider as GlanceColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.navigation.ScreenId
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetGlanceEntryPoint {
    fun authRepository(): AuthRepository
    fun configStore(): WidgetConfigStore
    fun snapshotBuilder(): WidgetSnapshotBuilder
    fun widgetCoordinator(): GlueckWidgetCoordinator
    fun refreshScheduler(): WidgetRefreshScheduler
}

class RefreshWidgetActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val entry = EntryPointAccessors.fromApplication(
            context.applicationContext,
            WidgetWorkerEntryPoint::class.java,
        )
        runCatching { entry.widgetCoordinator().refreshAllWidgets() }
    }
}

internal fun resolveRenderedWidgetSnapshot(
    appWidgetId: Int,
    config: WidgetConfiguration?,
    storedSnapshot: WidgetSnapshot?,
    sessionSignedIn: Boolean,
    snapshotBuilder: WidgetSnapshotBuilder,
): WidgetSnapshot {
    val layoutStyle = config?.layoutStyle ?: storedSnapshot?.layoutStyle ?: WidgetLayoutStyle.WIDE
    if (!sessionSignedIn) {
        return snapshotBuilder.lockedSnapshot(
            appWidgetId = appWidgetId,
            layoutStyle = layoutStyle,
            state = WidgetSnapshotState.LOCKED_SIGNED_OUT,
        )
    }
    if (
        config == null ||
        storedSnapshot == null ||
        storedSnapshot.state == WidgetSnapshotState.LOCKED_SIGNED_OUT ||
        storedSnapshot.state == WidgetSnapshotState.LOCKED_NO_ACCESS
    ) {
        return snapshotBuilder.lockedSnapshot(
            appWidgetId = appWidgetId,
            layoutStyle = layoutStyle,
            state = WidgetSnapshotState.NEEDS_CONFIG,
        )
    }
    return snapshotBuilder.markStaleIfExpired(storedSnapshot)
}

/**
 * C13 Jetpack Glance AppWidget with 2 responsive layouts (Compact 2x2 and Wide 4x2) plus a locked
 * signed-out / revoked-access state.
 *
 * Read-only projection: tapping any action opens the app to re-verify auth and C02 permissions.
 * Never confirms medication intakes directly from the home screen.
 */
class GlueckHomeAppWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(COMPACT_SIZE, WIDE_SIZE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entry = EntryPointAccessors.fromApplication(
            context.applicationContext,
            WidgetGlanceEntryPoint::class.java,
        )
        val configStore = entry.configStore()
        val snapshotBuilder = entry.snapshotBuilder()

        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val config = configStore.getConfiguration(appWidgetId)
        val storedSnapshot = configStore.getSnapshot(appWidgetId)
        val snapshot = resolveRenderedWidgetSnapshot(
            appWidgetId = appWidgetId,
            config = config,
            storedSnapshot = storedSnapshot,
            sessionSignedIn = entry.authRepository().currentSession.value.isSignedIn,
            snapshotBuilder = snapshotBuilder,
        )
        val hideSensitive = config?.hideSensitiveDetails ?: true

        provideContent {
            GlanceTheme {
                GlueckHomeWidgetContent(
                    snapshot = snapshot,
                    hideSensitive = hideSensitive,
                )
            }
        }
    }

    override suspend fun onDelete(context: Context, glanceId: GlanceId) {
        val entry = EntryPointAccessors.fromApplication(
            context.applicationContext,
            WidgetGlanceEntryPoint::class.java,
        )
        val appWidgetId = runCatching {
            GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        }.getOrNull()
        if (appWidgetId != null && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            entry.configStore().deleteWidget(appWidgetId)
        }
        super.onDelete(context, glanceId)
    }

    companion object {
        val COMPACT_SIZE = DpSize(130.dp, 130.dp)
        val WIDE_SIZE = DpSize(250.dp, 130.dp)
    }
}

@Singleton
class GlanceWidgetSurfaceRefresher @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : WidgetSurfaceRefresher {
    override suspend fun pushUpdateToAllWidgets() {
        runCatching { GlueckHomeAppWidget().updateAll(context) }
    }
}

@Composable
private fun GlueckHomeWidgetContent(
    snapshot: WidgetSnapshot,
    hideSensitive: Boolean,
) {
    val context = LocalContext.current
    val size = LocalSize.current
    val isLocked = snapshot.state == WidgetSnapshotState.LOCKED_SIGNED_OUT ||
        snapshot.state == WidgetSnapshotState.LOCKED_NO_ACCESS ||
        snapshot.state == WidgetSnapshotState.NEEDS_CONFIG

    val timeUpdated = formatUpdatedTime(snapshot.lastUpdatedEpochMillis)

    when {
        isLocked -> LockedWidgetSurface(context = context, snapshot = snapshot)
        size.width < 220.dp || snapshot.layoutStyle == WidgetLayoutStyle.COMPACT ->
            CompactWidgetSurface(
                context = context,
                snapshot = snapshot,
                timeUpdated = timeUpdated,
            )
        else -> WideWidgetSurface(
            context = context,
            snapshot = snapshot,
            timeUpdated = timeUpdated,
            hideSensitive = hideSensitive,
        )
    }
}

@Composable
private fun LockedWidgetSurface(
    context: Context,
    snapshot: WidgetSnapshot,
) {
    val needsReconfig = snapshot.state == WidgetSnapshotState.NEEDS_CONFIG ||
        snapshot.state == WidgetSnapshotState.LOCKED_NO_ACCESS
    val openIntent = if (needsReconfig) {
        Intent(context, GlueckWidgetConfigActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, snapshot.appWidgetId)
        }
    } else {
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
    }

    val title = if (needsReconfig) {
        context.getString(R.string.g5_widget_config_title)
    } else {
        context.getString(R.string.g5_widget_locked_title)
    }
    val subtitle = if (needsReconfig) {
        context.getString(R.string.g5_widget_reconfig_desc)
    } else {
        context.getString(R.string.g5_widget_locked_desc)
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(24.dp)
            .background(WidgetColors.surface)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = context.getString(R.string.app_name),
            style = TextStyle(
                color = WidgetColors.brandFg,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = title,
            style = TextStyle(
                color = WidgetColors.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 2,
        )
        Spacer(modifier = GlanceModifier.height(2.dp))
        Text(
            text = subtitle,
            style = TextStyle(
                color = WidgetColors.textMuted,
                fontSize = 11.sp,
            ),
            maxLines = 2,
        )
        Spacer(modifier = GlanceModifier.defaultWeight())
        WidgetPillButton(
            label = if (needsReconfig) {
                context.getString(R.string.g5_widget_home_card_action)
            } else {
                context.getString(R.string.g5_widget_open_app)
            },
            bg = WidgetColors.ctaBg,
            fg = WidgetColors.ctaFg,
            intent = openIntent,
            modifier = GlanceModifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CompactWidgetSurface(
    context: Context,
    snapshot: WidgetSnapshot,
    timeUpdated: String,
) {
    val openIntent = buildTargetIntent(context, snapshot, snapshot.targetScreen)

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(24.dp)
            .background(WidgetColors.surface)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = context.getString(R.string.app_name),
                style = TextStyle(
                    color = WidgetColors.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            if (timeUpdated.isNotEmpty() || snapshot.isStale) {
                val badgeLabel = when {
                    snapshot.isStale && timeUpdated.isNotEmpty() ->
                        context.getString(R.string.g5_widget_stale_short, timeUpdated)
                    snapshot.isStale ->
                        context.getString(R.string.g5_widget_stale_banner)
                    else -> timeUpdated
                }
                Box(
                    modifier = GlanceModifier
                        .cornerRadius(999.dp)
                        .background(if (snapshot.isStale) WidgetColors.warnBg else WidgetColors.brandBg)
                        .then(
                            if (snapshot.isStale) {
                                GlanceModifier.clickable(actionRunCallback<RefreshWidgetActionCallback>())
                            } else {
                                GlanceModifier
                            },
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = badgeLabel,
                        style = TextStyle(
                            color = if (snapshot.isStale) WidgetColors.warnFg else WidgetColors.brandFg,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(modifier = GlanceModifier.height(2.dp))
        Text(
            text = snapshot.profileLabel,
            style = TextStyle(
                color = WidgetColors.textMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
        Text(
            text = snapshot.nextTimeLabel ?: snapshot.primaryHeadline,
            style = TextStyle(
                color = WidgetColors.textPrimary,
                fontSize = if (snapshot.nextTimeLabel != null) 18.sp else 14.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Text(
            text = if (snapshot.nextTimeLabel != null) snapshot.primaryHeadline else snapshot.secondaryLine.orEmpty(),
            style = TextStyle(
                color = WidgetColors.textSecondary,
                fontSize = 11.sp,
            ),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.defaultWeight())
        WidgetPillButton(
            label = context.getString(R.string.g5_widget_open_today),
            bg = WidgetColors.ctaBg,
            fg = WidgetColors.ctaFg,
            intent = openIntent,
            modifier = GlanceModifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun WideWidgetSurface(
    context: Context,
    snapshot: WidgetSnapshot,
    timeUpdated: String,
    hideSensitive: Boolean,
) {
    val openTodayIntent = buildTargetIntent(context, snapshot, snapshot.targetScreen)
    val openEmergencyIntent = buildTargetIntent(context, snapshot, ScreenId.S12)

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(24.dp)
            .background(WidgetColors.surface)
            .padding(8.dp),
    ) {
        // Inset teal header banner matching Figma V2 C13-WIDGET
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .cornerRadius(16.dp)
                .background(WidgetColors.bannerBg)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = snapshot.profileLabel,
                    style = TextStyle(
                        color = WidgetColors.onBanner,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                if (timeUpdated.isNotEmpty()) {
                    Text(
                        text = context.getString(R.string.g5_widget_updated_at, timeUpdated),
                        style = TextStyle(
                            color = WidgetColors.onBannerMuted,
                            fontSize = 10.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }
            if (hideSensitive) {
                Box(
                    modifier = GlanceModifier
                        .cornerRadius(999.dp)
                        .background(WidgetColors.bannerChipBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = context.getString(R.string.g5_widget_masked_chip),
                        style = TextStyle(
                            color = WidgetColors.bannerChipFg,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = GlanceModifier.height(4.dp))

        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = if (snapshot.nextTimeLabel != null) {
                        "${snapshot.primaryHeadline} - ${snapshot.nextTimeLabel}"
                    } else {
                        snapshot.primaryHeadline
                    },
                    style = TextStyle(
                        color = WidgetColors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                snapshot.secondaryLine?.takeIf { it.isNotBlank() }?.let { sub ->
                    Text(
                        text = sub,
                        style = TextStyle(
                            color = WidgetColors.textMuted,
                            fontSize = 11.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }

        if (snapshot.isStale) {
            Spacer(modifier = GlanceModifier.height(4.dp))
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .cornerRadius(10.dp)
                    .background(WidgetColors.warnBg)
                    .clickable(actionRunCallback<RefreshWidgetActionCallback>())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = context.getString(R.string.g5_widget_stale_banner),
                    style = TextStyle(
                        color = WidgetColors.warnFg,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WidgetPillButton(
                label = context.getString(R.string.g5_widget_open_today),
                bg = WidgetColors.ctaBg,
                fg = WidgetColors.ctaFg,
                intent = openTodayIntent,
                modifier = GlanceModifier.defaultWeight(),
            )
            if (snapshot.showEmergencyContactButton) {
                Spacer(modifier = GlanceModifier.width(8.dp))
                WidgetPillButton(
                    label = context.getString(R.string.g5_widget_open_emergency),
                    bg = WidgetColors.dangerBg,
                    fg = WidgetColors.dangerFg,
                    intent = openEmergencyIntent,
                    modifier = GlanceModifier.defaultWeight(),
                )
            }
        }
    }
}

@Composable
private fun WidgetPillButton(
    label: String,
    bg: GlanceColorProvider,
    fg: GlanceColorProvider,
    intent: Intent,
    modifier: GlanceModifier = GlanceModifier,
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .cornerRadius(999.dp)
            .background(bg)
            .clickable(actionStartActivity(intent))
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = TextStyle(
                color = fg,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            ),
            maxLines = 1,
        )
    }
}

private fun buildTargetIntent(
    context: Context,
    snapshot: WidgetSnapshot,
    screenId: ScreenId,
): Intent {
    val accountId = snapshot.accountId.orEmpty()
    val profileId = snapshot.profileId.orEmpty()
    return if (accountId.isNotBlank() && profileId.isNotBlank()) {
        openWidgetTargetIntent(
            context = context,
            appWidgetId = snapshot.appWidgetId,
            screenId = screenId,
            profileId = profileId,
            accountId = accountId,
        )
    } else {
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
    }
}

private fun formatUpdatedTime(epochMillis: Long): String {
    if (epochMillis <= 0L) return ""
    return runCatching {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMillis))
    }.getOrDefault("")
}

private object WidgetColors {
    val surface = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF1C1C1E))
    val textPrimary = ColorProvider(day = Color(0xFF101828), night = Color(0xFFF5F5F7))
    val textSecondary = ColorProvider(day = Color(0xFF344054), night = Color(0xFFD4D4D8))
    val textMuted = ColorProvider(day = Color(0xFF475467), night = Color(0xFFA1A1AA))
    val brandBg = ColorProvider(day = Color(0xFFEAF8F5), night = Color(0xFF172C2F))
    val brandFg = ColorProvider(day = Color(0xFF005556), night = Color(0xFF8BE2E3))
    val bannerBg = ColorProvider(day = Color(0xFF006B6D), night = Color(0xFF093545))
    val onBanner = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFFFFFFFF))
    val onBannerMuted = ColorProvider(day = Color(0xFFCAF0E9), night = Color(0xFFCAF0E9))
    val bannerChipBg = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF172C2F))
    val bannerChipFg = ColorProvider(day = Color(0xFF005556), night = Color(0xFF8BE2E3))
    val warnBg = ColorProvider(day = Color(0xFFFEF3C7), night = Color(0xFF3B2C1B))
    val warnFg = ColorProvider(day = Color(0xFF451A03), night = Color(0xFFFEF3C7))
    val ctaBg = ColorProvider(day = Color(0xFF101828), night = Color(0xFF006B6D))
    val ctaFg = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFFFFFFFF))
    val dangerBg = ColorProvider(day = Color(0xFFB91C1C), night = Color(0xFFB91C1C))
    val dangerFg = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFFFFFFFF))
}
