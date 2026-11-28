package com.glueck.app.features.g3_tracking_chat.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.glueck.app.R
import com.glueck.app.core.ui.ModulePlaceholderScreen

@Composable
fun G3TrackingChatPlaceholderScreen(modifier: Modifier = Modifier) {
    ModulePlaceholderScreen(
        titleRes = R.string.module_g3_title,
        descriptionRes = R.string.module_g3_desc,
        ownerRes = R.string.module_g3_owner,
        featuresRes = R.string.module_g3_features,
        packageName = "features/g3_tracking_chat",
        modifier = modifier,
    )
}
