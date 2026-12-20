package com.glueck.app.features.g3_tracking_chat.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode

// Colors shared by the S07 and S08 frames in the December 20 handoff.
internal object JournalColors {
    val dark: Boolean @Composable get() = MaterialTheme.colorScheme.background.luminance() < .5f
    val canvas: Color @Composable get() = if (dark) Color(0xFF111112) else Color(0xFFF4F4F5)
    val card: Color @Composable get() = if (dark) Color(0xFF1C1C1E) else Color.White
    val muted: Color @Composable get() = if (dark) Color(0xFF28282B) else Color(0xFFF2F4F7)
    val ink: Color @Composable get() = if (dark) Color(0xFFF5F5F7) else Color(0xFF101828)
    val secondary: Color @Composable get() = if (dark) Color(0xFFD4D4D8) else Color(0xFF344054)
    val line: Color @Composable get() = if (dark) Color(0xFF39393D) else Color(0xFFE4E7EC)
    val inverse: Color @Composable get() = if (dark) Color(0xFFF5F5F7) else Color(0xFF101828)
    val onInverse: Color @Composable get() = if (dark) Color(0xFF101828) else Color.White
    val teal: Color @Composable get() = if (dark) Color(0xFF49C8C3) else Color(0xFF006B6D)
    val tealSoft: Color @Composable get() = if (dark) Color(0xFF173837) else Color(0xFFEAF8F5)
    val green: Color @Composable get() = if (dark) Color(0xFF75E0A7) else Color(0xFF067647)
    val greenSoft: Color @Composable get() = if (dark) Color(0xFF17372A) else Color(0xFFECFDF3)
    val danger: Color @Composable get() = if (dark) Color(0xFFFDA29B) else Color(0xFFB42318)
    val dangerSoft: Color @Composable get() = if (dark) Color(0xFF3C2223) else Color(0xFFFEF3F2)
    val warning: Color @Composable get() = if (dark) Color(0xFFFEC84B) else Color(0xFF933B08)
    val warningSoft: Color @Composable get() = if (dark) Color(0xFF402F17) else Color(0xFFFFFAEB)
}

@Composable
internal fun JournalPage(
    header: @Composable () -> Unit,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    gap: Int = 16,
    content: @Composable ColumnScope.() -> Unit,
) {
    val top = (52.dp - WindowInsets.statusBars.asPaddingValues().calculateTopPadding()).coerceAtLeast(0.dp)
    Column(
        Modifier.fillMaxSize().background(JournalColors.canvas)
            .statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 16.dp),
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(top = top, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(gap.dp),
        ) {
            header()
            content()
        }
        if (footer != null) {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = footer)
        }
    }
}

@Composable
internal fun JournalBack(
    back: () -> Unit,
    label: String? = null,
    centered: Boolean = false,
    enabled: Boolean = true,
    detail: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(onClick = back, enabled = enabled, shape = CircleShape, color = JournalColors.card,
                contentColor = JournalColors.ink, modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.nav_back), Modifier.size(20.dp))
                }
            }
            if (label != null && !centered) {
                Column {
                    JournalText(label, if (detail == null) 15 else 28, FontWeight.SemiBold,
                        if (detail == null) JournalColors.secondary else JournalColors.ink)
                    detail?.let { JournalText(it, 13, color = JournalColors.secondary) }
                }
            }
        }
        if (trailing != null) Box(Modifier.align(Alignment.CenterEnd)) { trailing() }
        if (label != null && centered) {
            JournalText(label, 17, FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center).padding(horizontal = 52.dp))
        }
    }
}

@Composable
internal fun JournalText(
    text: String,
    size: Int = 14,
    weight: FontWeight = FontWeight.Normal,
    color: Color = JournalColors.ink,
    modifier: Modifier = Modifier,
) {
    Text(text, modifier, color, style = MaterialTheme.typography.bodyMedium.copy(
        fontSize = size.sp, lineHeight = (size + if (size >= 28) 6 else 5).sp, fontWeight = weight,
        letterSpacing = 0.sp,
    ).scaledForEasyMode())
}

