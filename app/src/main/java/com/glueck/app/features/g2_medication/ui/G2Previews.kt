package com.glueck.app.features.g2_medication.ui

import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.features.g2_medication.data.DEMO_HOUSEHOLD_ID
import com.glueck.app.features.g2_medication.data.DEMO_PROFILE_ID
import com.glueck.app.features.g2_medication.data.DavCatalogSample
import com.glueck.app.features.g2_medication.data.DayIntake
import com.glueck.app.features.g2_medication.data.demoChangeSet
import com.glueck.app.features.g2_medication.data.demoMedicationFixtures
import com.glueck.app.features.g2_medication.data.demoVaccinations

@Preview(name = "VI · Light", locale = "vi", widthDp = 393, heightDp = 900, showBackground = true)
@Preview(name = "VI · Dark", locale = "vi", widthDp = 375, heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "EN · Light", locale = "en", widthDp = 393, heightDp = 900, showBackground = true)
@Preview(name = "EN · Dark", locale = "en", widthDp = 375, heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
private annotation class G2Preview

class G2EasyModePreviewProvider : PreviewParameterProvider<Boolean> {
    override val values = sequenceOf(false, true)
}

private const val PREVIEW_TIME = 1_797_000_000_000L

@G2Preview
@Composable
private fun S03Preview(@PreviewParameter(G2EasyModePreviewProvider::class) easyMode: Boolean) =
    G2PreviewPage(R.string.screen_s03_title, easyMode) {
        MedicationImportContent(
            ImportForm(query = "Demo A", selected = DavCatalogSample.entries.first()),
            ImportActions(),
        )
    }

@G2Preview
@Composable
private fun S04Preview(@PreviewParameter(G2EasyModePreviewProvider::class) easyMode: Boolean) =
    G2PreviewPage(R.string.screen_s04_title, easyMode) {
        val profile = demoMedicationFixtures(PREVIEW_TIME).profiles.getValue(DEMO_PROFILE_ID)
        val occurrence = profile.occurrences.first().toContract(profile.activeMedications.first())
        val row = DayIntake(occurrence)
        IntakePage(row, DaySchedule(listOf(row), true), G2ActionState(), null, IntakeCallbacks({}, {}, { _, _ -> }, { _, _, _ -> })) {}
    }

@G2Preview
@Composable
private fun S05Preview(@PreviewParameter(G2EasyModePreviewProvider::class) easyMode: Boolean) =
    G2PreviewPage(R.string.screen_s05_title, easyMode) {
        HouseholdInventoryContent(demoMedicationFixtures(PREVIEW_TIME).lots.getValue(DEMO_HOUSEHOLD_ID), PREVIEW_TIME)
    }

@G2Preview
@Composable
private fun S17Preview(@PreviewParameter(G2EasyModePreviewProvider::class) easyMode: Boolean) =
    G2PreviewPage(R.string.screen_s17_title, easyMode) { PrescriptionTransitionContent(demoChangeSet()) }

@G2Preview
@Composable
private fun S21Preview(@PreviewParameter(G2EasyModePreviewProvider::class) easyMode: Boolean) =
    G2PreviewPage(R.string.screen_s21_title, easyMode) {
        VaccinationFigmaContent(VaccinationScreenData(demoVaccinations(PREVIEW_TIME)), G2ActionState(), 0, {}, "", { _, _ -> }, {}, { _, _ -> })
    }

@Composable
private fun G2PreviewPage(title: Int, easyMode: Boolean, content: @Composable () -> Unit) {
    GlueckTheme(easyMode = easyMode) {
        Surface { G2Page(title, onBack = {}) { content() } }
    }
}
