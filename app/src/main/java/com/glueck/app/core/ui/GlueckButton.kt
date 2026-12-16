package com.glueck.app.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme

enum class GlueckButtonVariant {
    Primary,
    Secondary,
    Danger,
    Inverse,
}

/**
 * Shared Glueck button enforcing Token-by-Intent (Primary / Secondary / Danger / Inverse),
 * distinct Loading vs Disabled states, and accessible touch targets (48dp / 56dp in EasyMode).
 */
@Composable
fun GlueckButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: GlueckButtonVariant = GlueckButtonVariant.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: ImageVector? = null,
    shape: Shape = if (variant == GlueckButtonVariant.Inverse) {
        RoundedCornerShape(999.dp)
    } else {
        MaterialTheme.shapes.small
    },
) {
    val spacing = GlueckTheme.spacing
    val extendedColors = GlueckTheme.colors
    val loadingStateText = stringResource(R.string.state_loading)
    val interactionSource = remember { MutableInteractionSource() }

    val buttonModifier = modifier
        .heightIn(min = spacing.minTouchTarget)
        .glueckPressScale(
            interactionSource = interactionSource,
            enabled = enabled && !loading,
        )
        .semantics {
            role = Role.Button
            if (loading) {
                stateDescription = loadingStateText
            }
        }

    val contentPadding = PaddingValues(
        horizontal = spacing.lg,
        vertical = spacing.md,
    )

    if (variant == GlueckButtonVariant.Secondary) {
        val contentColor = if (enabled || loading) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = spacing.disabledAlpha)
        }
        OutlinedButton(
            onClick = { if (!loading) onClick() },
            enabled = enabled || loading,
            interactionSource = interactionSource,
            shape = shape,
            border = BorderStroke(
                width = 1.dp,
                color = if (enabled || loading) {
                    MaterialTheme.colorScheme.outline
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = contentColor,
            ),
            contentPadding = contentPadding,
            modifier = buttonModifier,
        ) {
            GlueckButtonContent(
                text = text,
                loading = loading,
                leadingIcon = leadingIcon,
                indicatorColor = MaterialTheme.colorScheme.primary,
            )
        }
        return
    }

    val containerColor = when (variant) {
        GlueckButtonVariant.Primary -> MaterialTheme.colorScheme.primary
        GlueckButtonVariant.Danger -> extendedColors.danger
        GlueckButtonVariant.Inverse -> extendedColors.inverseCta
        GlueckButtonVariant.Secondary -> MaterialTheme.colorScheme.surface
    }
    val contentColor = when (variant) {
        GlueckButtonVariant.Primary -> MaterialTheme.colorScheme.onPrimary
        GlueckButtonVariant.Danger -> extendedColors.onDanger
        GlueckButtonVariant.Inverse -> extendedColors.onInverseCta
        GlueckButtonVariant.Secondary -> MaterialTheme.colorScheme.primary
    }

    // Loading keeps full container strength instead of borrowing disabled dimming.
    Button(
        onClick = { if (!loading) onClick() },
        enabled = enabled || loading,
        interactionSource = interactionSource,
        shape = shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = spacing.disabledAlpha),
            disabledContentColor = contentColor.copy(alpha = spacing.disabledAlpha),
        ),
        contentPadding = contentPadding,
        modifier = buttonModifier,
    ) {
        GlueckButtonContent(
            text = text,
            loading = loading,
            leadingIcon = leadingIcon,
            indicatorColor = contentColor,
        )
    }
}

@Composable
private fun GlueckButtonContent(
    text: String,
    loading: Boolean,
    leadingIcon: ImageVector?,
    indicatorColor: androidx.compose.ui.graphics.Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = indicatorColor,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        } else if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
