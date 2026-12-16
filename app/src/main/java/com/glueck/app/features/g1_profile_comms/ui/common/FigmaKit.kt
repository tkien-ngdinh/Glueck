package com.glueck.app.features.g1_profile_comms.ui.common

import kotlin.math.roundToInt
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode

/*
 * Building blocks of the G1 and account frames on the Glueck Figma page. Positions there are measured
 * on a 412x915 frame; the helpers below keep those numbers and only grow for larger text.
 */

val isDarkTheme: Boolean
    @Composable get() = MaterialTheme.colorScheme.background.luminance() < 0.2f

/** Secondary copy and field labels: the frames use a lighter slate than the textSecondary token. */
val figmaLabel: Color
    @Composable get() = if (isDarkTheme) Color(0xFFB4B4BB) else Color(0xFF475467)

/**
 * Google Sans Flex at a frame size that the shared typography has no role for. The line box is the
 * one Figma draws at 100% (13 -> 16, 28 -> 35) and the tracking is the frame's own.
 */
@Composable
fun figmaText(size: Int, weight: FontWeight, tracking: Float = 0f): TextStyle =
    GlueckTextStyles.body13Regular.copy(
        fontSize = size.sp,
        lineHeight = (size * 1.26f).roundToInt().sp,
        fontWeight = weight,
        letterSpacing = tracking.sp,
    ).scaledForEasyMode()

/**
 * Full-screen page: [content] from the top, [footer] pinned to the bottom. Both scroll together when
 * the screen is too short, so no action can end up hidden.
 */
@Composable
fun FigmaPage(
    modifier: Modifier = Modifier,
    horizontal: Dp = 16.dp,
    top: Dp = 52.dp,
    bottom: Dp = 30.dp,
    footer: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val background = MaterialTheme.colorScheme.background
    val dark = isDarkTheme
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        BoxWithConstraints(
            modifier
                .fillMaxSize()
                .background(background)
                .then(if (dark) Modifier.darkPageGlows() else Modifier)
                .imePadding(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(
                        start = horizontal,
                        end = horizontal,
                        top = max(top, statusBar),
                        bottom = max(bottom, navigationBar + 6.dp),
                    )
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.fillMaxWidth(), content = content)
                Column(Modifier.fillMaxWidth(), content = footer)
            }
        }
    }
}

/** Vertical gap taken straight from the frame. */
@Composable
fun Gap(height: Int) = Spacer(Modifier.height(height.dp))

/** Round 48dp button on the surface colour. */
@Composable
fun RoundButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(icon),
                contentDescription = description,
                tint = GlueckTheme.colors.textSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun BackButton(onBack: () -> Unit) =
    RoundButton(R.drawable.ic_g1_back, stringResource(R.string.nav_back), onBack)

/**
 * Mesh square with the two rings of the S18, S19 and account headers. In Figma each ring shows 10dp
 * (a 10dp and a 20dp centred stroke), so the badge reaches 20dp past the square on every side.
 */
@Composable
fun RingBadge(
    @DrawableRes icon: Int,
    mesh: @Composable Modifier.() -> Modifier,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    iconSize: Dp = 42.dp,
    cornerRadius: Dp = 30.dp,
    outer: Color = if (isDarkTheme) Color(0xFF078A89).copy(alpha = 0.10f) else Color(0xFFF5F8FF),
    inner: Color = if (isDarkTheme) Color(0xFF007678).copy(alpha = 0.18f) else Color(0xFFEAF8F5),
) {
    // The rings reach past the square and must not push the neighbours.
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size)) {
        Box(
            Modifier
                .requiredSize(size + 40.dp)
                .background(outer, RoundedCornerShape(cornerRadius + 20.dp)),
        )
        Box(
            Modifier
                .requiredSize(size + 20.dp)
                .background(inner, RoundedCornerShape(cornerRadius + 10.dp)),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .then(Modifier.mesh()),
        ) {
            Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(iconSize))
        }
    }
}

/** Surface card without a stroke, 28dp corners. */
@Composable
fun FigmaCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(padding), content = content)
    }
}

/** Bordered card with the sparkle mark, used for the note under a list. */
@Composable
fun SparkleCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
    below: @Composable ColumnScope.() -> Unit = {},
    titleSize: Int = 13,
    titleTracking: Float = -0.45f,
    bodyColor: Color = GlueckTheme.colors.textSecondary,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (isDarkTheme) Color(0xFF007678).copy(alpha = 0.35f) else Color(0xFFE0E7FF)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(36.dp).clip(CircleShape).sparkleMesh(),
                ) {
                    Icon(painterResource(R.drawable.ic_sparkle), null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        title,
                        style = figmaText(titleSize, FontWeight.SemiBold, titleTracking),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(body, style = figmaText(13, FontWeight.Normal, -0.45f), color = bodyColor)
                }
                trailing()
            }
            below()
        }
    }
}

enum class PillStyle {
    /** Navy in light, teal in dark: the bottom action of a frame. */
    Cta,

    /** Navy in light, near white in dark: the action inside a card. */
    Inverse,
    Outline,
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: PillStyle = PillStyle.Cta,
    height: Dp = 52.dp,
    textSize: Int = 16,
    enabled: Boolean = true,
    loading: Boolean = false,
    @DrawableRes icon: Int? = null,
    iconTint: Color? = null,
    containerColor: Color? = null,
) {
    val extended = GlueckTheme.colors
    val enabledContainer = containerColor ?: when (style) {
        PillStyle.Cta -> extended.saveCtaSurface
        PillStyle.Inverse -> extended.inverseCta
        PillStyle.Outline -> MaterialTheme.colorScheme.surface
    }
    val enabledContent = when (style) {
        PillStyle.Cta -> extended.onSaveCta
        PillStyle.Inverse -> extended.onInverseCta
        PillStyle.Outline -> MaterialTheme.colorScheme.onSurface
    }
    val container = if (enabled) enabledContainer else extended.cardBorder
    val content = if (enabled) enabledContent else extended.textSecondary
    Surface(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = CircleShape,
        color = container,
        border = if (style == PillStyle.Outline) BorderStroke(1.dp, extended.cardBorder) else null,
        modifier = modifier.heightIn(min = height),
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(color = content, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            } else if (icon != null) {
                Icon(painterResource(icon), null, tint = iconTint ?: content, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(9.dp))
            }
            Text(
                text = text,
                style = figmaText(textSize, FontWeight.SemiBold, -0.35f),
                color = content,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Label above a 52dp pill input. */
@Composable
fun PillField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    placeholder: String = "",
    containerColor: Color = MaterialTheme.colorScheme.surface,
    labelEnd: @Composable () -> Unit = {},
) {
    Column(modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(label, style = figmaText(13, FontWeight.Medium, -0.5f), color = figmaLabel)
            labelEnd()
        }
        Gap(10)
        val style = figmaText(16, FontWeight.Normal).copy(color = MaterialTheme.colorScheme.onSurface)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = keyboardOptions,
            visualTransformation = visualTransformation,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            decorationBox = { field ->
                Surface(
                    shape = CircleShape,
                    color = containerColor,
                    border = BorderStroke(1.dp, GlueckTheme.colors.cardBorder),
                    modifier = Modifier.heightIn(min = 52.dp),
                ) {
                    Box(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(placeholder, style = style, color = GlueckTheme.colors.textMuted, maxLines = 1)
                        }
                        field()
                    }
                }
            },
        )
    }
}
