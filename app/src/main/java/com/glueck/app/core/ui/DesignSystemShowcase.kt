package com.glueck.app.core.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.glueck.app.core.designsystem.GlueckTheme

/**
 * Reference UI showcase screens (S04 List, S07 Form, S12 Priority Info) with mock data
 * so all 5 feature packages can align on hierarchy, spacing, Light/Dark, and EasyMode.
 */

@Composable
fun ShowcaseS04MedicationSchedule(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    GlueckGradientBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(spacing.screenPadding),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Text(
                text = "Lịch uống thuốc hôm nay",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )

            // Primary focal point: next due medication dose
            GlueckCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "08:00 - Sáng nay",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        GlueckStatusBadge(
                            text = "Sắp tới lịch",
                            tone = GlueckBadgeTone.Warning,
                            icon = Icons.Rounded.Schedule,
                        )
                    }
                    Text(
                        text = "Metformin 500mg",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = "1 viên - Sau bữa ăn sáng",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(modifier = Modifier.height(spacing.xs))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        GlueckButton(
                            text = "Đã uống",
                            onClick = {},
                            variant = GlueckButtonVariant.Primary,
                            leadingIcon = Icons.Rounded.Check,
                            modifier = Modifier.weight(1f),
                        )
                        GlueckButton(
                            text = "Hoãn 15 phút",
                            onClick = {},
                            variant = GlueckButtonVariant.Secondary,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Các cữ khác trong ngày",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "1/3 đã uống",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            // Grouped medication list inside a single card separated by HorizontalDivider
            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Medication,
                                contentDescription = null,
                                modifier = Modifier.padding(spacing.sm),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Amlodipine 5mg",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "07:00 - 1 viên",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        GlueckStatusBadge(
                            text = "Đã uống",
                            tone = GlueckBadgeTone.Success,
                            icon = Icons.Rounded.Check,
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Medication,
                                contentDescription = null,
                                modifier = Modifier.padding(spacing.sm),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Atorvastatin 20mg",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "21:00 - 1 viên trước khi ngủ",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        GlueckStatusBadge(
                            text = "Chờ tới giờ",
                            tone = GlueckBadgeTone.Neutral,
                        )
                    }
                }
            }

            DisclaimerBanner()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShowcaseS07HealthLogForm(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Text(
            text = "Ghi chỉ số sức khỏe",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Chọn loại chỉ số và nhập kết quả đo gần nhất.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            val chipShape = RoundedCornerShape(999.dp)
            FilterChip(selected = true, onClick = {}, shape = chipShape, label = { Text("Huyết áp") })
            FilterChip(selected = false, onClick = {}, shape = chipShape, label = { Text("Đường huyết") })
            FilterChip(selected = false, onClick = {}, shape = chipShape, label = { Text("Nhịp tim") })
        }

        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                Text(
                    text = "Thông số đo huyết áp",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                GlueckTextField(
                    value = "128",
                    onValueChange = {},
                    label = "Tâm thu (mmHg)",
                    supportingText = "Ngưỡng tham chiếu bình thường: 90 – 129 mmHg",
                )
                GlueckTextField(
                    value = "210",
                    onValueChange = {},
                    label = "Tâm trương (mmHg)",
                    errorMessage = "Giá trị vượt ngưỡng hợp lệ (40 – 140 mmHg). Vui lòng kiểm tra lại.",
                )
                GlueckTextField(
                    value = "Đo sau khi nghỉ 10 phút",
                    onValueChange = {},
                    label = "Ghi chú",
                    singleLine = false,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            GlueckButton(
                text = "Hủy",
                onClick = {},
                variant = GlueckButtonVariant.Secondary,
            )
            GlueckButton(
                text = "Lưu chỉ số",
                onClick = {},
                variant = GlueckButtonVariant.Primary,
                leadingIcon = Icons.Rounded.Add,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun ShowcaseS12EmergencyCard(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Text(
            text = "Thẻ khẩn cấp",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )

        // Priority info block: critical allergy & primary emergency action
        GlueckCard(containerColor = extended.dangerContainer) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = extended.danger,
                    contentColor = extended.onDanger,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 2.dp),
                        )
                        Text(
                            text = "Ưu tiên cấp cứu",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                Text(
                    text = "Nguyễn Văn An - 72 tuổi",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = extended.onDangerContainer,
                )
                Text(
                    text = "Nhóm máu: O+ - Dị ứng nặng: Penicillin",
                    style = MaterialTheme.typography.bodyLarge,
                    color = extended.onDangerContainer,
                )
                Spacer(modifier = Modifier.height(spacing.xs))
                GlueckButton(
                    text = "Gọi người thân (0903 xxx xxx)",
                    onClick = {},
                    variant = GlueckButtonVariant.Danger,
                    leadingIcon = Icons.Rounded.Call,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Text(
                    text = "Thuốc đang dùng thường xuyên",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "• Metformin 500mg (Sáng, Tối)\n• Amlodipine 5mg (Sáng)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        DisclaimerBanner()
    }
}

@Preview(name = "S04 Light Normal", showBackground = true)
@Composable
private fun PreviewS04LightNormal() {
    GlueckTheme(darkTheme = false, easyMode = false) { ShowcaseS04MedicationSchedule() }
}

@Preview(name = "S04 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS04DarkNormal() {
    GlueckTheme(darkTheme = true, easyMode = false) { ShowcaseS04MedicationSchedule() }
}

@Preview(name = "S04 Light EasyMode", showBackground = true)
@Composable
private fun PreviewS04LightEasy() {
    GlueckTheme(darkTheme = false, easyMode = true) { ShowcaseS04MedicationSchedule() }
}

@Preview(name = "S04 Dark EasyMode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS04DarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) { ShowcaseS04MedicationSchedule() }
}

@Preview(name = "S07 Light Normal", showBackground = true)
@Composable
private fun PreviewS07LightNormal() {
    GlueckTheme(darkTheme = false, easyMode = false) { ShowcaseS07HealthLogForm() }
}

@Preview(name = "S07 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS07DarkNormal() {
    GlueckTheme(darkTheme = true, easyMode = false) { ShowcaseS07HealthLogForm() }
}

@Preview(name = "S07 Light EasyMode", showBackground = true)
@Composable
private fun PreviewS07LightEasy() {
    GlueckTheme(darkTheme = false, easyMode = true) { ShowcaseS07HealthLogForm() }
}

@Preview(name = "S07 Dark EasyMode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS07DarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) { ShowcaseS07HealthLogForm() }
}

@Preview(name = "S12 Light Normal", showBackground = true)
@Composable
private fun PreviewS12LightNormal() {
    GlueckTheme(darkTheme = false, easyMode = false) { ShowcaseS12EmergencyCard() }
}

@Preview(name = "S12 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS12DarkNormal() {
    GlueckTheme(darkTheme = true, easyMode = false) { ShowcaseS12EmergencyCard() }
}

@Preview(name = "S12 Light EasyMode", showBackground = true)
@Composable
private fun PreviewS12LightEasy() {
    GlueckTheme(darkTheme = false, easyMode = true) { ShowcaseS12EmergencyCard() }
}

@Preview(name = "S12 Dark EasyMode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS12DarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) { ShowcaseS12EmergencyCard() }
}
