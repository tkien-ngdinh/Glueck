package com.glueck.app.features.g2_medication.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.glueck.app.R
import com.glueck.app.core.ui.ModulePlaceholderScreen

@Composable
fun G2MedicationPlaceholderScreen(modifier: Modifier = Modifier) {
    ModulePlaceholderScreen(
        titleRes = R.string.module_g2_title,
        descriptionRes = R.string.module_g2_desc,
        ownerRes = R.string.module_g2_owner,
        featuresRes = R.string.module_g2_features,
        packageName = "features/g2_medication",
        modifier = modifier,
    )
}
