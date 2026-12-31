package com.glueck.app.features.g5_experience_location.widget

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.glueck.app.core.navigation.ScreenId
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONException
import org.json.JSONObject

interface WidgetConfigStore {
    fun saveConfiguration(config: WidgetConfiguration)
    fun getConfiguration(appWidgetId: Int): WidgetConfiguration?
    fun getAllConfigurations(): List<WidgetConfiguration>
    fun saveSnapshot(snapshot: WidgetSnapshot)
    fun getSnapshot(appWidgetId: Int): WidgetSnapshot?
    fun deleteWidget(appWidgetId: Int)
    fun clearAllForAccount(accountId: String)
    fun clearAll()
}

/** Pure in-memory [WidgetConfigStore] for JVM unit tests and previews. */
class InMemoryWidgetConfigStore : WidgetConfigStore {
    private val configs = linkedMapOf<Int, WidgetConfiguration>()
    private val snapshots = linkedMapOf<Int, WidgetSnapshot>()

    override fun saveConfiguration(config: WidgetConfiguration) {
        configs[config.appWidgetId] = config
    }

    override fun getConfiguration(appWidgetId: Int): WidgetConfiguration? = configs[appWidgetId]

    override fun getAllConfigurations(): List<WidgetConfiguration> = configs.values.toList()

    override fun saveSnapshot(snapshot: WidgetSnapshot) {
        snapshots[snapshot.appWidgetId] = snapshot
    }

    override fun getSnapshot(appWidgetId: Int): WidgetSnapshot? = snapshots[appWidgetId]

    override fun deleteWidget(appWidgetId: Int) {
        configs.remove(appWidgetId)
        snapshots.remove(appWidgetId)
    }

    override fun clearAllForAccount(accountId: String) {
        val ids = configs.values.filter { it.accountId == accountId }.map { it.appWidgetId }
        ids.forEach { configs.remove(it) }
        val snapIds = snapshots.values.filter { it.accountId == accountId }.map { it.appWidgetId }
        snapIds.forEach { snapshots.remove(it) }
    }

    override fun clearAll() {
        configs.clear()
        snapshots.clear()
    }
}

