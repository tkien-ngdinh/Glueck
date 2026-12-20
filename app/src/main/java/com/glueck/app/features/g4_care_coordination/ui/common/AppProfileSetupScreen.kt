package com.glueck.app.features.g4_care_coordination.ui.common

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.data.EasyModeManager
import com.glueck.app.core.designsystem.Cyan200
import com.glueck.app.core.designsystem.Cyan300
import com.glueck.app.core.designsystem.Cyan700
import com.glueck.app.core.designsystem.Cyan800
import com.glueck.app.core.designsystem.Cyan925
import com.glueck.app.core.designsystem.Cyan950
import com.glueck.app.core.designsystem.Cyan975
import com.glueck.app.core.designsystem.Teal450
import com.glueck.app.core.designsystem.Teal50
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.GlueckAvatar
import com.glueck.app.core.ui.GlueckSwitch
import com.glueck.app.core.ui.GlueckTealIconBox
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.glueckPageBackground
import dagger.hilt.android.lifecycle.HiltViewModel
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.ProfileUpdate
import com.glueck.app.core.data.DataSourceMode
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/**
 * Relationship options available during first-profile onboarding (`APP-PROFILE`).
 */
enum class ProfileSetupRelation(
    @param:StringRes val chipLabelRes: Int,
    @param:StringRes val subtitleRes: Int,
) {
    SELF(R.string.app_profile_rel_self, R.string.app_profile_sub_self),
    MOTHER(R.string.app_profile_rel_mother, R.string.app_profile_sub_mother),
    OTHER(R.string.app_profile_rel_other, R.string.app_profile_sub_other),
}

/**
 * Immutable UI state for `APP-PROFILE` (Figma 2074:1404 Light / 2074:1558 Dark).
 */
data class AppProfileSetupUiState(
    val displayName: String = "Nguyễn Minh Anh",
    val selectedRelation: ProfileSetupRelation = ProfileSetupRelation.SELF,
    val careRemindersEnabled: Boolean = true,
    val easyModeEnabled: Boolean = true,
    val isEditingName: Boolean = false,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
    val saveCompleted: Boolean = false,
)

/**
 * ViewModel for `APP-PROFILE`, bridging profile setup preferences and app-wide [EasyModeManager].
 */
