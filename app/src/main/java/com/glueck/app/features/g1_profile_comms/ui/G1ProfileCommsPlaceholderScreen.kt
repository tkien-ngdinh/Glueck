package com.glueck.app.features.g1_profile_comms.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.glueck.app.R
import com.glueck.app.core.ui.ModulePlaceholderScreen

@Composable
fun G1ProfileCommsPlaceholderScreen(modifier: Modifier = Modifier) {
    ModulePlaceholderScreen(
        titleRes = R.string.module_g1_title,
        descriptionRes = R.string.module_g1_desc,
        ownerRes = R.string.module_g1_owner,
        featuresRes = R.string.module_g1_features,
        packageName = "features/g1_profile_comms",
        modifier = modifier,
    )
}
