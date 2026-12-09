package com.glueck.app.features.g3_tracking_chat.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.data.DataSourceMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class G3SessionViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val mode: DataSourceMode,
) : ViewModel() {
    val session = auth.currentSession
    val isDemo = mode == DataSourceMode.FAKE

    fun openDemo() {
        if (isDemo && !session.value.isSignedIn) {
            viewModelScope.launch { auth.signInDemo(CareRole.OWNER) }
        }
    }
}
