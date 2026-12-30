package com.glueck.app.features.g1_profile_comms.ui.profile

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import com.glueck.app.features.g1_profile_comms.ui.common.figmaLabel
import androidx.compose.runtime.Composable
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.ui.GlueckAvatar
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.LocalOpenSettings
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.core.ui.glueckProfileHeroMesh
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_PROFILE_ID
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaCard
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g1_profile_comms.ui.common.figmaText
import com.glueck.app.features.g1_profile_comms.ui.common.isDarkTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.contracts.DocumentStatus
import com.glueck.app.core.contracts.HealthHistoryKind
import com.glueck.app.core.contracts.RecordSourceKind
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineItem
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.DisclaimerBanner
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.ui.common.ActionRow
import com.glueck.app.features.g1_profile_comms.ui.common.BodyText
import com.glueck.app.features.g1_profile_comms.ui.common.CardColumn
import com.glueck.app.features.g1_profile_comms.ui.common.ChoiceChip
import com.glueck.app.features.g1_profile_comms.ui.common.G1StateHost
import com.glueck.app.features.g1_profile_comms.ui.common.Notice
import com.glueck.app.features.g1_profile_comms.ui.common.SectionTitle
import com.glueck.app.features.g1_profile_comms.ui.common.accountName
import com.glueck.app.features.g1_profile_comms.ui.common.demoText
import com.glueck.app.features.g1_profile_comms.ui.common.formatTime

/** S01. Also the content of the Profiles tab, where the shell's bottom bar stays under it. */
@Composable
fun ProfileRoute(
    onOpen: (GlueckScreen, String?) -> Unit,
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val evidence by viewModel.evidence.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val edit by viewModel.edit.collectAsStateWithLifecycle()
    val upload by viewModel.upload.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(TAB_OVERVIEW) }
    val openSettings = LocalOpenSettings.current
    val openHelp = { onOpen(GlueckScreen.S18HelpRequest, GlueckScreen.S18HelpRequest.defaultSampleArg) }

    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Column(
        modifier = Modifier
            .testTag("s01_profile")
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .glueckPageBackground(showBottomGlow = true)
            .padding(start = 16.dp, end = 16.dp, top = max(52.dp, statusBar))
            // Room to scroll the last card out from under the floating bar.
            .padding(bottom = 120.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
    ) {
        Row(Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.End) {
            GlueckCircleIconButton(
                iconRes = R.drawable.ic_bell,
                contentDescription = stringResource(GlueckScreen.S18HelpRequest.titleRes),
                onClick = openHelp,
            )
            Spacer(Modifier.width(8.dp))
            GlueckCircleIconButton(
                iconRes = R.drawable.ic_sliders_horizontal,
                contentDescription = stringResource(R.string.g1f_s01_settings),
                onClick = openSettings,
            )
        }
        Gap(16)
        Notice(message)
        if (state == UiState.Loading) {
            ProfileLoadingSkeleton()
            return@Column
        }
        G1StateHost(state, viewModel::retry, R.string.g1_s01_empty) { content ->
            // G1StateHost spaces its children; the frame's own gaps are used instead.
            Column(Modifier.fillMaxWidth()) {
                ProfileHeader(content.profile)
                Gap(16)
                ProfileTabs(tab) { tab = it }
                Gap(16)
                when (tab) {
                    TAB_PROFILE -> ProfileDetails(content, form, viewModel)
                    TAB_DOCUMENTS -> ProfileDocuments(content, viewModel)
                    else -> ProfileOverview(
                        content = content,
                        onShowProfile = { tab = TAB_PROFILE },
                        onShowDocuments = { tab = TAB_DOCUMENTS },
                        onOpenSettings = openSettings,
                        onOpenHelp = openHelp,
                        onSignOut = viewModel::signOut,
                        onOpen = onOpen,
                    )
                }
            }
        }
    }

    evidence?.let { EvidenceDialog(it, viewModel::closeEvidence) }
    val historyView by viewModel.historyView.collectAsStateWithLifecycle()
    historyView?.let {
        HistoryDialog(
            entry = it,
            onOpenSource = { source ->
                viewModel.closeHistory()
                viewModel.openEvidence(source.documentId, source.revision)
            },
            onDismiss = viewModel::closeHistory,
        )
    }
    edit?.let { ProfileEditDialog(it, viewModel) }
    upload?.let { UploadDialog(it, viewModel) }
}

