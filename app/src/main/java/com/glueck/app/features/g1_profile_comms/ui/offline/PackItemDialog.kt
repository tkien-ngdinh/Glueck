package com.glueck.app.features.g1_profile_comms.ui.offline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.features.g1_profile_comms.ui.common.DocumentPreview
import com.glueck.app.features.g1_profile_comms.ui.common.demoText

/** Shows a verified pack part from its bytes: text, image or PDF pages. Works with the network off. */
@Composable
fun PackItemDialog(view: OfflineItemView, lines: List<String>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(demoText(view.item.documentId, view.item.title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
            ) {
                if (view.text != null) {
                    Text(demoText(view.item.documentId, view.text), style = MaterialTheme.typography.bodyMedium)
                } else {
                    DocumentPreview(view.item.mimeType, view.bytes, view.item.title)
                }
                lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { GlueckButton(text = stringResource(R.string.action_close), onClick = onDismiss) },
    )
}