@HiltViewModel
class AppProfileSetupViewModel internal constructor(
    private val profileSetupStore: ProfileSetupPreferencesStore,
    initialEasyMode: Boolean,
    private val onPersistEasyMode: (Boolean) -> Unit,
    private val auth: AuthRepository? = null,
    private val profiles: ProfileRepository? = null,
) : ViewModel() {

    @Inject
    constructor(
        easyModeManager: EasyModeManager,
        profileSetupStore: ProfileSetupPreferencesStore,
        auth: AuthRepository,
        profiles: ProfileRepository,
        mode: DataSourceMode,
    ) : this(
        profileSetupStore = profileSetupStore,
        initialEasyMode = easyModeManager.easyMode.value,
        onPersistEasyMode = easyModeManager::setEasyMode,
        auth = auth.takeUnless { mode == DataSourceMode.FAKE },
        profiles = profiles.takeUnless { mode == DataSourceMode.FAKE },
    )

    private val _uiState = MutableStateFlow(loadInitialState(initialEasyMode))
    val uiState: StateFlow<AppProfileSetupUiState> = _uiState.asStateFlow()
    private var originalName = _uiState.value.displayName
    private var nameEditedBy: String? = null
    private val profileLoadMutex = Mutex()
    private var loadedProfile: Pair<String, Profile>? = null

    init {
        val session = auth?.currentSession?.value
        if (session?.isSignedIn == true && !session.needsEmailVerification && profiles != null) {
            originalName = session.displayName
            _uiState.update { it.copy(displayName = originalName) }
            viewModelScope.launch {
                val primary = loadPrimaryProfile(session.uid, session.displayName) ?: return@launch
                if (auth?.currentSession?.value?.uid != session.uid) return@launch
                originalName = primary.displayName
                if (nameEditedBy == null && !_uiState.value.saveCompleted) {
                    _uiState.update { it.copy(displayName = originalName) }
                }
            }
        }
    }

    private fun loadInitialState(initialEasyMode: Boolean): AppProfileSetupUiState {
        val saved = profileSetupStore.load()
        return AppProfileSetupUiState(
            displayName = saved.displayName,
            selectedRelation = saved.selectedRelation,
            careRemindersEnabled = saved.careRemindersEnabled,
            easyModeEnabled = initialEasyMode,
        )
    }

    /** Updates the selected relationship chip and persists the draft locally. */
    fun selectRelation(relation: ProfileSetupRelation) {
        _uiState.update { it.copy(selectedRelation = relation) }
        persistCurrentState(completed = false)
    }

    /** Toggles the care reminders preference and persists the draft locally. */
    fun setCareRemindersEnabled(enabled: Boolean) {
        _uiState.update { it.copy(careRemindersEnabled = enabled) }
        persistCurrentState(completed = false)
    }

    /** Toggles EasyMode both in setup state and persisted [EasyModeManager]. */
    fun setEasyModeEnabled(enabled: Boolean) {
        _uiState.update { it.copy(easyModeEnabled = enabled) }
        onPersistEasyMode(enabled)
    }

    /** Opens or dismisses the inline profile name edit dialog. */
    fun setEditingName(editing: Boolean) {
        if (editing && _uiState.value.saving) return
        _uiState.update { it.copy(isEditingName = editing, saveFailed = it.saveFailed && !editing) }
    }

    /** Saves a non-blank display name, persists it locally, and closes the edit dialog. */
    fun updateDisplayName(newName: String) {
        if (_uiState.value.saving) return
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty() && trimmed != _uiState.value.displayName) {
            nameEditedBy = auth?.currentSession?.value?.uid?.takeIf { trimmed != originalName }
            _uiState.update { it.copy(displayName = trimmed, isEditingName = false) }
            persistCurrentState(completed = false)
        } else {
            _uiState.update { it.copy(isEditingName = false) }
        }
    }

    /** Commits all profile setup fields to [ProfileSetupPreferencesStore] before leaving the screen. */
    fun saveProfileSetup() {
        val current = _uiState.value
        if (current.saving || current.saveCompleted) return
        if (auth == null || profiles == null || nameEditedBy == null) {
            completeSave()
            return
        }
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.needsEmailVerification || nameEditedBy != session.uid) {
            _uiState.update { it.copy(saveFailed = true) }
            return
        }
        _uiState.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            val profile = loadPrimaryProfile(session.uid, session.displayName)
            val saved = if (profile != null && auth.currentSession.value.uid == session.uid) {
                if (profile.displayName == current.displayName) profile else profiles.updateProfile(
                    profile.profileId,
                    profile.revision,
                    ProfileUpdate(current.displayName, profile.birthYear),
                ).getOrNull()
            } else {
                null
            }
            if (saved != null && auth.currentSession.value.uid == session.uid) {
                loadedProfile = session.uid to saved
                originalName = saved.displayName
                nameEditedBy = null
                completeSave()
            } else {
                loadedProfile = null
                _uiState.update { it.copy(saving = false, saveFailed = true) }
            }
        }
    }

    private suspend fun loadPrimaryProfile(uid: String, displayName: String): Profile? = profileLoadMutex.withLock {
        if (auth?.currentSession?.value?.uid != uid) return@withLock null
        loadedProfile?.takeIf { it.first == uid }?.let { return@withLock it.second }
        val profile = profiles?.ensurePrimaryProfile(displayName)?.getOrNull() ?: return@withLock null
        if (auth?.currentSession?.value?.uid != uid) return@withLock null
        loadedProfile = uid to profile
        profile
    }

    private fun completeSave() {
        persistCurrentState(completed = true)
        _uiState.update { it.copy(saving = false, saveFailed = false, saveCompleted = true) }
    }

    fun consumeSaveCompletion(): Boolean {
        if (!_uiState.value.saveCompleted) return false
        _uiState.update { it.copy(saveCompleted = false) }
        return true
    }

    private fun persistCurrentState(completed: Boolean) {
        val current = _uiState.value
        profileSetupStore.save(
            SavedProfileSetup(
                displayName = current.displayName,
                selectedRelation = current.selectedRelation,
                careRemindersEnabled = current.careRemindersEnabled,
                completedSetup = completed,
            ),
        )
    }
}