private const val TAB_OVERVIEW = 0
private const val TAB_PROFILE = 1
private const val TAB_DOCUMENTS = 2

@Composable
private fun ProfileLoadingSkeleton() {
    val loading = stringResource(R.string.state_loading)
    val placeholder = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDarkTheme) 0.13f else 0.08f)
    val surface = MaterialTheme.colorScheme.surface
    Column(
        Modifier
            .fillMaxWidth()
            .testTag("s01_profile_loading")
            .semantics { contentDescription = loading },
    ) {
        Box(Modifier.fillMaxWidth().height(196.dp)) {
            SkeletonBlock(placeholder, Modifier.fillMaxWidth().height(150.dp), RoundedCornerShape(30.dp))
            Box(
                Modifier
                    .offset(x = 18.dp, y = 96.dp)
                    .size(100.dp)
                    .background(MaterialTheme.colorScheme.background, CircleShape)
                    .padding(5.dp),
            ) {
                SkeletonBlock(placeholder, Modifier.fillMaxSize())
            }
        }
        Gap(15)
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            SkeletonBlock(placeholder, Modifier.fillMaxWidth(0.58f).height(34.dp))
            SkeletonBlock(placeholder, Modifier.fillMaxWidth(0.43f).height(16.dp))
        }
        Gap(16)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            SkeletonBlock(placeholder, Modifier.width(106.dp).height(44.dp))
            SkeletonBlock(placeholder, Modifier.width(62.dp).height(17.dp))
            SkeletonBlock(placeholder, Modifier.width(68.dp).height(17.dp))
        }
        Gap(16)
        Row(
            Modifier.fillMaxWidth().background(surface, RoundedCornerShape(28.dp)).padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(2) {
                SkeletonBlock(placeholder, Modifier.weight(1f).height(112.dp), RoundedCornerShape(22.dp))
            }
        }
        Gap(16)
        Column(
            Modifier.fillMaxWidth().background(surface, RoundedCornerShape(28.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SkeletonBlock(placeholder, Modifier.width(75.dp).height(14.dp))
            repeat(3) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    SkeletonBlock(placeholder, Modifier.size(44.dp), RoundedCornerShape(15.dp))
                    SkeletonBlock(placeholder, Modifier.fillMaxWidth(0.52f).height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SkeletonBlock(color: Color, modifier: Modifier, shape: Shape = CircleShape) {
    Box(modifier.background(color, shape))
}

@Composable
private fun ProfileHeader(profile: Profile) {
    val name = demoText(profile.profileId, profile.displayName)
    Box(Modifier.fillMaxWidth().height(196.dp)) {
        val shape = RoundedCornerShape(30.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(shape)
                .glueckProfileHeroMesh(cornerRadius = 30.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = if (isDarkTheme) 0.08f else 0.16f),
                modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.heightIn(min = 28.dp).padding(start = 12.dp, end = 7.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_crown), null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Text(
                        stringResource(R.string.g1f_s01_badge),
                        style = figmaText(12, FontWeight.SemiBold, -0.66f),
                        color = Color.White,
                    )
                }
            }
        }
        GlueckAvatar(
            initials = name.split(' ').filter { it.isNotBlank() }.takeLast(2).joinToString("") { it.take(1) },
            avatarRes = R.drawable.avatar_minh_anh.takeIf { profile.profileId == DEMO_PROFILE_ID },
            sizeDp = 100.dp,
            borderWidth = 5.dp,
            borderColor = MaterialTheme.colorScheme.background,
            modifier = Modifier.padding(start = 18.dp).offset(y = 96.dp),
        )
    }
    Gap(15)
    Text(
        name,
        style = figmaText(32, FontWeight.Bold, -1.31f),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
    Spacer(Modifier.height(4.4.dp))
    Text(
        profile.birthYear?.let { stringResource(R.string.g1f_s01_care_born, it) }
            ?: stringResource(R.string.g1f_s01_care),
        style = figmaText(16, FontWeight.Normal, -0.25f),
        color = figmaLabel,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileTabs(selected: Int, onSelect: (Int) -> Unit) {
    FlowRow {
        listOf(
            Triple(R.string.g1f_s01_tab_overview, 21.dp to 13.6.dp, -0.18f),
            Triple(R.string.g1f_s01_tab_profile, 27.dp to 26.dp, -0.40f),
            Triple(R.string.g1f_s01_tab_documents, 26.5.dp to 21.dp, -0.27f),
        ).forEachIndexed { index, (label, padding, tracking) ->
            val isSelected = selected == index
            Surface(
                onClick = { onSelect(index) },
                shape = CircleShape,
                color = if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
                border = if (isSelected) BorderStroke(1.dp, GlueckTheme.colors.cardBorder) else null,
                modifier = Modifier
                    .height(44.dp)
                    .semantics {
                        role = Role.Tab
                        this.selected = isSelected
                    },
            ) {
                Box(Modifier.padding(start = padding.first, end = padding.second), Alignment.Center) {
                    Text(
                        stringResource(label),
                        style = figmaText(15, if (isSelected) FontWeight.SemiBold else FontWeight.Medium, tracking),
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else GlueckTheme.colors.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileOverview(
    content: ProfileContent,
    onShowProfile: () -> Unit,
    onShowDocuments: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    onSignOut: () -> Unit,
    onOpen: (GlueckScreen, String?) -> Unit,
) {
    val dark = isDarkTheme
    val extended = GlueckTheme.colors
    val profileId = content.profile.profileId
    val visits = content.documents.filter { it.type == DocumentType.VISIT_NOTE }
    val lastVisit = visits.maxByOrNull { it.recordedAtEpochMillis }

    FigmaCard(padding = PaddingValues(6.dp)) {
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatTile(
                title = stringResource(R.string.g1f_s01_stat_documents),
                value = content.documents.size.toString(),
                note = stringResource(R.string.g1f_s01_stat_documents_note),
                color = if (dark) Color(0xFF007678).copy(alpha = 0.18f) else Color(0xFFEAF8F5),
                valueTracking = -0.30f,
            )
            StatTile(
                title = stringResource(R.string.g1f_s01_stat_visit),
                value = lastVisit?.let {
                    SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date(it.recordedAtEpochMillis))
                } ?: "—",
                note = stringResource(R.string.g1f_s01_stat_visit_note, visits.size),
                color = if (dark) Color(0xFFF79009).copy(alpha = 0.14f) else Color(0xFFFFFAEB),
                valueTracking = -0.77f,
            )
        }
    }
    Gap(16)
    MenuCard(R.string.g1f_s01_tab_profile) {
        MenuRow(
            R.drawable.ic_nav_profiles,
            stringResource(R.string.g1f_s01_personal),
            if (dark) Color(0xFF007678).copy(alpha = 0.18f) else Color(0xFFEAF8F5),
            if (dark) Color(0xFF8BE2E3) else Color(0xFF005556),
            onClick = onShowProfile,
        )
        MenuRow(
            R.drawable.ic_vault_box,
            stringResource(R.string.g1_s01_documents),
            if (dark) Color(0xFFF5F5F7) else Color(0xFF101828),
            if (dark) Color(0xFF111112) else Color.White,
            value = stringResource(R.string.g1f_s01_files, content.documents.size),
            onClick = onShowDocuments,
        )
        MenuRow(
            R.drawable.ic_shield_outline,
            stringResource(R.string.g1f_s01_share),
            if (dark) Color(0xFF17B26A).copy(alpha = 0.16f) else Color(0xFFECFDF3),
            if (dark) Color(0xFF75E0A7) else Color(0xFF039855),
            onClick = { onOpen(GlueckScreen.byScreenId(ScreenId.S02), profileId) },
        )
    }
    Gap(16)
    MenuCard(R.string.g1f_s01_options) {
        MenuRow(
            R.drawable.ic_sliders_horizontal,
            stringResource(R.string.g1f_s01_settings),
            if (dark) Color(0xFF008C8B).copy(alpha = 0.16f) else Color(0xFFEAF8F5),
            if (dark) Color(0xFFB4EFE3) else Color(0xFF006B6D),
            onClick = onOpenSettings,
        )
        MenuRow(
            R.drawable.ic_globe,
            stringResource(R.string.g1f_s01_language),
            if (dark) Color(0xFFF79009).copy(alpha = 0.14f) else Color(0xFFFEF6EE),
            if (dark) Color(0xFFFD853A) else Color(0xFFC4320A),
            value = stringResource(R.string.g1f_s01_language_name),
            onClick = onOpenSettings,
        )
        MenuRow(
            R.drawable.ic_help_circle,
            stringResource(R.string.g1f_s01_help),
            if (dark) Color(0xFF15B79E).copy(alpha = 0.14f) else Color(0xFFF0FDF9),
            if (dark) Color(0xFF5FE9D0) else Color(0xFF0E9384),
            onClick = onOpenHelp,
        )
    }
    Gap(16)
    val logout = if (dark) Color(0xFFFDA29B) else Color(0xFFB42318)
    Surface(
        onClick = onSignOut,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_logout), null, tint = logout, modifier = Modifier.size(18.dp))
            Text(
                stringResource(R.string.g1_home_sign_out),
                style = figmaText(16, FontWeight.SemiBold, -0.39f),
                color = logout,
            )
        }
    }
    Gap(16)
    // Not on the S01 frame: the three G1 screens that no other S01 control leads to.
    MenuCard(R.string.g1f_s01_contact) {
        listOf(
            Triple(GlueckScreen.S11TwoWayCall, R.drawable.ic_g1_call, GlueckScreen.S11TwoWayCall.defaultSampleArg),
            Triple(GlueckScreen.S16PrivateSpace, R.drawable.ic_lock, null),
            Triple(GlueckScreen.S19OfflinePacks, R.drawable.ic_shield_check, profileId),
        ).forEach { (screen, icon, argument) ->
            MenuRow(
                icon,
                stringResource(screen.titleRes),
                if (dark) Color(0xFF007678).copy(alpha = 0.18f) else Color(0xFFEAF8F5),
                if (dark) Color(0xFF8BE2E3) else Color(0xFF005556),
                onClick = { onOpen(screen, argument) },
            )
        }
    }
}

@Composable
private fun RowScope.StatTile(title: String, value: String, note: String, color: Color, valueTracking: Float) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = color,
        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 112.dp),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 16.dp)) {
            Text(title, style = figmaText(13, FontWeight.Normal, -0.46f), color = figmaLabel)
            Gap(4)
            Text(value, style = figmaText(30, FontWeight.Medium, valueTracking), color = MaterialTheme.colorScheme.onSurface)
            Gap(6)
            Text(note, style = figmaText(12, FontWeight.Normal, -0.45f), color = GlueckTheme.colors.textMuted)
        }
    }
}

@Composable
private fun MenuCard(@StringRes title: Int, rows: @Composable ColumnScope.() -> Unit) {
    FigmaCard(padding = PaddingValues(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 28.dp)) {
        Text(
            stringResource(title),
            style = figmaText(13, FontWeight.SemiBold, -0.48f),
            color = GlueckTheme.colors.textMuted,
            modifier = Modifier.padding(start = 10.dp),
        )
        Gap(22)
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = rows)
    }
}