@Composable
internal fun JournalHeading(title: String, description: String? = null, size: Int = 32) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        JournalText(title, size, FontWeight.Bold)
        description?.let { JournalText(it, 15, color = JournalColors.secondary) }
    }
}

@Composable
internal fun JournalCard(
    modifier: Modifier = Modifier,
    color: Color = JournalColors.card,
    radius: Int = 20,
    padding: Int = 16,
    gap: Int = 8,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(radius.dp), color = color) {
        Column(Modifier.padding(padding.dp), verticalArrangement = Arrangement.spacedBy(gap.dp), content = content)
    }
}

@Composable
internal fun JournalAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    secondary: Boolean = false,
    accent: Boolean = false,
    destructive: Boolean = false,
    pill: Boolean = true,
    trailing: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val color = when {
        secondary -> JournalColors.card
        accent -> JournalColors.teal
        destructive -> JournalColors.danger
        else -> JournalColors.inverse
    }
    val ink = if (secondary) JournalColors.ink else if (accent || destructive) {
        if (JournalColors.dark) Color(0xFF101828) else Color.White
    } else JournalColors.onInverse
    Button(onClick, modifier.heightIn(min = maxOf(if (pill) 54.dp else 50.dp, GlueckTheme.spacing.minTouchTarget)),
        enabled = enabled, shape = if (pill) CircleShape else RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = ink,
            disabledContainerColor = color.copy(alpha = .35f), disabledContentColor = ink),
    ) {
        JournalText(label, 15, FontWeight.SemiBold, LocalContentColor.current)
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Icon(trailing, null, Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun JournalTag(label: String, color: Color = JournalColors.muted, ink: Color = JournalColors.secondary) {
    Surface(shape = CircleShape, color = color) {
        JournalText(label, 12, FontWeight.SemiBold, ink, Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
internal fun JournalField(
    label: String,
    value: String,
    change: (String) -> Unit,
    modifier: Modifier = Modifier,
    suffix: String? = null,
    hint: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    options: KeyboardOptions = KeyboardOptions.Default,
    pill: Boolean = false,
    placeholder: String? = null,
) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        JournalText(label, 14, FontWeight.SemiBold)
        BasicTextField(
            value, change, Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
            enabled = enabled, singleLine = true, keyboardOptions = options,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = JournalColors.ink).scaledForEasyMode(),
            cursorBrush = SolidColor(JournalColors.teal),
            decorationBox = { inner ->
                val border = when {
                    isError -> JournalColors.danger
                    focused -> JournalColors.teal
                    else -> JournalColors.line
                }
                Surface(shape = if (pill) CircleShape else RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, border), color = JournalColors.card) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            if (value.isEmpty() && placeholder != null) JournalText(placeholder, 16, color = JournalColors.secondary)
                            inner()
                        }
                        suffix?.let { JournalText(it, 13, color = JournalColors.secondary) }
                    }
                }
            },
        )
        hint?.let { JournalText(it, 13, color = if (isError) JournalColors.danger else JournalColors.secondary) }
    }
}

@Composable
internal fun JournalSelect(label: String, value: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, pill: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (label.isNotEmpty()) JournalText(label, 14, FontWeight.SemiBold)
        Surface(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled,
            shape = if (pill) CircleShape else RoundedCornerShape(12.dp), color = JournalColors.card, border = BorderStroke(1.dp, JournalColors.line)) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                JournalText(value, 14, modifier = Modifier.weight(1f))
                Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(16.dp), tint = JournalColors.secondary)
            }
        }
    }
}

@Composable
internal fun JournalNotice(title: String, detail: String? = null, error: Boolean = false) {
    JournalCard(color = if (error) JournalColors.dangerSoft else JournalColors.tealSoft, radius = 14, padding = 12) {
        JournalText(title, 14, FontWeight.SemiBold, if (error) JournalColors.danger else JournalColors.teal)
        detail?.let { JournalText(it, color = JournalColors.secondary) }
    }
}