/**
 * Stateful route entry point for `APP-PROFILE` · Thiết lập hồ sơ đầu tiên.
 *
 * @param onSkip Invoked when user taps "Để sau".
 * @param onContinue Invoked when user taps "Tiếp tục" to advance to `APP-PERMISSIONS`.
 * @param modifier Optional root modifier.
 * @param viewModel Hilt-injected [AppProfileSetupViewModel].
 */
@Composable
fun AppProfileSetupScreen(
    onSkip: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AppProfileSetupViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val currentOnContinue by rememberUpdatedState(onContinue)
    LaunchedEffect(state.saveCompleted, lifecycleState) {
        if (state.saveCompleted && lifecycleState == Lifecycle.State.RESUMED && viewModel.consumeSaveCompletion()) {
            currentOnContinue()
        }
    }
    AppProfileSetupContent(
        state = state,
        onSkip = onSkip,
        onSelectRelation = viewModel::selectRelation,
        onToggleCareReminders = viewModel::setCareRemindersEnabled,
        onToggleEasyMode = viewModel::setEasyModeEnabled,
        onEditNameClick = { viewModel.setEditingName(true) },
        onDismissEditName = { viewModel.setEditingName(false) },
        onSaveName = viewModel::updateDisplayName,
        onContinue = viewModel::saveProfileSetup,
        modifier = modifier,
    )
}

/**
 * Stateless Figma-aligned UI for `APP-PROFILE` (2074:1404 Light / 2074:1558 Dark).
 */