@Composable
private fun MenuRow(
    @DrawableRes icon: Int,
    label: String,
    background: Color,
    tint: Color,
    value: String? = null,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = GlueckTheme.spacing.minTouchTarget)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(Modifier.size(44.dp).background(background, RoundedCornerShape(16.dp)), Alignment.Center) {
            Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(
            label,
            style = figmaText(15, FontWeight.Medium, -0.4f),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        value?.let {
            Text(it, style = figmaText(13, FontWeight.Normal, -0.55f), color = GlueckTheme.colors.textMuted)
            Spacer(Modifier.width(8.dp))
        }
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = GlueckTheme.colors.textMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** "Profile" tab: which profile, the basics and the declared history. */
@Composable
private fun ProfileDetails(content: ProfileContent, form: HistoryForm, viewModel: ProfileViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.md)) {
        if (content.profiles.size > 1) {
            ActionRow {
                content.profiles.forEach {
                    ChoiceChip(demoText(it.profileId, it.displayName), it.profileId == content.profile.profileId) {
                        viewModel.selectProfile(it.profileId)
                    }
                }
            }
        }

        CardColumn {
            SectionTitle(R.string.g1_s01_basics)
            BodyText(demoText(content.profile.profileId, content.profile.displayName))
            content.profile.birthYear?.let { BodyText(stringResource(R.string.g1_s01_birth_year, it)) }
            BodyText(
                stringResource(
                    R.string.g1_revision_by,
                    content.profile.revision,
                    accountName(content.profile.updatedByAccountId),
                    formatTime(content.profile.updatedAtEpochMillis),
                ),
                muted = true,
            )
            GlueckButton(
                text = stringResource(R.string.g1_s01_edit_profile),
                onClick = viewModel::openProfileEdit,
                variant = GlueckButtonVariant.Secondary,
            )
        }

        SectionTitle(R.string.g1_s01_history)
        if (content.history.isEmpty()) BodyText(stringResource(R.string.g1_s01_history_empty), muted = true)
        content.history.forEach { entry ->
            HistoryCard(entry) { viewModel.openEvidence(it, entry.draft.sourceDocument?.revision) }
        }

        CardColumn {
            SectionTitle(R.string.g1_s01_declare)
            ActionRow {
                HealthHistoryKind.entries.forEach {
                    ChoiceChip(stringResource(kindRes(it)), form.kind == it) { viewModel.editForm(kind = it) }
                }
            }
            GlueckTextField(
                value = form.text,
                onValueChange = { viewModel.editForm(text = it) },
                label = stringResource(R.string.g1_s01_declare_label),
                singleLine = false,
                enabled = !form.saving,
            )
            if (content.documents.isNotEmpty()) {
                BodyText(stringResource(R.string.g1_s01_source_label), muted = true)
                ActionRow {
                    ChoiceChip(stringResource(R.string.g1_s01_source_declared), form.source == null) {
                        viewModel.editForm(source = null)
                    }
                    content.documents.forEach {
                        val source = DocumentRevisionRef(it.documentId, it.revision)
                        ChoiceChip(demoText(it.documentId, it.title), form.source == source) {
                            viewModel.editForm(source = source)
                        }
                    }
                }
            }
            GlueckButton(
                text = stringResource(R.string.g1_save),
                onClick = viewModel::addHistory,
                enabled = form.text.isNotBlank(),
                loading = form.saving,
            )
        }
        DisclaimerBanner()
    }
}

