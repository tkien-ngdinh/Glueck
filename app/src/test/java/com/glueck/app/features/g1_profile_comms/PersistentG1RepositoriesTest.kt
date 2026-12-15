package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.features.g1_profile_comms.data.AesGcmCipher
import com.glueck.app.features.g1_profile_comms.data.EncryptedPrivateSpaceRepository
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_DOCUMENT_ID
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_PROFILE_ID
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_VISIT_NOTE_ID
import com.glueck.app.features.g1_profile_comms.data.FileOfflinePackRepository
import com.glueck.app.features.g1_profile_comms.data.PackResumeDecision
import com.glueck.app.features.g1_profile_comms.data.decidePackResume
import com.glueck.app.features.g1_profile_comms.model.Mood
import com.glueck.app.features.g1_profile_comms.model.PackItemStatus
import com.glueck.app.features.g1_profile_comms.model.PackStatus
import com.glueck.app.features.g1_profile_comms.ui.G1ViewModelFixture
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** C16 and C19 as used in EMULATOR/FIREBASE: files on disk, new instances stand in for a restart. */
class PersistentG1RepositoriesTest : G1ViewModelFixture() {
    private val root = File.createTempFile("g1-persist", "test").let { it.delete(); it.mkdirs(); it }
    private val cipher = AesGcmCipher()

    @After
    fun cleanRoot() {
        root.deleteRecursively()
    }

    private fun notes() = EncryptedPrivateSpaceRepository(auth, cleanup, cipher, File(root, "c16"))

    private var now = 1_800_000_000_000L

    private fun packRepo(sources: DocumentRepository = store) =
        FileOfflinePackRepository(auth, access, sources, cipher, cleanup, File(root, "c19"), dispatcher) { now }

    /** The part of [documentId] as the pack shows it, for opening by exact identity. */
    private suspend fun FileOfflinePackRepository.itemOf(documentId: String) =
        (observePack(DEMO_PROFILE_ID).first()?.items.orEmpty() + observeReplacement(DEMO_PROFILE_ID).first()?.items.orEmpty())
            .first { it.documentId == documentId }

    private suspend fun FileOfflinePackRepository.open(documentId: String) = openItem(DEMO_PROFILE_ID, itemOf(documentId))

    // region C16

    @Test
    fun notesSurviveARestartAndAreNotStoredAsPlainText() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        notes().save("n1", "secret feeling", Mood.LOW).getOrThrow()