@Composable
fun AppProfileSetupContent(
    state: AppProfileSetupUiState,
    onSkip: () -> Unit,
    onSelectRelation: (ProfileSetupRelation) -> Unit,
    onToggleCareReminders: (Boolean) -> Unit,
    onToggleEasyMode: (Boolean) -> Unit,
    onEditNameClick: () -> Unit,
    onDismissEditName: () -> Unit,
    onSaveName: (String) -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 0.dp, bottom = spacing.md),
        ) {
            // Top bar: Step 1/2 pill + "Để sau" pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppOnboardingStepPill(
                    activeStep = 1,
                    label = stringResource(R.string.app_profile_step),
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface,
                    onClick = onSkip,
                    modifier = Modifier.heightIn(min = 40.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.app_common_skip),
                            style = GlueckTextStyles.label14Medium.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Headline & subtitle
            Text(
                text = stringResource(R.string.app_profile_title),
                style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.96).sp),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.app_profile_subtitle),
                style = GlueckTextStyles.body15Regular.scaledForEasyMode(),
                color = extended.textMuted,
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Main profile hero preview card
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(194.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .drawWithCache {
                                val w = size.width
                                val h = size.height
                                val baseBrush = if (isDark) {
                                    Brush.linearGradient(
                                        colors = listOf(Cyan975, Cyan925, Cyan800),
                                        start = Offset(0f, 0f),
                                        end = Offset(w, h),
                                    )
                                } else {
                                    Brush.linearGradient(
                                        colors = listOf(Teal50, Cyan200, Cyan300),
                                        start = Offset(0f, 0f),
                                        end = Offset(w, h),
                                    )
                                }
                                val glow = Brush.radialGradient(
                                    colors = if (isDark) {
                                        listOf(Cyan700.copy(alpha = 0.22f), Color.Transparent)
                                    } else {
                                        listOf(extended.onHeroGradient.copy(alpha = 0.55f), Color.Transparent)
                                    },
                                    center = Offset(w * 0.25f, h * 0.2f),
                                    radius = w * 0.7f,
                                )
                                onDrawBehind {
                                    drawRect(brush = baseBrush)
                                    drawRect(brush = glow)
                                }
                            },
                    ) {
                        GlueckAvatar(
                            initials = state.displayName.split(" ").takeLast(2).mapNotNull { it.firstOrNull() }.joinToString(""),
                            avatarRes = R.drawable.avatar_minh_anh,
                            sizeDp = 112.dp,
                            borderWidth = 4.dp,
                            borderColor = extended.onHeroGradient,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = state.displayName,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(state.selectedRelation.subtitleRes),
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = extended.textMuted,
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .heightIn(min = spacing.minTouchTarget)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onEditNameClick)
                                .padding(horizontal = 10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.app_profile_edit),
                                style = GlueckTextStyles.label14Medium.scaledForEasyMode(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Relationship selector chips: Tôi / Mẹ / Khác
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileSetupRelation.entries.forEach { relation ->
                    val isSelected = state.selectedRelation == relation
                    val bgColor = if (isSelected) extended.inverseCta else MaterialTheme.colorScheme.surface
                    val textColor = if (isSelected) extended.onInverseCta else MaterialTheme.colorScheme.onSurface
                    val border = if (!isSelected && isDark) BorderStroke(1.dp, extended.cardBorder) else null

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = bgColor,
                        border = border,
                        onClick = { onSelectRelation(relation) },
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .semantics {
                                role = Role.RadioButton
                                selected = isSelected
                            },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = stringResource(relation.chipLabelRes),
                                style = GlueckTextStyles.label15Medium.scaledForEasyMode(),
                                color = textColor,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Preferences toggle card
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = extended.statTintPrimary,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_bell),
                                    contentDescription = null,
                                    tint = extended.onBrandSoft,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.app_profile_reminder_title),
                                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.app_profile_reminder_sub),
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = extended.textMuted,
                            )
                        }
                        GlueckSwitch(
                            checked = state.careRemindersEnabled,
                            onCheckedChange = onToggleCareReminders,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        GlueckTealIconBox(
                            iconRes = R.drawable.ic_sparkle,
                            sizeDp = 44,
                            iconSizeDp = 20,
                            cornerRadiusDp = 14.dp,
                            useBrandMark = true,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.app_profile_easymode_title),
                                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.app_profile_easymode_sub),
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = extended.textMuted,
                            )
                        }
                        GlueckSwitch(
                            checked = state.easyModeEnabled,
                            onCheckedChange = onToggleEasyMode,
                        )
                    }
                }
            }

            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }

        // Bottom primary pill CTA
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 30.dp),
        ) {
            if (state.saveFailed) {
                Text(
                    text = stringResource(R.string.g1a_profile_sync_failed),
                    style = MaterialTheme.typography.bodyMedium.scaledForEasyMode(),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(bottom = spacing.sm),
                )
            }
            Button(
                enabled = !state.saving && !state.saveCompleted,
                onClick = onContinue,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = extended.saveCtaSurface,
                    contentColor = extended.onSaveCta,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp),
            ) {
                if (state.saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.size(spacing.sm))
                }
                Text(
                    text = stringResource(R.string.app_common_continue),
                    style = MaterialTheme.typography.titleMedium,
                    color = extended.onSaveCta,
                )
            }
        }
    }

    if (state.isEditingName) {
        var draft by rememberSaveable(state.displayName) { mutableStateOf(state.displayName) }
        AlertDialog(
            onDismissRequest = onDismissEditName,
            title = { Text(text = stringResource(R.string.app_profile_edit_dialog_title)) },
            text = {
                GlueckTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = stringResource(R.string.app_profile_edit_dialog_label),
                )
            },
            confirmButton = {
                TextButton(onClick = { onSaveName(draft) }) {
                    Text(text = stringResource(R.string.app_profile_edit_save))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissEditName) {
                    Text(text = stringResource(R.string.action_close))
                }
            },
        )
    }
}

private const val PREVIEW_DEVICE = "spec:width=412dp,height=915dp,dpi=420"

@Preview(name = "APP-PROFILE Light Normal", showBackground = true, device = PREVIEW_DEVICE)
@Composable
private fun PreviewAppProfileLight() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        AppProfileSetupContent(AppProfileSetupUiState(), {}, {}, {}, {}, {}, {}, {}, {})
    }
}

@Preview(name = "APP-PROFILE Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = PREVIEW_DEVICE)
@Composable
private fun PreviewAppProfileDark() {
    GlueckTheme(darkTheme = true, easyMode = false) {
        AppProfileSetupContent(AppProfileSetupUiState(), {}, {}, {}, {}, {}, {}, {}, {})
    }
}

@Preview(name = "APP-PROFILE Light EasyMode", showBackground = true, device = PREVIEW_DEVICE)
@Composable
private fun PreviewAppProfileEasy() {
    GlueckTheme(darkTheme = false, easyMode = true) {
        AppProfileSetupContent(AppProfileSetupUiState(), {}, {}, {}, {}, {}, {}, {}, {})
    }
}