/** "Documents" tab: the evidence store and the timeline built from it. */
@Composable
private fun ProfileDocuments(content: ProfileContent, viewModel: ProfileViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.md)) {
        SectionTitle(R.string.g1_s01_documents)
        AddEvidenceButtons(viewModel::pickFile)
        val loading by viewModel.evidenceLoading.collectAsStateWithLifecycle()
        if (content.documents.isEmpty()) BodyText(stringResource(R.string.g1_s01_documents_empty), muted = true)
        content.documents.forEach { document ->
            CardColumn {
                BodyText(demoText(document.documentId, document.title))
                GlueckStatusBadge(stringResource(documentTypeRes(document.type)))
                BodyText(
                    stringResource(
                        R.string.g1_revision_by,
                        document.revision,
                        accountName(document.recordedByAccountId),
                        formatTime(document.recordedAtEpochMillis),
                    ),
                    muted = true,
                )
                if (document.status == DocumentStatus.AVAILABLE) {
                    BodyText(
                        stringResource(
                            if (loading == document.documentId) R.string.g1_s01_downloading else R.string.g1_s01_uploaded,
                        ),
                        muted = true,
                    )
                    GlueckButton(
                        text = stringResource(R.string.g1_s01_open_evidence),
                        onClick = { viewModel.openEvidence(document.documentId) },
                        loading = loading == document.documentId,
                        variant = GlueckButtonVariant.Secondary,
                    )
                } else {
                    BodyText(stringResource(R.string.g1_s01_upload_unfinished), muted = true)
                }
            }
        }

        SectionTitle(R.string.g1_s01_timeline)
        val filter by viewModel.filter.collectAsStateWithLifecycle()
        TimelineFilters(filter, viewModel::setTimelineFilter)
        if (content.pendingTimeline > 0) {
            BodyText(stringResource(R.string.g1_s01_timeline_waiting, content.pendingTimeline), muted = true)
            TextButton(onClick = viewModel::retryTimeline) { Text(stringResource(R.string.action_retry)) }
        }
        if (!content.timelineAvailable) {
            BodyText(stringResource(R.string.g1_s01_timeline_unavailable), muted = true)
        } else if (content.timeline.isEmpty()) {
            BodyText(
                stringResource(
                    if (filter.isActive) R.string.g1_s01_timeline_no_match else R.string.g1_s01_timeline_empty,
                ),
                muted = true,
            )
        }
        content.timeline.forEach { item -> TimelineCard(item, viewModel) }
        DisclaimerBanner()
    }
}

