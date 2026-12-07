package com.glueck.app.core.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme

@Composable
fun <T> UiStateHost(
    state: UiState<T>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val spacing = GlueckTheme.spacing
    val reducedMotion = rememberPrefersReducedMotion()

    AnimatedContent(
        targetState = state,
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                fadeIn(tween(GlueckMotionTokens.StandardMs)) togetherWith
                    fadeOut(tween(GlueckMotionTokens.QuickMs))
            }
        },
        label = "uiStateTransition",
        modifier = modifier,
    ) { currentState ->
        when (currentState) {
            UiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(spacing.xxl),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = stringResource(R.string.state_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            UiState.Empty -> {
                GlueckCard(
                    modifier = Modifier.padding(spacing.lg),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        Text(
                            text = stringResource(R.string.state_empty_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.state_empty_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            is UiState.Error -> {
                val errorText = when {
                    currentState.messageResId != null -> stringResource(currentState.messageResId)
                    !currentState.fallbackMessage.isNullOrBlank() -> currentState.fallbackMessage
                    else -> stringResource(R.string.state_error_generic)
                }
                GlueckCard(
                    modifier = Modifier.padding(spacing.lg),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Spacer(modifier = Modifier.height(spacing.xs))
                        GlueckButton(
                            text = stringResource(R.string.action_retry),
                            onClick = onRetry,
                        )
                    }
                }
            }

            is UiState.Success -> content(currentState.data)
        }
    }
}
