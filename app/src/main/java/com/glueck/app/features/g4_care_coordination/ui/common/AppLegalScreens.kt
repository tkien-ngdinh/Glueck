package com.glueck.app.features.g4_care_coordination.ui.common

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.glueckBrandMarkMesh
import com.glueck.app.core.ui.glueckPageBackground

/**
 * Single numbered section entry inside legal/policy draft screens (`APP-TERMS`, `APP-PRIVACY`).
 */
data class LegalDraftSection(
    val number: Int,
    @param:StringRes val titleRes: Int,
    @param:StringRes val bodyRes: Int,
)

/**
 * `APP-TERMS` · Điều khoản sử dụng (Figma 2074:1956 Light / 2074:2035 Dark).
 *
 * @param onNavigateBack Invoked by top back icon button or bottom "Quay lại" CTA.
 * @param modifier Optional root modifier.
 */
@Composable
fun AppTermsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppLegalDocumentContent(
        titleRes = R.string.app_terms_title,
        summaryBodyRes = R.string.app_terms_summary_body,
        sections = listOf(
            LegalDraftSection(1, R.string.app_terms_item1_title, R.string.app_terms_item1_body),
            LegalDraftSection(2, R.string.app_terms_item2_title, R.string.app_terms_item2_body),
            LegalDraftSection(3, R.string.app_terms_item3_title, R.string.app_terms_item3_body),
            LegalDraftSection(4, R.string.app_terms_item4_title, R.string.app_terms_item4_body),
        ),
        bottomCtaRes = R.string.app_common_back,
        onNavigateBack = onNavigateBack,
        modifier = modifier,
    )
}

/**
 * `APP-PRIVACY` · Quyền riêng tư (Figma 2074:2118 Light / 2074:2197 Dark).
 *
 * @param onNavigateBack Invoked by top back icon button or bottom "Về cài đặt" CTA.
 * @param modifier Optional root modifier.
 */
@Composable
fun AppPrivacyScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppLegalDocumentContent(
        titleRes = R.string.app_privacy_title,
        summaryBodyRes = R.string.app_privacy_summary_body,
        sections = listOf(
            LegalDraftSection(1, R.string.app_privacy_item1_title, R.string.app_privacy_item1_body),
            LegalDraftSection(2, R.string.app_privacy_item2_title, R.string.app_privacy_item2_body),
            LegalDraftSection(3, R.string.app_privacy_item3_title, R.string.app_privacy_item3_body),
            LegalDraftSection(4, R.string.app_privacy_item4_title, R.string.app_privacy_item4_body),
        ),
        bottomCtaRes = R.string.app_privacy_cta,
        onNavigateBack = onNavigateBack,
        modifier = modifier,
    )
}

@Composable
private fun AppLegalDocumentContent(
    @StringRes titleRes: Int,
    @StringRes summaryBodyRes: Int,
    sections: List<LegalDraftSection>,
    @StringRes bottomCtaRes: Int,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 11.dp, bottom = spacing.md),
        ) {
            // Top bar: Back circle button + "Nội dung chờ duyệt" pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckCircleIconButton(
                    iconRes = R.drawable.ic_chevron_left,
                    contentDescription = stringResource(R.string.g4_back_content_desc),
                    sizeDp = 44.dp,
                    bordered = false,
                    onClick = onNavigateBack,
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.heightIn(min = 40.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.app_common_pending_review),
                            style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                            color = extended.textSecondary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.96).sp),
                color = MaterialTheme.colorScheme.onBackground,
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Summary card with subtle teal rim matching Figma
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = if (isDark) Color(0xFF131D1E) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isDark) Color(0xFF214A4A) else Color(0xFFD0ECE8),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .glueckBrandMarkMesh(cornerRadius = 20.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sparkle),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.app_common_summary_title),
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(summaryBodyRes),
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                            color = extended.textSecondary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Numbered draft clauses card
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    sections.forEach { section ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isDark) Color(0xFF2B2B2F) else Color(0xFFF2F4F7),
                                modifier = Modifier.size(28.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = section.number.toString(),
                                        style = GlueckTextStyles.label12Medium.scaledForEasyMode(),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = stringResource(section.titleRes),
                                    style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(section.bodyRes),
                                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                                    color = extended.textMuted,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.app_common_design_draft_footer),
                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                color = extended.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }

        // Bottom pill CTA
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 24.dp),
        ) {
            Button(
                onClick = onNavigateBack,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = extended.saveCtaSurface,
                    contentColor = extended.onSaveCta,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp),
            ) {
                Text(
                    text = stringResource(bottomCtaRes),
                    style = MaterialTheme.typography.titleMedium,
                    color = extended.onSaveCta,
                )
            }
        }
    }
}

private const val PREVIEW_DEVICE = "spec:width=412dp,height=915dp,dpi=420"

@Preview(name = "APP-TERMS Light Normal", showBackground = true, device = PREVIEW_DEVICE)
@Composable
private fun PreviewAppTermsLight() {
    GlueckTheme(darkTheme = false, easyMode = false) { AppTermsScreen(onNavigateBack = {}) }
}

@Preview(name = "APP-TERMS Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = PREVIEW_DEVICE)
@Composable
private fun PreviewAppTermsDark() {
    GlueckTheme(darkTheme = true, easyMode = false) { AppTermsScreen(onNavigateBack = {}) }
}

@Preview(name = "APP-PRIVACY Light Normal", showBackground = true, device = PREVIEW_DEVICE)
@Composable
private fun PreviewAppPrivacyLight() {
    GlueckTheme(darkTheme = false, easyMode = false) { AppPrivacyScreen(onNavigateBack = {}) }
}

@Preview(name = "APP-PRIVACY Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = PREVIEW_DEVICE)
@Composable
private fun PreviewAppPrivacyDark() {
    GlueckTheme(darkTheme = true, easyMode = false) { AppPrivacyScreen(onNavigateBack = {}) }
}