@Singleton
class SharedPreferencesWidgetConfigStore @Inject constructor(
    @ApplicationContext context: Context,
) : WidgetConfigStore {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun saveConfiguration(config: WidgetConfiguration) {
        val json = JSONObject().apply {
            put("appWidgetId", config.appWidgetId)
            put("accountId", config.accountId)
            put("profileId", config.profileId)
            put("profileDisplayName", config.profileDisplayName)
            put("layoutStyle", config.layoutStyle.name)
            put("hideSensitiveDetails", config.hideSensitiveDetails)
            put("showEmergencyContactButton", config.showEmergencyContactButton)
            put("updatedAtEpochMillis", config.updatedAtEpochMillis)
        }
        prefs.edit { putString(configKey(config.appWidgetId), json.toString()) }
    }

    override fun getConfiguration(appWidgetId: Int): WidgetConfiguration? =
        prefs.getString(configKey(appWidgetId), null)?.let(::parseConfiguration)

    override fun getAllConfigurations(): List<WidgetConfiguration> =
        prefs.all.entries
            .filter { it.key.startsWith(CONFIG_PREFIX) }
            .mapNotNull { (it.value as? String)?.let(::parseConfiguration) }
            .sortedBy { it.appWidgetId }

    override fun saveSnapshot(snapshot: WidgetSnapshot) {
        val json = JSONObject().apply {
            put("appWidgetId", snapshot.appWidgetId)
            put("state", snapshot.state.name)
            put("accountId", snapshot.accountId ?: JSONObject.NULL)
            put("profileId", snapshot.profileId ?: JSONObject.NULL)
            put("profileLabel", snapshot.profileLabel)
            put("primaryHeadline", snapshot.primaryHeadline)
            put("nextTimeLabel", snapshot.nextTimeLabel ?: JSONObject.NULL)
            put("secondaryLine", snapshot.secondaryLine ?: JSONObject.NULL)
            put("targetScreen", snapshot.targetScreen.name)
            put("layoutStyle", snapshot.layoutStyle.name)
            put("showEmergencyContactButton", snapshot.showEmergencyContactButton)
            put("lastUpdatedEpochMillis", snapshot.lastUpdatedEpochMillis)
            put("isStale", snapshot.isStale)
        }
        prefs.edit { putString(snapshotKey(snapshot.appWidgetId), json.toString()) }
    }

    override fun getSnapshot(appWidgetId: Int): WidgetSnapshot? =
        prefs.getString(snapshotKey(appWidgetId), null)?.let(::parseSnapshot)

    override fun deleteWidget(appWidgetId: Int) {
        prefs.edit {
            remove(configKey(appWidgetId))
            remove(snapshotKey(appWidgetId))
        }
    }

    override fun clearAllForAccount(accountId: String) {
        prefs.edit {
            getAllConfigurations()
                .filter { it.accountId == accountId }
                .forEach { remove(configKey(it.appWidgetId)) }
            prefs.all.entries
                .filter { it.key.startsWith(SNAPSHOT_PREFIX) }
                .forEach { (key, value) ->
                    val snap = (value as? String)?.let(::parseSnapshot)
                    if (snap?.accountId == accountId) {
                        remove(key)
                    }
                }
        }
    }

    override fun clearAll() {
        prefs.edit { clear() }
    }

    private fun parseConfiguration(raw: String): WidgetConfiguration? = try {
        val json = JSONObject(raw)
        val styleName = json.optString("layoutStyle", WidgetLayoutStyle.WIDE.name)
        WidgetConfiguration(
            appWidgetId = json.getInt("appWidgetId"),
            accountId = json.optString("accountId"),
            profileId = json.optString("profileId"),
            profileDisplayName = json.optString("profileDisplayName"),
            layoutStyle = WidgetLayoutStyle.entries.firstOrNull { it.name == styleName }
                ?: WidgetLayoutStyle.WIDE,
            hideSensitiveDetails = json.optBoolean("hideSensitiveDetails", true),
            showEmergencyContactButton = json.optBoolean("showEmergencyContactButton", true),
            updatedAtEpochMillis = json.optLong("updatedAtEpochMillis", 0L),
        )
    } catch (_: JSONException) {
        null
    }

    private fun parseSnapshot(raw: String): WidgetSnapshot? = try {
        val json = JSONObject(raw)
        val stateName = json.optString("state", WidgetSnapshotState.NEEDS_CONFIG.name)
        val targetName = json.optString("targetScreen", ScreenId.S13.name)
        val styleName = json.optString("layoutStyle", WidgetLayoutStyle.WIDE.name)
        WidgetSnapshot(
            appWidgetId = json.getInt("appWidgetId"),
            state = WidgetSnapshotState.entries.firstOrNull { it.name == stateName }
                ?: WidgetSnapshotState.NEEDS_CONFIG,
            accountId = json.optString("accountId").takeUnless { json.isNull("accountId") || it.isBlank() },
            profileId = json.optString("profileId").takeUnless { json.isNull("profileId") || it.isBlank() },
            profileLabel = json.optString("profileLabel"),
            primaryHeadline = json.optString("primaryHeadline"),
            nextTimeLabel = json.optString("nextTimeLabel").takeUnless { json.isNull("nextTimeLabel") || it.isBlank() },
            secondaryLine = json.optString("secondaryLine").takeUnless { json.isNull("secondaryLine") || it.isBlank() },
            targetScreen = ScreenId.entries.firstOrNull { it.name == targetName } ?: ScreenId.S13,
            layoutStyle = WidgetLayoutStyle.entries.firstOrNull { it.name == styleName }
                ?: WidgetLayoutStyle.WIDE,
            showEmergencyContactButton = json.optBoolean("showEmergencyContactButton", true),
            lastUpdatedEpochMillis = json.optLong("lastUpdatedEpochMillis", 0L),
            isStale = json.optBoolean("isStale", false),
        )
    } catch (_: JSONException) {
        null
    }

    private fun configKey(appWidgetId: Int): String = "$CONFIG_PREFIX$appWidgetId"
    private fun snapshotKey(appWidgetId: Int): String = "$SNAPSHOT_PREFIX$appWidgetId"

    private companion object {
        const val PREFS_NAME = "glueck_glance_widgets"
        const val CONFIG_PREFIX = "cfg_"
        const val SNAPSHOT_PREFIX = "snap_"
    }
}
