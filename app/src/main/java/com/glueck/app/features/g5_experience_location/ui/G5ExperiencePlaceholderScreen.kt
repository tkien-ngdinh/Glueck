package com.glueck.app.features.g5_experience_location.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.glueck.app.R
import com.glueck.app.core.ui.ModulePlaceholderScreen

@Composable
fun G5ExperiencePlaceholderScreen(modifier: Modifier = Modifier) {
    ModulePlaceholderScreen(
        titleRes = R.string.module_g5_title,
        descriptionRes = R.string.module_g5_desc,
        ownerRes = R.string.module_g5_owner,
        featuresRes = R.string.module_g5_features,
        packageName = "features/g5_experience_location",
        modifier = modifier,
    )
}
