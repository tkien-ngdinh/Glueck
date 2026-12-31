package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.CabinetStockQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Uses the production graph for on-device emulator acceptance. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface Issue74EntryPoint {
    fun auth(): AuthRepository
    fun firestore(): FirebaseFirestore
    fun store(): FirestoreG2Store
    fun pendingWrites(): G2PendingWrites
    fun repository(): G2Repository
    fun access(): G2Access
    fun documents(): DocumentRepository
    fun medication(): MedicationSummaryProvider
    fun stock(): CabinetStockQuery
    fun dav(): DavCatalogRepository
    fun ocr(): MedicationOcr
    fun cameraFiles(): C03CameraFiles
    fun evidence(): G2Evidence
    fun renderer(): CertificateRenderer
    fun viewer(): EvidenceViewer
    fun timeline(): G2Timeline
    fun receiptCopies(): G2ReceiptCopies
    fun timelineAdapter(): com.glueck.app.core.contracts.TimelineAdapter
    fun reminders(): G2SavedReminders
    fun scheduler(): AndroidLocalReminderScheduler
    fun reminderSessions(): G2ReminderSessions
}
