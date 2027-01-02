package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glueck.app.R
import com.glueck.app.core.designsystem.Charcoal800
import com.glueck.app.core.designsystem.Cyan600
import com.glueck.app.core.designsystem.Emerald300
import com.glueck.app.core.designsystem.Emerald700
import com.glueck.app.core.designsystem.Indigo100
import com.glueck.app.core.designsystem.Indigo25
import com.glueck.app.core.designsystem.Slate100
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.features.g1_profile_comms.ui.common.BackButton
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaPage
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g1_profile_comms.ui.common.RingBadge
import com.glueck.app.features.g1_profile_comms.ui.common.isDarkTheme
import com.glueck.app.features.g1_profile_comms.ui.common.sparkleMesh
import com.glueck.app.features.g1_profile_comms.ui.common.warmMesh
import com.glueck.app.features.g2_medication.data.ChangeKind
import com.glueck.app.features.g2_medication.data.ChangeLine
import com.glueck.app.features.g2_medication.data.MedicationChangeSet
import com.glueck.app.features.g2_medication.data.SCHEDULE_ZONE
import com.glueck.app.features.g2_medication.data.ScheduleLine
import com.glueck.app.features.g2_medication.data.demoDay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone

/* S17 (Figma 2062:6651 / 6743, 412x915). */

/** Back button, centered comparison, two actions pinned 30dp above the bottom edge. */
@Composable
internal fun TransitionPage(onBack: () -> Unit, changeSet: MedicationChangeSet?, content: @Composable ColumnScope.() -> Unit) {
    var dialog by rememberSaveable { mutableStateOf(0) }
    FigmaPage(
        footer = {
            Gap(16)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FrameOutlineButton(stringResource(R.string.g2_s17_view), { dialog = 1 }, Modifier.weight(149.2f), 54.dp, 16, changeSet != null)
                FrameCta(stringResource(R.string.g2_s17_apply), { dialog = 2 }, Modifier.weight(220.8f), 54.dp, 16, changeSet != null, pinned = true)
            }
        },
    ) {
        BackButton(onBack)
        content()
    }
    if (changeSet == null || dialog == 0) return
    AlertDialog(
        onDismissRequest = { dialog = 0 },
        title = { Text(stringResource(if (dialog == 1) R.string.g2_s17_view else R.string.g2_s17_apply)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (dialog == 1) {
                    G2Detail(stringResource(R.string.g2_old_source, changeSet.previous.prescriptionId, changeSet.previous.revision))
                    G2Detail(stringResource(R.string.g2_new_source, changeSet.latest.prescriptionId, changeSet.latest.revision))
                    changeSet.lines.forEach { line ->
                        G2Heading(stringResource(line.kind.label()))
                        G2Detail(stringResource(R.string.g2_old_line, line.old.display()))
                        G2Detail(stringResource(R.string.g2_new_line, line.new.display()))
                    }
                } else {
                    // The FAKE comparison has no saved schedule behind it, so the action says so instead of pretending.
                    G2Detail(stringResource(R.string.g2_s17_apply_unavailable))
                }
            }
        },
        confirmButton = { TextButton(onClick = { dialog = 0 }) { Text(stringResource(R.string.g2_back)) } },
    )
}

internal fun ChangeKind.label() = when (this) {
    ChangeKind.KEEP -> R.string.g2_change_keep
    ChangeKind.CHANGE -> R.string.g2_change_adjust
    ChangeKind.STOP -> R.string.g2_change_stop
    ChangeKind.ADD -> R.string.g2_change_add
    ChangeKind.UNCLEAR -> R.string.g2_change_unclear
}

/** One medicine row. [label] replaces the name of the change, [attention] marks a line the user still has to settle. */
internal class TransitionRow(
    val line: ChangeLine, val label: Int? = null, val attention: Boolean = line.kind == ChangeKind.UNCLEAR, val onClick: (() -> Unit)? = null,
)

@Composable
internal fun PrescriptionTransitionContent(changeSet: MedicationChangeSet) = TransitionBody(
    changeSet.profileName, R.string.g2_s17_date, changeSet.prescribedAt, TransitionStatus(R.string.g2_s17_pending, FrameTone.SUCCESS),
    changeSet.lines.map { TransitionRow(it) },
) {
    Gap(16)
    S17Note()
}

