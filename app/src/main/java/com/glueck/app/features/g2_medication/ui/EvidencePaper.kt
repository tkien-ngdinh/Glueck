package com.glueck.app.features.g2_medication.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g1_profile_comms.ui.common.PillButton
import com.glueck.app.features.g1_profile_comms.ui.common.PillStyle
import com.glueck.app.features.g1_profile_comms.ui.common.figmaLabel
import com.glueck.app.features.g2_medication.data.EvidenceSession
import com.glueck.app.features.g2_medication.data.EvidenceSource
import com.glueck.app.features.g2_medication.data.OpenPaper

/*
 * Source photos of S03, S05, S17 and S21 (#131). Figma 3293:1210: the card is the "Mở offline" card of S19
 * (3274:2262 / 2342), the dialog is the file dialog of the same frame.
 */

/** Opens stored papers from a card; [state] is the one being read. */
internal class PaperActions(val state: OpenPaper?, val open: (EvidenceSource) -> Unit, val close: () -> Unit)

internal fun EvidenceSession.actions(state: OpenPaper?) = PaperActions(state, ::open, ::close)

internal class PaperRow(val title: String, val subtitle: String, val source: EvidenceSource)

@StringRes
internal fun DocumentType.paperTitle(): Int = when (this) {
    DocumentType.PURCHASE_RECEIPT -> R.string.g2_paper_receipt
    DocumentType.VACCINATION_CERTIFICATE -> R.string.g2_paper_certificate
    else -> R.string.g2_paper_prescription
}

/** One "Xem ảnh" pill per paper. Why a paper did not open is told right under the card. */
@Composable
internal fun PaperCard(rows: List<PaperRow>, paper: PaperActions) {
    val open = stringResource(R.string.g2_paper_open)
    val loadingText = stringResource(R.string.state_loading)
    FrameCard(padding = PaddingValues(horizontal = 18.dp, vertical = 24.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { row ->
                val loading = paper.state?.run { loading && image == null && source == row.source } == true
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        FrameText(row.title, style = frameText(15, FontWeight.SemiBold, -0.35f), color = MaterialTheme.colorScheme.onSurface)
                        FrameText(row.subtitle, style = frameText(12, FontWeight.Normal, -0.46f), color = figmaLabel)
                    }
                    PillButton(
                        open, { paper.open(row.source) },
                        Modifier.frameHeight(36.dp).semantics {
                            contentDescription = "$open, ${row.title}"
                            if (loading) stateDescription = loadingText
                        },
                        style = PillStyle.Outline, height = easyHeight(36.dp), textSize = 13, loading = loading,
                    )
                }
            }
        }
    }
    // With a page open, the dialog above this card tells it.
    paper.state?.takeIf { state -> state.image == null && rows.any { it.source == state.source } }?.error?.let {
        Gap(8)
        G2Feedback(it.g2ErrorRes(), error = true)
    }
}

/** The page of the open paper. It stays on screen while the next one is read. */
@Composable
internal fun PaperDialog(state: OpenPaper?, onPage: (Int) -> Unit, onDismiss: () -> Unit) {
    val image = state?.image ?: return
    val title = stringResource(state.source.type.paperTitle())
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { FrameText(title, style = frameText(24, FontWeight.SemiBold, -0.48f), color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Image(
                    image.bitmap.asImageBitmap(), title,
                    // A white page would run into the white dialog around it.
                    Modifier.fillMaxWidth().border(1.dp, GlueckTheme.colors.cardBorder), contentScale = ContentScale.FillWidth,
                )
                if (image.pageCount > 1) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        PageButton(R.drawable.ic_chevron_left, R.string.g2_previous_page, !state.loading && image.page > 0) { onPage(image.page - 1) }
                        FrameText(
                            stringResource(R.string.g2_paper_page, image.page + 1, image.pageCount),
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = frameText(14, FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface,
                        )
                        PageButton(R.drawable.ic_chevron_right, R.string.g2_next_page, !state.loading && image.page + 1 < image.pageCount) { onPage(image.page + 1) }
                    }
                }
                state.error?.let { G2Feedback(it.g2ErrorRes(), error = true) }
            }
        },
        confirmButton = { GlueckButton(stringResource(R.string.action_close), onDismiss) },
    )
}

@Composable
private fun PageButton(@DrawableRes icon: Int, @StringRes label: Int, enabled: Boolean, onClick: () -> Unit) {
    Surface(onClick, Modifier.size(easyHeight(48.dp)), enabled = enabled, shape = CircleShape, color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, GlueckTheme.colors.cardBorder)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), stringResource(label), Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else GlueckTheme.spacing.disabledAlpha))
        }
    }
}
