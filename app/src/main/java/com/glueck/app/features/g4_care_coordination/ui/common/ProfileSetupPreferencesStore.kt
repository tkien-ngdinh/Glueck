package com.glueck.app.features.g4_care_coordination.ui.common

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Snapshot of persisted onboarding profile-setup preferences for `APP-PROFILE`.
 *
 * @property displayName Chosen profile display name.
 * @property selectedRelation Relationship of the care profile to the account owner.
 * @property careRemindersEnabled Whether care schedule reminders are enabled locally.
 * @property completedSetup True after the user confirms via the Continue CTA.
 */
data class SavedProfileSetup(
    val displayName: String = DEFAULT_DISPLAY_NAME,
    val selectedRelation: ProfileSetupRelation = ProfileSetupRelation.SELF,
    val careRemindersEnabled: Boolean = true,
    val completedSetup: Boolean = false,
) {
    companion object {
        const val DEFAULT_DISPLAY_NAME = "Nguyễn Minh Anh"
    }
}

/**
 * Storage abstraction enabling pure JVM unit tests alongside Android SharedPreferences persistence.
 */
interface ProfileSetupStorage {
    /** Loads the last saved [SavedProfileSetup], falling back to defaults when unset. */
    fun read(): SavedProfileSetup

    /** Persists [setup] durably so values survive navigation and process restarts. */
    fun write(setup: SavedProfileSetup)
}

/**
 * In-memory [ProfileSetupStorage] implementation used in pure JVM unit tests.
 */
class InMemoryProfileSetupStorage(
    initial: SavedProfileSetup = SavedProfileSetup(),
) : ProfileSetupStorage {
    private var current: SavedProfileSetup = initial

    override fun read(): SavedProfileSetup = current

    override fun write(setup: SavedProfileSetup) {
        current = setup
    }
}

private class SharedPrefsProfileSetupStorage(context: Context) : ProfileSetupStorage {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun read(): SavedProfileSetup {
        val name = prefs.getString(KEY_DISPLAY_NAME, SavedProfileSetup.DEFAULT_DISPLAY_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: SavedProfileSetup.DEFAULT_DISPLAY_NAME
        val rawRelation = prefs.getString(KEY_RELATION, ProfileSetupRelation.SELF.name)
        val relation = ProfileSetupRelation.entries.firstOrNull { it.name == rawRelation }
            ?: ProfileSetupRelation.SELF
        val reminders = prefs.getBoolean(KEY_CARE_REMINDERS, true)
        val completed = prefs.getBoolean(KEY_COMPLETED, false)
        return SavedProfileSetup(
            displayName = name,
            selectedRelation = relation,
            careRemindersEnabled = reminders,
            completedSetup = completed,
        )
    }

    override fun write(setup: SavedProfileSetup) {
        prefs.edit()
            .putString(KEY_DISPLAY_NAME, setup.displayName)
            .putString(KEY_RELATION, setup.selectedRelation.name)
            .putBoolean(KEY_CARE_REMINDERS, setup.careRemindersEnabled)
            .putBoolean(KEY_COMPLETED, setup.completedSetup)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "glueck_profile_setup"
        const val KEY_DISPLAY_NAME = "display_name"
        const val KEY_RELATION = "relation"
        const val KEY_CARE_REMINDERS = "care_reminders_enabled"
        const val KEY_COMPLETED = "completed_setup"
    }
}

/**
 * Singleton store preserving `APP-PROFILE` setup choices (display name, relationship, reminder toggle)
 * across navigation and app restarts until linked with C01 cloud profile sync.
 */
@Singleton
class ProfileSetupPreferencesStore internal constructor(
    private val storage: ProfileSetupStorage,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(SharedPrefsProfileSetupStorage(context))

    /** Reads the currently persisted profile setup snapshot. */
    fun load(): SavedProfileSetup = storage.read()

    /** Persists the given [setup] snapshot. */
    fun save(setup: SavedProfileSetup) = storage.write(setup)
}
