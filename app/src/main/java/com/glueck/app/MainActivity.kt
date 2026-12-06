package com.glueck.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.glueck.app.core.data.EasyModeManager
import com.glueck.app.core.data.LanguageManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Single Activity entry point hosting Compose UI, locale sync, and EasyMode state.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var languageManager: LanguageManager

    @Inject
    lateinit var easyModeManager: EasyModeManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        languageManager.syncOnLaunch()
        easyModeManager.syncOnLaunch()
        setContent {
            GlueckApp(
                languageManager = languageManager,
                easyModeManager = easyModeManager,
            )
        }
    }
}