@Composable
private fun TimelineFilters(filter: TimelineFilter, onChange: (TimelineFilter) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    Column {
        ActionRow {
            listOf(null, SourceType.HEALTH_HISTORY, SourceType.DOCUMENT, SourceType.PRESCRIPTION, SourceType.VISIT, SourceType.VACCINATION)
                .forEach { type ->
                    ChoiceChip(stringResource(sourceTypeRes(type)), filter.sourceType == type) {
                        onChange(filter.copy(sourceType = type))
                    }
                }
        }
        ActionRow {
            ChoiceChip(stringResource(R.string.g1_s01_filter_any_date), filter.fromInclusiveEpochMillis == null) {
                onChange(filter.copy(fromInclusiveEpochMillis = null, untilExclusiveEpochMillis = null))
            }
            val from = filter.fromInclusiveEpochMillis
            val until = filter.untilExclusiveEpochMillis
            val label = if (from != null && until != null) {
                val format = SimpleDateFormat("dd/MM/yyyy", LocalConfiguration.current.locales[0])
                "${format.format(Date(from))} – ${format.format(Date(until - 1))}"
            } else {
                stringResource(R.string.g1_s01_filter_dates)
            }
            ChoiceChip(label, from != null) { picking = true }
        }
    }
    if (picking) {
        DateRangeDialog(
            onPicked = { from, until ->
                picking = false
                onChange(filter.copy(fromInclusiveEpochMillis = from, untilExclusiveEpochMillis = until))
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun TimelineCard(item: TimelineItem, viewModel: ProfileViewModel) {
    CardColumn {
        val source = item.event.source
        GlueckStatusBadge(stringResource(sourceTypeRes(source.sourceType)), tone = GlueckBadgeTone.Neutral)
        BodyText(item.event.summary?.let { demoText(source.sourceId, it) } ?: source.sourceId)
        BodyText(
            stringResource(
                R.string.g1_by_at,
                accountName(item.publishedByAccountId),
                formatTime(item.event.timestampUtcEpochMillis),
            ),
            muted = true,
        )
        if (source.sourceType == SourceType.DOCUMENT) {
            GlueckButton(
                text = stringResource(R.string.g1_s01_open_evidence),
                onClick = { viewModel.openEvidence(source.sourceId, item.event.sourceRevision) },
                variant = GlueckButtonVariant.Secondary,
            )
        }
        if (source.sourceType == SourceType.HEALTH_HISTORY) {
            GlueckButton(
                text = stringResource(R.string.g1_s01_open_history),
                onClick = { viewModel.openHistory(source.sourceId, item.event.sourceRevision) },
                variant = GlueckButtonVariant.Secondary,
            )
        }
    }
}

private fun sourceTypeRes(type: SourceType?) = when (type) {
    null -> R.string.g1_s01_filter_all
    SourceType.HEALTH_HISTORY -> R.string.g1_s01_source_history
    SourceType.DOCUMENT -> R.string.g1_s01_source_file
    SourceType.PRESCRIPTION -> R.string.g1_doc_prescription
    SourceType.VISIT -> R.string.g1_s01_source_visit
    SourceType.VACCINATION -> R.string.g1_s01_source_vaccination
    else -> R.string.g1_doc_other
}

@Composable
private fun HistoryCard(entry: HealthHistoryEntry, onOpenEvidence: (String) -> Unit) {
    val draft = entry.draft
    CardColumn {
        ActionRow {
            GlueckStatusBadge(stringResource(kindRes(draft.kind)))
            GlueckStatusBadge(
                text = stringResource(
                    if (draft.sourceKind == RecordSourceKind.FROM_DOCUMENT) {
                        R.string.g1_s01_source_document
                    } else {
                        R.string.g1_s01_source_declared
                    },
                ),
                tone = GlueckBadgeTone.Neutral,
            )
            if (!draft.isActive) {
                GlueckStatusBadge(stringResource(R.string.g1_s01_inactive), tone = GlueckBadgeTone.Warning)
            }
        }
        BodyText(demoText(draft.entryId, draft.text))
        BodyText(
            stringResource(
                R.string.g1_revision_by,
                entry.revision,
                accountName(entry.recordedByAccountId),
                formatTime(entry.recordedAtEpochMillis),
            ),
            muted = true,
        )
        draft.sourceDocument?.let { source ->
            GlueckButton(
                text = stringResource(R.string.g1_s01_open_evidence),
                onClick = { onOpenEvidence(source.documentId) },
                variant = GlueckButtonVariant.Secondary,
            )
        }
    }
}

private fun kindRes(kind: HealthHistoryKind) = when (kind) {
    HealthHistoryKind.ALLERGY -> R.string.g1_kind_allergy
    HealthHistoryKind.CONDITION -> R.string.g1_kind_condition
    HealthHistoryKind.SURGERY -> R.string.g1_kind_surgery
    HealthHistoryKind.FAMILY_HISTORY -> R.string.g1_kind_family
    HealthHistoryKind.OTHER -> R.string.g1_kind_other
}

internal fun documentTypeRes(type: DocumentType) = when (type) {
    DocumentType.PRESCRIPTION -> R.string.g1_doc_prescription
    DocumentType.PURCHASE_RECEIPT -> R.string.g1_doc_receipt
    DocumentType.VACCINATION_CERTIFICATE -> R.string.g1_doc_vaccination
    DocumentType.VISIT_NOTE -> R.string.g1_doc_visit_note
    DocumentType.VISIT_REPORT_PDF -> R.string.g1_doc_visit_report
    DocumentType.CHAT_MEDIA -> R.string.g1_doc_chat_media
    DocumentType.ASSET_CONDITION_PHOTO -> R.string.g1_doc_asset_photo
    DocumentType.OTHER -> R.string.g1_doc_other
}