        val reopened = notes()
        assertEquals("secret feeling", reopened.notes().getOrThrow().single().text)
        val raw = File(root, "c16").walkTopDown().filter { it.isFile }.joinToString { String(it.readBytes(), Charsets.ISO_8859_1) }
        assertFalse(raw.contains("secret feeling"))
    }

    @Test
    fun anotherAccountCannotSeeTheNotes() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        notes().save("n1", "mine", Mood.GOOD).getOrThrow()
        signIn(CareRole.FAMILY_CAREGIVER)
        assertTrue(notes().notes().getOrThrow().isEmpty())
        signIn(CareRole.OWNER)
        assertEquals(1, notes().notes().getOrThrow().size)
    }

    @Test
    fun deleteAllKeepsTheConsentAndRefusesWhenSignedOut() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val repo = notes()
        repo.save("n1", "x", Mood.OKAY).getOrThrow()
        repo.setAiConsent(true).getOrThrow()
        repo.deleteAll().getOrThrow()
        assertTrue(repo.notes().getOrThrow().isEmpty())
        assertTrue(repo.aiConsent().getOrThrow())
        auth.signOut()
        assertTrue(repo.save("n2", "y", Mood.OKAY).exceptionOrNull() is ContractError.Unauthenticated)
    }

    @Test
    fun noWritesWhileTheSessionIsChanging() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val repo = notes()
        cleanup.duringTransition {
            assertTrue(repo.save("n1", "x", Mood.OKAY).exceptionOrNull() is ContractError.Forbidden)
        }
        assertTrue(repo.notes().getOrThrow().isEmpty())
    }

    // endregion
    // region C19

    private suspend fun prepare(repo: FileOfflinePackRepository) {
        repo.create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID, DEMO_VISIT_NOTE_ID)).getOrThrow()
    }

    @Test
    fun aVerifiedPackOpensAfterARestartWithoutTheNetwork() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        prepare(packRepo())

        val offline = object : DocumentRepository by store {
            override suspend fun documents(query: DocumentQuery): Result<List<MedicalDocument>> =
                Result.failure(ContractError.Network("offline"))
            override suspend fun openContent(documentId: String, revision: Long?) =
                Result.failure<InputStream>(ContractError.Network("offline"))
        }
        val restarted = packRepo(offline)
        val pack = restarted.observePack(DEMO_PROFILE_ID).first()!!
        assertEquals(PackStatus.READY, pack.status)
        assertEquals("Glueck demo prescription", String(restarted.open(DEMO_DOCUMENT_ID).getOrThrow()))
    }

    @Test
    fun anInterruptedDownloadResumesOnlyTheMissingParts() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        var failing = true
        val opened = mutableListOf<String>()
        val flaky = object : DocumentRepository by store {
            override suspend fun openContent(documentId: String, revision: Long?): Result<InputStream> {
                opened += documentId
                if (failing && documentId == DEMO_VISIT_NOTE_ID) throw IOException("connection lost")
                return store.openContent(documentId, revision)
            }
        }
        // A dropped connection fails the run with a retryable error (WorkManager retries) but keeps the checkpoint.
        val cut = packRepo(flaky).create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID, DEMO_VISIT_NOTE_ID))
        assertTrue((cut.exceptionOrNull() as? ContractError)?.retryable == true)

        val restarted = packRepo(flaky)
        val partial = restarted.observePack(DEMO_PROFILE_ID).first()!!
        assertEquals(PackStatus.INCOMPLETE, partial.status)
        assertEquals(1, partial.verifiedCount)

        failing = false
        opened.clear()
        restarted.resume(DEMO_PROFILE_ID).getOrThrow()
        assertEquals(listOf(DEMO_VISIT_NOTE_ID), opened)
        assertEquals(PackStatus.READY, restarted.observePack(DEMO_PROFILE_ID).first()!!.status)
    }

    @Test
    fun aPartWithAWrongChecksumIsNeverVerified() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val corrupt = object : DocumentRepository by store {
            override suspend fun openContent(documentId: String, revision: Long?) =
                Result.success<InputStream>(ByteArrayInputStream("tampered".toByteArray()))
        }
        val repo = packRepo(corrupt)
        prepare(repo)
        val pack = repo.observePack(DEMO_PROFILE_ID).first()!!
        assertEquals(PackStatus.INCOMPLETE, pack.status)
        assertTrue(pack.items.all { it.status == PackItemStatus.FAILED })
        assertTrue(repo.openItem(DEMO_PROFILE_ID, pack.items.first()).exceptionOrNull() is ContractError.NotFound)
    }

    @Test
    fun aNewerRevisionMarksTheStoredPackStaleAndBlocksResume() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        prepare(packRepo())
        store.replaceContent(
            DEMO_DOCUMENT_ID, 1, "text/plain", DocumentContentSource { ByteArrayInputStream("v2".toByteArray()) },
        ).getOrThrow()
        val restarted = packRepo()
        assertTrue(restarted.resume(DEMO_PROFILE_ID).exceptionOrNull() is ContractError.Conflict)
        assertEquals(PackStatus.STALE, restarted.observePack(DEMO_PROFILE_ID).first()!!.status)
    }

    @Test
    fun signOutWipesPacksFromDisk() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val repo = packRepo()
        prepare(repo)
        auth.signOut()
        assertFalse(File(root, "c19").exists())
        signIn(CareRole.OWNER)
        assertNull(repo.observePack(DEMO_PROFILE_ID).first())
    }

    @Test
    fun aFailedReplacementKeepsTheWorkingPackOpenable() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        packRepo().create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID)).getOrThrow()

        val offline = object : DocumentRepository by store {
            override suspend fun openContent(documentId: String, revision: Long?) =
                Result.failure<InputStream>(ContractError.Network("offline"))
        }
        val restarted = packRepo(offline)
        val failed = restarted.create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID, DEMO_VISIT_NOTE_ID)).exceptionOrNull()
        assertTrue(failed is ContractError.Network) // what WorkManager sees: retry, not success

        // S19 gets both: the pack in use (still READY, openable) and the unfinished replacement.
        assertEquals(PackStatus.READY, restarted.observePack(DEMO_PROFILE_ID).first()!!.status)
        assertEquals(PackStatus.INCOMPLETE, restarted.observeReplacement(DEMO_PROFILE_ID).first()!!.status)
        assertEquals(
            "Glueck demo prescription",
            String(packRepo(offline).let { it.open(DEMO_DOCUMENT_ID) }.getOrThrow()),
        )

        // Resuming online completes it and it becomes the working pack.
        val online = packRepo()
        online.resume(DEMO_PROFILE_ID).getOrThrow()
        val ready = online.observePack(DEMO_PROFILE_ID).first()!!
        assertEquals(PackStatus.READY, ready.status)
        assertEquals(2, ready.items.size)
        assertNull(online.observeReplacement(DEMO_PROFILE_ID).first())
        assertFalse(File(root, "c19").walkTopDown().any { it.name == "staging" })
    }

    @Test
    fun openingUsesTheExactRevisionTheUserChose() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val repo = packRepo()
        repo.create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID)).getOrThrow()
        val v1 = repo.itemOf(DEMO_DOCUMENT_ID)
        store.replaceContent(
            DEMO_DOCUMENT_ID, 1, "text/plain", DocumentContentSource { ByteArrayInputStream("v2".toByteArray()) },
        ).getOrThrow()

        now += 1000
        val restarted = packRepo()
        restarted.create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID)).getOrThrow()
        val v2 = restarted.itemOf(DEMO_DOCUMENT_ID)

        assertTrue(v1.revision != v2.revision)
        assertEquals("v2", String(restarted.openItem(DEMO_PROFILE_ID, v2).getOrThrow()))
        // The old version is gone after the switch: it is refused, not answered with the new bytes.
        assertTrue(restarted.openItem(DEMO_PROFILE_ID, v1).exceptionOrNull() is ContractError.NotFound)
    }

    @Test
    fun aFailedSwitchKeepsBothPacksUsable() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        packRepo().create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID)).getOrThrow()

        now += 1000
        // A directory where the pointer's temp file goes makes the final step of the switch fail.
        val packDir = File(root, "c19").walkTopDown().first { it.name == "current" }.parentFile
        File(packDir, "current.tmp").mkdirs()

        val repo = packRepo()
        repo.create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID, DEMO_VISIT_NOTE_ID)).getOrThrow()

        val restarted = packRepo()
        assertEquals(PackStatus.READY, restarted.observePack(DEMO_PROFILE_ID).first()!!.status)
        assertEquals(1, restarted.observePack(DEMO_PROFILE_ID).first()!!.items.size)
        assertEquals(PackStatus.READY, restarted.observeReplacement(DEMO_PROFILE_ID).first()!!.status)
        assertEquals("Glueck demo prescription", String(restarted.open(DEMO_DOCUMENT_ID).getOrThrow()))
    }

    @Test
    fun aProcessKilledInsideTheSwitchStillShowsTheVerifiedNewPack() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        packRepo().create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID)).getOrThrow()
        now += 1000
        val packDir = File(root, "c19").walkTopDown().first { it.name == "current" }.parentFile
        File(packDir, "current.tmp").mkdirs() // the switch fails and leaves a verified staging pack
        packRepo().create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID, DEMO_VISIT_NOTE_ID)).getOrThrow()
        File(packDir, "current.tmp").deleteRecursively()

        // What a kill right after the rename leaves: marker written, directory moved, pointer not yet.
        File(packDir, "switching").writeText("gen-killed")
        assertTrue(File(packDir, "staging").renameTo(File(packDir, "gen-killed")))

        val restarted = packRepo()
        val pack = restarted.observePack(DEMO_PROFILE_ID).first()!!
        assertEquals(PackStatus.READY, pack.status)
        assertEquals(2, pack.items.size)
        assertNull(restarted.observeReplacement(DEMO_PROFILE_ID).first())
        assertEquals("Glueck demo prescription", String(restarted.open(DEMO_DOCUMENT_ID).getOrThrow()))
        assertFalse(File(packDir, "switching").exists())
        assertEquals("gen-killed", File(packDir, "current").readText())
    }

    @Test
    fun theWorkingPackStaysOpenWhileARecoveredSwitchCannotBeWritten() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        packRepo().create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID)).getOrThrow()
        now += 1000
        val packDir = File(root, "c19").walkTopDown().first { it.name == "current" }.parentFile
        File(packDir, "current.tmp").mkdirs()
        packRepo().create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID, DEMO_VISIT_NOTE_ID)).getOrThrow()
        File(packDir, "switching").writeText("gen-killed")
        assertTrue(File(packDir, "staging").renameTo(File(packDir, "gen-killed")))

        // Restart while the pointer still cannot be written: the old pack opens, the marker stays.
        val stuck = packRepo()
        val old = stuck.observePack(DEMO_PROFILE_ID).first()!!
        assertEquals(1, old.items.size)
        assertEquals("Glueck demo prescription", String(stuck.open(DEMO_DOCUMENT_ID).getOrThrow()))
        assertTrue(File(packDir, "switching").exists())

        // Once writing works again the next start finishes the switch.
        File(packDir, "current.tmp").deleteRecursively()
        val fixed = packRepo()
        assertEquals(2, fixed.observePack(DEMO_PROFILE_ID).first()!!.items.size)
        assertFalse(File(packDir, "switching").exists())
    }

    @Test
    fun startingOrResumingAPackQueuesTheBackgroundJob() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val queued = mutableListOf<String>()
        val repo = FileOfflinePackRepository(
            auth, access, store, cipher, cleanup, File(root, "c19"), dispatcher, { queued += it }, { now },
        )
        repo.create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID)).getOrThrow()
        repo.resume(DEMO_PROFILE_ID).getOrThrow()
        assertEquals(listOf(DEMO_PROFILE_ID, DEMO_PROFILE_ID), queued)
    }

    @Test
    fun backgroundResumeRetriesTemporaryFailuresAndStopsOnTheRest() {
        assertEquals(PackResumeDecision.DONE, decidePackResume(Result.success(Unit), 0))
        // No error but the pack is still incomplete (a checksum failure): not a success.
        assertEquals(PackResumeDecision.GIVE_UP, decidePackResume(Result.success(Unit), 0, ready = false))
        assertEquals(PackResumeDecision.RETRY, decidePackResume(Result.failure(ContractError.Network()), 0))
        assertEquals(PackResumeDecision.RETRY, decidePackResume(Result.failure(ContractError.Unauthenticated()), 2))
        assertEquals(PackResumeDecision.GIVE_UP, decidePackResume(Result.failure(ContractError.Network()), 6))
        assertEquals(PackResumeDecision.GIVE_UP, decidePackResume(Result.failure(ContractError.Forbidden()), 0))
        assertEquals(PackResumeDecision.GIVE_UP, decidePackResume(Result.failure(ContractError.Conflict()), 0))
        assertEquals(PackResumeDecision.GIVE_UP, decidePackResume(Result.failure(ContractError.NotFound()), 0))
    }

    @Test
    fun aRepositoryThatWasNeverUsedStillWipesPacksOnSignOut() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        packRepo().create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID)).getOrThrow()
        packRepo() // a new process: created at start-up, no call made on it
        auth.signOut()
        assertFalse(File(root, "c19").exists())
    }

    @Test
    fun nothingIsStoredWhileTheSessionIsChanging() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val repo = packRepo()
        cleanup.duringTransition {
            assertTrue(repo.create(DEMO_PROFILE_ID, setOf(DEMO_DOCUMENT_ID)).exceptionOrNull() is ContractError.Forbidden)
        }
        assertFalse(File(root, "c19").exists())
    }

    @Test
    fun onlyTheOwnerMayPrepare() = runTest(dispatcher) {
        signIn(CareRole.FAMILY_CAREGIVER)
        assertTrue(packRepo().requireOwner(DEMO_PROFILE_ID).exceptionOrNull() is ContractError.Forbidden)
    }

    // endregion
}
