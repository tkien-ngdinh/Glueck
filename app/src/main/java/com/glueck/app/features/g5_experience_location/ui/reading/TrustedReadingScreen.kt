package com.glueck.app.features.g5_experience_location.ui.reading

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.model.ReadingTopic
import com.glueck.app.features.g5_experience_location.model.TrustedArticle
import com.glueck.app.features.g5_experience_location.ui.common.G5ActionRow
import com.glueck.app.features.g5_experience_location.ui.common.G5BodyText
import com.glueck.app.features.g5_experience_location.ui.common.G5CardColumn
import com.glueck.app.features.g5_experience_location.ui.common.G5ChoiceChip
import com.glueck.app.features.g5_experience_location.ui.common.G5IconBox
import com.glueck.app.features.g5_experience_location.ui.common.G5Screen
import com.glueck.app.features.g5_experience_location.ui.common.G5StateHost

@Composable
fun TrustedReadingRoute(
    onBack: () -> Unit,
    viewModel: TrustedReadingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val topic by viewModel.selectedTopic.collectAsStateWithLifecycle()
    val expandedId by viewModel.expandedArticleId.collectAsStateWithLifecycle()

    TrustedReadingScreen(
        state = state,
        selectedTopic = topic,
        expandedArticleId = expandedId,
        onBack = onBack,
        onRetry = viewModel::retry,
        onSelectTopic = viewModel::selectTopic,
        onToggleArticle = viewModel::toggleArticle,
    )
}

@Composable
fun TrustedReadingScreen(
    state: UiState<List<TrustedArticle>>,
    selectedTopic: ReadingTopic,
    expandedArticleId: String?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSelectTopic: (ReadingTopic) -> Unit,
    onToggleArticle: (String) -> Unit,
) {
    G5Screen(titleRes = GlueckScreen.S15TrustedReading.titleRes, onBack = onBack) {
        G5ActionRow {
            ReadingTopic.entries.forEach { topic ->
                val labelRes = when (topic) {
                    ReadingTopic.ALL -> R.string.g5_s15_topic_all
                    ReadingTopic.ELDERLY_CARE -> R.string.g5_s15_topic_elderly
                    ReadingTopic.MEDICATION_SAFETY -> R.string.g5_s15_topic_meds
                    ReadingTopic.CHRONIC_CARE -> R.string.g5_s15_topic_chronic
                    ReadingTopic.FALL_PREVENTION -> R.string.g5_s15_topic_fall
                }
                G5ChoiceChip(
                    label = stringResource(labelRes),
                    selected = selectedTopic == topic,
                    onClick = { onSelectTopic(topic) },
                )
            }
        }

        G5StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g5_s15_empty) { articles ->
            articles.forEach { article ->
                val expanded = expandedArticleId == article.articleId
                TrustedArticleCard(
                    article = article,
                    expanded = expanded,
                    onToggle = { onToggleArticle(article.articleId) },
                )
            }
        }
    }
}

@Composable
private fun TrustedArticleCard(
    article: TrustedArticle,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    G5CardColumn {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            G5IconBox(icon = Icons.Rounded.AutoStories)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = article.title, style = MaterialTheme.typography.titleMedium)
                G5BodyText(
                    stringResource(
                        R.string.g5_s15_meta,
                        article.publishedDateLabel,
                        article.referenceCode,
                        article.readMinutes,
                    ),
                    muted = true,
                )
            }
        }

        GlueckStatusBadge(
            text = stringResource(R.string.g5_s15_verified_source, article.sourceOrganization),
            tone = GlueckBadgeTone.Success,
            icon = Icons.Rounded.Verified,
        )
        G5BodyText(stringResource(R.string.g5_s15_verified_by, article.verifiedBy), muted = true)
        G5BodyText(article.summary)

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
                HorizontalDivider()
                G5BodyText(article.body)
            }
        }

        GlueckButton(
            text = stringResource(if (expanded) R.string.g5_s15_collapse else R.string.g5_s15_read_more),
            onClick = onToggle,
            variant = GlueckButtonVariant.Secondary,
            leadingIcon = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
        )
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TrustedReadingScreenPreview() {
    GlueckTheme {
        TrustedReadingScreen(
            state = UiState.Success(
                listOf(
                    TrustedArticle(
                        articleId = "art-01",
                        title = "Theo dõi huyết áp tại nhà đúng cách cho người cao tuổi",
                        summary = "Hướng dẫn tư thế đo, thời điểm đo chuẩn và cách ghi nhận kết quả.",
                        body = "Đo huyết áp vào cùng khung giờ sáng và tối mỗi ngày.",
                        topic = ReadingTopic.CHRONIC_CARE,
                        sourceOrganization = "Hội Tim mạch học Việt Nam & Bộ Y tế",
                        verifiedBy = "BS. CKII Trần Minh Quân",
                        publishedDateLabel = "11/2026",
                        referenceCode = "BYT-THH-2026-01",
                        readMinutes = 4,
                    ),
                ),
            ),
            selectedTopic = ReadingTopic.ALL,
            expandedArticleId = "art-01",
            onBack = {},
            onRetry = {},
            onSelectTopic = {},
            onToggleArticle = {},
        )
    }
}
