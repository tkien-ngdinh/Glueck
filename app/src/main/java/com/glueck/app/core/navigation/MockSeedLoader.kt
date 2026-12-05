package com.glueck.app.core.navigation

import android.content.res.AssetManager
import java.io.File

/**
 * Loads and cross-validates the shared Week 1-2 mock JSON seed files from `assets/mock/`.
 */
object MockSeedLoader {

    const val ASSET_DIRECTORY = "mock"

    val requiredFiles: List<String> = listOf(
        "family_profiles.json",
        "medications_sample.json",
        "who_maternal_child.json",
        "care_shifts_sample.json",
        "chat_channels_sample.json",
    )

    data class SeedBundle(
        val familyProfiles: Map<String, Any?>,
        val medicationsSample: Map<String, Any?>,
        val whoMaternalChild: Map<String, Any?>,
        val careShiftsSample: Map<String, Any?>,
        val chatChannelsSample: Map<String, Any?>,
    )

    fun loadFromAssets(assetManager: AssetManager): SeedBundle =
        loadWithReader { fileName ->
            assetManager.open("$ASSET_DIRECTORY/$fileName").bufferedReader(Charsets.UTF_8).use {
                it.readText()
            }
        }

    fun loadFromDirectory(mockDirectory: File): SeedBundle =
        loadWithReader { fileName ->
            val file = File(mockDirectory, fileName)
            require(file.exists()) { "Missing mock seed file: ${file.absolutePath}" }
            file.readText(Charsets.UTF_8)
        }

    fun loadWithReader(readText: (String) -> String): SeedBundle =
        SeedBundle(
            familyProfiles = MockJsonParser.parseObject(readText("family_profiles.json")),
            medicationsSample = MockJsonParser.parseObject(readText("medications_sample.json")),
            whoMaternalChild = MockJsonParser.parseObject(readText("who_maternal_child.json")),
            careShiftsSample = MockJsonParser.parseObject(readText("care_shifts_sample.json")),
            chatChannelsSample = MockJsonParser.parseObject(readText("chat_channels_sample.json")),
        )
}
