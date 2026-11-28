package com.glueck.app.features.g4_care_coordination.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.glueck.app.R
import com.glueck.app.core.ui.ModulePlaceholderScreen

@Composable
fun G4CareCoordinationPlaceholderScreen(modifier: Modifier = Modifier) {
    ModulePlaceholderScreen(
        titleRes = R.string.module_g4_title,
        descriptionRes = R.string.module_g4_desc,
        ownerRes = R.string.module_g4_owner,
        featuresRes = R.string.module_g4_features,
        packageName = "features/g4_care_coordination",
        modifier = modifier,
    )
}