/** The S17 frame: badge, number of changes, status, fact card, then [below]. */
@Composable
internal fun TransitionBody(
    profileName: String?, dateLabel: Int, date: Long?, status: TransitionStatus, rows: List<TransitionRow>,
    below: @Composable ColumnScope.() -> Unit,
) {
    val dark = isDarkTheme
    val changed = rows.count { it.line.kind != ChangeKind.KEEP }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Gap(22)
        // In the light frame the outer ring covers the inner one, so both read as one pale band.
        val ring = if (dark) Cyan600.copy(alpha = 0.18f) else Indigo25
        RingBadge(R.drawable.ic_binoculars, { warmMesh() }, size = 72.dp, iconSize = 30.2.dp, cornerRadius = 23.dp, inner = ring)
        Gap(15)
        FrameText(pluralStringResource(R.plurals.g2_s17_changes, changed, changed), Modifier.semantics { heading() }, style = frameText(40, FontWeight.Bold, -1.89f),
            color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        Spacer(Modifier.height(2.3.dp))
        FrameText(stringResource(R.string.g2_s17_subtitle), style = frameText(15, FontWeight.Normal, -0.3f), color = GlueckTheme.colors.textMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(11.7.dp))
        FrameBadge(stringResource(status.label), status.tone, minWidth = 82.9.dp, height = 28.dp, radius = 14.dp, bordered = false,
            start = 10.dp, end = 10.dp, tracking = -0.5f)
        Gap(16)
        FrameCard(padding = PaddingValues(start = 18.dp, end = 18.dp, top = 5.6.dp, bottom = 6.dp)) {
            date?.let {
                S17Row(stringResource(dateLabel), SimpleDateFormat("dd/MM/yyyy · HH:mm", g2Locale())
                    .apply { timeZone = TimeZone.getTimeZone(SCHEDULE_ZONE) }.format(Date(it)))
            }
            profileName?.let { S17Row(stringResource(R.string.g2_s17_profile), it) }
            if (date != null || profileName != null) {
                HorizontalDivider(color = if (dark) Charcoal800 else Slate100)
            }
            rows.forEach { row ->
                val line = row.line
                S17Row(
                    (line.new ?: line.old)?.product?.displayName ?: stringResource(R.string.g2_no_line), stringResource(row.label ?: line.kind.label()),
                    when {
                        row.attention -> MaterialTheme.colorScheme.error
                        line.kind == ChangeKind.STOP -> if (dark) Emerald300 else Emerald700
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    row.onClick,
                )
            }
        }
        below()
    }
}

@Composable
internal fun S17Note() {
    val strong = MaterialTheme.colorScheme.onSurface
    val lead = stringResource(R.string.g2_s17_note_lead)
    val state = stringResource(R.string.g2_s17_note_state)
    val rest = stringResource(R.string.g2_s17_note_rest)
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (isDarkTheme) Cyan600.copy(alpha = 0.35f) else Indigo100)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 17.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).sparkleMesh(), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_sparkle), null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(12.dp))
            val style = frameText(13, FontWeight.Normal, -0.44f)
            FrameText(
                buildAnnotatedString {
                    append("$lead ")
                    withStyle(SpanStyle(color = strong, fontWeight = FontWeight.Bold)) { append(state) }
                    append(" $rest")
                },
                style = style.copy(lineHeight = (style.fontSize.value * 19f / 13f).sp), color = GlueckTheme.colors.textSecondary,
            )
        }
    }
}

@Composable
internal fun S17Row(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = if (onClick != null) easyHeight(40.dp) else 40.dp)
        .then(if (onClick != null) Modifier.clickable(onClickLabel = stringResource(R.string.g2_s17_edit_line), role = Role.Button, onClick = onClick) else Modifier), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FrameText(label, Modifier.weight(1f), style = frameText(14, FontWeight.Normal, -0.5f), color = GlueckTheme.colors.textMuted)
        FrameText(value, style = frameText(14, FontWeight.SemiBold, -0.35f), color = valueColor, textAlign = TextAlign.End)
    }
}

@Composable
private fun ScheduleLine?.display(): String {
    if (this == null) return stringResource(R.string.g2_no_line)
    val time = minuteOfDay?.let { g2Time(demoDay(0).timeInMillis + it * 60_000L) } ?: stringResource(R.string.g2_time_missing)
    return stringResource(R.string.g2_line_time, product.displayName, time)
}
