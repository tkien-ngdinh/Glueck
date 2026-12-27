package com.glueck.app.features.g5_experience_location.ui.emergency

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.RenderedPdfReport
import com.glueck.app.core.contracts.ShortReportLine
import com.glueck.app.core.contracts.ShortReportPurpose
import com.glueck.app.core.contracts.ShortReportRenderer
import com.glueck.app.core.contracts.ShortReportRequest
import com.glueck.app.core.contracts.ShortReportSection
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.model.EmergencyCardRepository
import com.glueck.app.features.g5_experience_location.model.EmergencyCardSnapshot
import com.glueck.app.features.g5_experience_location.model.EmergencyCardUpdate
import com.glueck.app.features.g5_experience_location.model.EmergencyContact
import com.glueck.app.features.g5_experience_location.model.ShortEmergencyCard
import com.glueck.app.features.g5_experience_location.ui.common.g5ErrorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class EmergencyCardViewModel internal constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val repository: EmergencyCardRepository,
    private val shortReportRenderer: ShortReportRenderer,
    private val accessChecker: AccessChecker,
    private val pdfStrings: EmergencyCardPdfStrings,
    @Suppress("UNUSED_PARAMETER") marker: Unit,
) : ViewModel() {

    @Inject
    constructor(
        savedState: SavedStateHandle,
        auth: AuthRepository,
        repository: EmergencyCardRepository,
        shortReportRenderer: ShortReportRenderer,
        accessChecker: AccessChecker,
        pdfStrings: EmergencyCardPdfStrings,
    ) : this(
        savedState = savedState,
        auth = auth,
        repository = repository,
        shortReportRenderer = shortReportRenderer,
        accessChecker = accessChecker,
        pdfStrings = pdfStrings,
        marker = Unit,
    )

    internal constructor(
        savedState: SavedStateHandle,
        auth: AuthRepository,
        repository: EmergencyCardRepository,
        shortReportRenderer: ShortReportRenderer,
        accessChecker: AccessChecker,
    ) : this(
        savedState = savedState,
        auth = auth,
        repository = repository,
        shortReportRenderer = shortReportRenderer,
        accessChecker = accessChecker,
        pdfStrings = object : EmergencyCardPdfStrings {
            override fun copy() = EmergencyCardPdfStrings.forLocale()
        },
        marker = Unit,
    )

    private val requestedProfileId: String? = savedState["profileId"]
    private val reload = MutableStateFlow(0)
    private var lastSessionKey: Pair<String, String?>? = null

    private val _simulateStale = MutableStateFlow(false)
    val simulateStale: StateFlow<Boolean> = _simulateStale.asStateFlow()

    private val _state = MutableStateFlow<UiState<EmergencyCardSnapshot>>(UiState.Loading)
    val state: StateFlow<UiState<EmergencyCardSnapshot>> = _state.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    private val _allergiesShared = MutableStateFlow(true)
    val allergiesShared: StateFlow<Boolean> = _allergiesShared.asStateFlow()

    private val _medsShared = MutableStateFlow(true)
    val medsShared: StateFlow<Boolean> = _medsShared.asStateFlow()

    private val _minimalShare = MutableStateFlow(false)
    val minimalShare: StateFlow<Boolean> = _minimalShare.asStateFlow()

    private val _showSourceDialog = MutableStateFlow(false)
    val showSourceDialog: StateFlow<Boolean> = _showSourceDialog.asStateFlow()

    private val _showEditDialog = MutableStateFlow(false)
    val showEditDialog: StateFlow<Boolean> = _showEditDialog.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _shortCardPreview = MutableStateFlow<ShortEmergencyCard?>(null)
    val shortCardPreview: StateFlow<ShortEmergencyCard?> = _shortCardPreview.asStateFlow()

    private val _renderedPdf = MutableStateFlow<RenderedPdfReport?>(null)
    val renderedPdf: StateFlow<RenderedPdfReport?> = _renderedPdf.asStateFlow()

    private val _isExportingPdf = MutableStateFlow(false)
    val isExportingPdf: StateFlow<Boolean> = _isExportingPdf.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                auth.currentSession.map { Triple(it.isSignedIn, it.uid, it.activeProfileId) }.distinctUntilChanged(),
                _simulateStale,
                reload,
            ) { session, stale, _ -> session to stale }.collectLatest { (session, stale) ->
                val (signedIn, uid, activeProfile) = session
                val resolvedTarget = if (signedIn && uid.isNotBlank()) resolveProfileId(activeProfile) else null
                val nextKey = if (signedIn && uid.isNotBlank()) uid to resolvedTarget else null
                if (nextKey != lastSessionKey) {
                    lastSessionKey = nextKey
                    _shortCardPreview.value = null
                    _renderedPdf.value = null
                    _showSourceDialog.value = false
                    _showEditDialog.value = false
                    _message.value = null
                    _state.value = if (signedIn && uid.isNotBlank()) {
                        UiState.Loading
                    } else {
                        UiState.Error(R.string.g5_error_signed_out)
                    }
                }
                if (!signedIn || uid.isBlank()) {
                    _shortCardPreview.value = null
                    _renderedPdf.value = null
                    _showSourceDialog.value = false
                    _showEditDialog.value = false
                    _state.value = UiState.Error(R.string.g5_error_signed_out)
                    return@collectLatest
                }
                load(uid, activeProfile, stale)
            }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun toggleSimulateStale() {
        _simulateStale.update { !it }
    }

    fun triggerEmergencyCall115() {
        _message.value = R.string.g5_s12_call_115_triggered
    }

    fun setAllergiesShared(enabled: Boolean) {
        _allergiesShared.value = enabled
    }

    fun setMedsShared(enabled: Boolean) {
        _medsShared.value = enabled
    }

    fun setMinimalShare(enabled: Boolean) {
        _minimalShare.value = enabled
    }

    fun setLockScreenShareEnabled(enabled: Boolean) {
        if (_isSaving.value) return
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            _message.value = R.string.g5_error_signed_out
            return
        }
        val profileId = resolveProfileId(session.activeProfileId)
        _isSaving.value = true
        viewModelScope.launch {
            try {
                repository.setLockScreenShareEnabled(session.uid, profileId, enabled)
                    .onSuccess { updated ->
                        _state.value = UiState.Success(updated)
                    }
                    .onFailure { _message.value = g5ErrorMessageRes(it) }
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun openEditDialog() {
        _showEditDialog.value = true
    }

    fun closeEditDialog() {
        _showEditDialog.value = false
    }

    fun saveCardEdits(
        displayName: String,
        bloodType: String,
        allergiesText: String,
        conditionsText: String,
        contactName: String,
        contactPhone: String,
    ) {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            _message.value = R.string.g5_error_signed_out
            return
        }
        val current = (_state.value as? UiState.Success)?.data
        val profileId = resolveProfileId(session.activeProfileId)
        val allergies = allergiesText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val conditions = conditionsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val contacts = buildList {
            if (contactName.isNotBlank() || contactPhone.isNotBlank()) {
                add(
                    EmergencyContact(
                        name = contactName.trim(),
                        relation = current?.contacts?.firstOrNull()?.relation.orEmpty(),
                        phone = contactPhone.trim(),
                    ),
                )
            }
            current?.contacts?.drop(1)?.let { addAll(it) }
        }

        _isSaving.value = true
        viewModelScope.launch {
            repository.saveEmergencyCard(
                actorId = session.uid,
                update = EmergencyCardUpdate(
                    profileId = profileId,
                    displayName = displayName.trim().ifEmpty { current?.displayName.orEmpty() },
                    bloodType = bloodType.trim(),
                    allergies = allergies,
                    conditions = conditions,
                    contacts = contacts,
                    lockScreenShareEnabled = current?.lockScreenShareEnabled ?: false,
                ),
            ).onSuccess { updated ->
                _state.value = UiState.Success(updated)
                _showEditDialog.value = false
                _message.value = R.string.g5_s12_save_success
            }.onFailure { err ->
                _message.value = g5ErrorMessageRes(err)
            }
            _isSaving.value = false
        }
    }

    fun openSource() {
        _showSourceDialog.value = true
    }

    fun closeSource() {
        _showSourceDialog.value = false
    }

    /**
     * Generates a compact emergency card PDF (C12) via shared [ShortReportRenderer]
     * using strictly scoped sections and opens the preview/share sheet.
     */
    fun exportAndOpenShortCard() {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            _message.value = R.string.g5_error_signed_out
            return
        }
        val snapshot = (_state.value as? UiState.Success)?.data ?: return
        if (_isExportingPdf.value) return
        val minimal = _minimalShare.value
        val includeAllergies = _allergiesShared.value
        val includeMeds = _medsShared.value
        val displayName = snapshot.displayName.ifBlank { session.displayName.ifBlank { snapshot.profileId } }
        val now = System.currentTimeMillis()

        _isExportingPdf.value = true
        viewModelScope.launch {
            try {
                // Keep T01 activeProfileId aligned so G3ShortReportRenderer authorizes the profile.
                if (session.activeProfileId != snapshot.profileId) {
                    val synced = auth.setActiveProfileFor(session.uid, snapshot.profileId)
                    if (synced.isFailure) {
                        _message.value = g5ErrorMessageRes(synced.exceptionOrNull() ?: IllegalStateException())
                        return@launch
                    }
                }

                val canReadCore = accessChecker.checkAccess(
                    actorId = session.uid,
                    profileId = snapshot.profileId,
                    scope = CareScope.PROFILE_CORE,
                    action = CareAction.READ,
                ).isSuccess
                val canReadMeds = includeMeds && accessChecker.checkAccess(
                    actorId = session.uid,
                    profileId = snapshot.profileId,
                    scope = CareScope.MEDICATION,
                    action = CareAction.READ,
                ).isSuccess
                val canReadTracking = !minimal && !snapshot.latestVitalsSummary.isNullOrBlank() &&
                    accessChecker.checkAccess(
                        actorId = session.uid,
                        profileId = snapshot.profileId,
                        scope = CareScope.HEALTH_TRACKING,
                        action = CareAction.READ,
                    ).isSuccess

                val copy = pdfStrings.copy()
                val lines = buildList {
                    add("${copy.fullNameLabel}: $displayName")
                    if (snapshot.bloodType.isNotBlank()) {
                        add("${copy.bloodTypeLabel}: ${snapshot.bloodType}")
                    }
                    if (canReadCore && includeAllergies && snapshot.allergies.isNotEmpty()) {
                        add("${copy.allergyLabel}: ${snapshot.allergies.joinToString(", ")}")
                    }
                    if (canReadCore && !minimal && snapshot.conditions.isNotEmpty()) {
                        add("${copy.conditionLabel}: ${snapshot.conditions.joinToString(", ")}")
                    }
                    if (canReadMeds && snapshot.activeMedications.isNotEmpty()) {
                        add("${copy.medicationLabel}: ${snapshot.activeMedications.joinToString("; ")}")
                    }
                    if (canReadTracking && !snapshot.latestVitalsSummary.isNullOrBlank()) {
                        add("${copy.vitalLabel}: ${snapshot.latestVitalsSummary}")
                    }
                    snapshot.contacts.firstOrNull()?.let { contact ->
                        add("${copy.contactLabel}: ${contact.name} (${contact.phone})")
                    }
                }

                val sections = buildList {
                    if (canReadCore) {
                        val coreLines = buildList {
                            add(ShortReportLine(copy.fullNameLabel, displayName, sourceScope = CareScope.PROFILE_CORE))
                            if (snapshot.bloodType.isNotBlank()) {
                                add(ShortReportLine(copy.bloodTypeLabel, snapshot.bloodType, sourceScope = CareScope.PROFILE_CORE))
                            }
                            if (includeAllergies) {
                                snapshot.allergies.forEach { allergy ->
                                    add(ShortReportLine(copy.allergyLabel, allergy, sourceScope = CareScope.PROFILE_CORE))
                                }
                            }
                            if (!minimal) {
                                snapshot.conditions.forEach { condition ->
                                    add(ShortReportLine(copy.conditionLabel, condition, sourceScope = CareScope.PROFILE_CORE))
                                }
                            }
                        }
                        add(
                            ShortReportSection(
                                heading = copy.sectionCoreHeading,
                                scope = CareScope.PROFILE_CORE,
                                lines = coreLines,
                                emptyPlaceholder = copy.emptyAllergyPlaceholder,
                            ),
                        )
                    }
                    if (canReadMeds) {
                        add(
                            ShortReportSection(
                                heading = copy.sectionMedsHeading,
                                scope = CareScope.MEDICATION,
                                lines = snapshot.activeMedications.map { med ->
                                    ShortReportLine(copy.medicationItemLabel, med, sourceScope = CareScope.MEDICATION)
                                },
                                emptyPlaceholder = copy.emptyMedsPlaceholder,
                            ),
                        )
                    }
                    if (canReadTracking && !snapshot.latestVitalsSummary.isNullOrBlank()) {
                        add(
                            ShortReportSection(
                                heading = copy.sectionVitalsHeading,
                                scope = CareScope.HEALTH_TRACKING,
                                lines = listOf(
                                    ShortReportLine(
                                        copy.vitalItemLabel,
                                        snapshot.latestVitalsSummary,
                                        sourceScope = CareScope.HEALTH_TRACKING,
                                    ),
                                ),
                            ),
                        )
                    }
                    val iceLines = buildList {
                        if (!canReadCore) {
                            add(ShortReportLine(copy.fullNameLabel, displayName, sourceScope = CareScope.EMERGENCY_CARD))
                            if (snapshot.bloodType.isNotBlank()) {
                                add(ShortReportLine(copy.bloodTypeLabel, snapshot.bloodType, sourceScope = CareScope.EMERGENCY_CARD))
                            }
                        }
                        snapshot.contacts.forEach { contact ->
                            add(
                                ShortReportLine(
                                    label = contact.relation.ifBlank { copy.contactFallbackRelation },
                                    value = "${contact.name} (${contact.phone})",
                                    sourceScope = CareScope.EMERGENCY_CARD,
                                ),
                            )
                        }
                    }
                    if (iceLines.isNotEmpty() || isEmpty()) {
                        add(
                            ShortReportSection(
                                heading = copy.sectionIceHeading,
                                scope = CareScope.EMERGENCY_CARD,
                                lines = iceLines,
                                emptyPlaceholder = copy.emptyIcePlaceholder,
                            ),
                        )
                    }
                }

                val request = ShortReportRequest(
                    profileId = snapshot.profileId,
                    purpose = ShortReportPurpose.EMERGENCY_CARD,
                    title = copy.reportTitle,
                    subtitle = if (minimal) {
                        copy.subtitleMinimal(displayName)
                    } else if (snapshot.bloodType.isNotBlank()) {
                        copy.subtitleWithBloodType(displayName, snapshot.bloodType)
                    } else {
                        displayName
                    },
                    generatedAtEpochMillis = now,
                    reviewedAtEpochMillis = snapshot.sourceUpdatedAtEpochMillis,
                    isStaleSource = snapshot.isStaleSource,
                    staleWarningText = if (snapshot.isStaleSource) {
                        copy.staleWarningText
                    } else {
                        null
                    },
                    sections = sections,
                    sourceRefs = listOf("ICE-reviewed:${snapshot.sourceUpdatedAtEpochMillis}"),
                )

                shortReportRenderer.renderCompactPdf(request)
                    .onSuccess { pdf ->
                        _renderedPdf.value = pdf
                        _shortCardPreview.value = ShortEmergencyCard(
                            profileId = snapshot.profileId,
                            title = displayName,
                            subtitle = if (minimal) copy.previewSubtitleMinimal else copy.previewSubtitleCompact,
                            summaryLines = lines,
                            isStaleSource = snapshot.isStaleSource,
                            sourceUpdatedAtEpochMillis = snapshot.sourceUpdatedAtEpochMillis,
                        )
                    }
                    .onFailure { err ->
                        _message.value = g5ErrorMessageRes(err)
                    }
            } finally {
                _isExportingPdf.value = false
            }
        }
    }

    fun reportSharePdfError() {
        _message.value = R.string.g5_s12_share_pdf_error
    }

    fun closeShortCardPreview() {
        _shortCardPreview.value = null
        _renderedPdf.value = null
    }

    private suspend fun load(uid: String, activeProfileId: String?, simulateStale: Boolean) {
        val profileId = resolveProfileId(activeProfileId)
        repository.loadEmergencyCard(uid, profileId, simulateStale)
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { _state.value = UiState.Error(g5ErrorMessageRes(it)) }
    }

    private fun resolveProfileId(activeProfileId: String?): String {
        val requested = requestedProfileId?.takeIf { it.isNotBlank() && it != "profile-grandpa-01" }
        return requested ?: activeProfileId ?: "profile-self-001"
    }
}
