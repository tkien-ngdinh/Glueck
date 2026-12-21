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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode

// Palette and line heights from the approved S07 and S08 V2 frames.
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
    val brand = Color(0xFF006B6D)
    val teal: Color @Composable get() = if (dark) Color(0xFF49C8C3) else brand
    val tealSoft: Color @Composable get() = if (dark) Color(0xFF173837) else Color(0xFFEAF8F5)
    val green: Color @Composable get() = if (dark) Color(0xFF75E0A7) else Color(0xFF067647)
    val greenSoft: Color @Composable get() = if (dark) Color(0xFF17372A) else Color(0xFFECFDF3)
    val danger: Color @Composable get() = if (dark) Color(0xFFFDA29B) else Color(0xFFB42318)
    val dangerSoft: Color @Composable get() = if (dark) Color(0xFF3C2223) else Color(0xFFFEF3F2)
    val violet: Color @Composable get() = if (dark) Color(0xFFC4B5FD) else Color(0xFF4934A0)
    val violetSoft: Color @Composable get() = if (dark) Color(0xFF272238) else Color(0xFFF2EDFF)
    val warning: Color @Composable get() = if (dark) Color(0xFFFEC84B) else Color(0xFF933B08)
    val warningSoft: Color @Composable get() = if (dark) Color(0xFF402F17) else Color(0xFFFFFAEB)
}

@Composable
internal fun JournalPage(
    header: @Composable () -> Unit,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    gap: Int = 16,
    topAt: Int = 52,
    footerBottom: Int = 30,
    darkGlow: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val top = (topAt.dp - WindowInsets.statusBars.asPaddingValues().calculateTopPadding()).coerceAtLeast(0.dp)
    val bottom = (footerBottom.dp - WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()).coerceAtLeast(0.dp)
    Column(
        Modifier.fillMaxSize().journalBackdrop(darkGlow)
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
            Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = bottom),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = footer)
        }
    }
}

@Composable
private fun Modifier.journalBackdrop(darkGlow: Boolean): Modifier {
    val canvas = JournalColors.canvas
    if (!darkGlow || !JournalColors.dark) return background(canvas)
    return background(canvas).drawWithCache {
        val glow = Brush.radialGradient(
            listOf(Color(0x263C7270), Color.Transparent),
            center = Offset(size.width * .32f, size.height),
            radius = size.width * 1.1f,
        )
        onDrawBehind { drawRect(glow) }
    }
}

@Composable
internal fun JournalBack(
    back: () -> Unit,
    label: String? = null,
    centered: Boolean = false,
    enabled: Boolean = true,
    detail: String? = null,
    buttonSize: Int = if (detail == null) 48 else 44,
    backGap: Int = if (buttonSize == 44) 12 else 8,
    trailing: (@Composable () -> Unit)? = null,
) {
    Box(Modifier.fillMaxWidth().heightIn(min = if (detail == null) buttonSize.dp else 56.dp)) {
        Row(
            modifier = Modifier.align(Alignment.CenterStart),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(backGap.dp),
        ) {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                Surface(onClick = back, enabled = enabled, shape = CircleShape, color = JournalColors.card,
                    contentColor = JournalColors.ink, modifier = Modifier.size(buttonSize.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.nav_back), Modifier.size(20.dp))
                    }
                }
            }
            if (label != null && !centered) {
                Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    JournalText(label, if (detail == null) 15 else 28, FontWeight.SemiBold,
                        if (detail == null) JournalColors.secondary else JournalColors.ink,
                        line = if (detail == null) 20 else 34)
                    detail?.let { JournalText(it, 13, color = JournalColors.secondary, line = 18) }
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
    line: Int = size + if (size >= 28) 6 else if (size >= 17) 5 else 4,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    Text(text, modifier.heightIn(min = line.dp).wrapContentHeight(), color,
        textAlign = textAlign, maxLines = maxLines, overflow = overflow,
        style = MaterialTheme.typography.bodyMedium.copy(
        fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
        letterSpacing = 0.sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
    ).scaledForEasyMode())
}

@Composable
internal fun JournalHeading(
    title: String,
    description: String? = null,
    size: Int = 32,
    gap: Int = 8,
    descriptionLine: Int = 24,
) {
    Column(verticalArrangement = Arrangement.spacedBy(gap.dp)) {
        JournalText(title, size, FontWeight.Bold)
        description?.let { JournalText(it, 16, color = JournalColors.secondary, line = descriptionLine) }
    }
}

@Composable
internal fun JournalCard(
    modifier: Modifier = Modifier,
    color: Color = JournalColors.card,
    radius: Int = 20,
    padding: Int = 16,
    gap: Int = 8,
    tinted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val overlay = if (JournalColors.dark) .20f else .09f
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(radius.dp), color = color) {
        val fill = if (tinted) Modifier.background(Brush.verticalGradient(listOf(Color(0xFF078A89).copy(alpha = overlay), JournalColors.brand.copy(alpha = overlay)))) else Modifier
        Column(fill.padding(padding.dp), verticalArrangement = Arrangement.spacedBy(gap.dp), content = content)
    }
}

@Composable
internal fun JournalAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    secondary: Boolean = false,
    destructive: Boolean = false,
    pill: Boolean = true,
    trailing: androidx.compose.ui.graphics.vector.ImageVector? = null,
    leading: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val shape = if (pill) CircleShape else RoundedCornerShape(14.dp)
    val color = if (secondary) JournalColors.card else if (destructive) JournalColors.dangerSoft else JournalColors.brand
    val ink = if (secondary) JournalColors.ink else if (destructive) JournalColors.danger else Color.White
    val height = maxOf(if (pill) 54.dp else 50.dp, GlueckTheme.spacing.minTouchTarget)
    Button(onClick, modifier.heightIn(min = height),
        enabled = enabled, shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = ink,
            disabledContainerColor = JournalColors.muted, disabledContentColor = JournalColors.secondary),
    ) {
        if (leading != null) {
            Icon(leading, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        JournalText(label, 14, FontWeight.SemiBold, LocalContentColor.current, line = 20)
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Icon(trailing, null, Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun JournalTag(label: String, color: Color = JournalColors.muted, ink: Color = JournalColors.secondary) {
    Surface(shape = CircleShape, color = color) {
        JournalText(label, 12, FontWeight.Medium, ink, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), line = 16)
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
    labelGap: Int = 4,
    hintGap: Int = 4,
) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier) {
        JournalText(label, 14, FontWeight.SemiBold, line = 20)
        Spacer(Modifier.height(labelGap.dp))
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
                            if (value.isEmpty() && placeholder != null) JournalText(placeholder, 16, color = JournalColors.secondary, line = 22)
                            inner()
                        }
                        suffix?.let { JournalText(it, 13, color = JournalColors.secondary) }
                    }
                }
            },
        )
        hint?.let {
            Spacer(Modifier.height(hintGap.dp))
            JournalText(it, 13, color = if (isError) JournalColors.danger else JournalColors.secondary, line = 18)
        }
    }
}

@Composable
internal fun JournalSelect(label: String, value: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, pill: Boolean = false, showArrow: Boolean = true,
    labelGap: Int = 4) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(labelGap.dp)) {
        if (label.isNotEmpty()) JournalText(label, 14, FontWeight.SemiBold, line = 20)
        Surface(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled,
            shape = if (pill) CircleShape else RoundedCornerShape(12.dp), color = JournalColors.card, border = BorderStroke(1.dp, JournalColors.line)) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                JournalText(value, 15, modifier = Modifier.weight(1f), line = 22)
                if (showArrow) Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(16.dp), tint = JournalColors.secondary)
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
