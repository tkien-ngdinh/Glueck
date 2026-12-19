package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineCursor
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineItem
import com.glueck.app.core.contracts.TimelinePage
import com.glueck.app.core.contracts.TimelineQuery
import com.glueck.app.core.contracts.TimelineWithdrawal
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.glueck.app.features.g4_care_coordination.data.GrantTargetType
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Profile and household timeline metadata. Rules enforce the same scope and engagement on reads and writes. */
class FirestoreTimelineAdapter @Inject constructor(
    private val auth: AuthRepository,
    private val access: AccessChecker,
    private val documents: DocumentRepository,
    private val clients: G4FirebaseClients,
) : TimelineAdapter {
    private val firestore get() = clients.firestore

    override suspend fun publish(event: TimelineEvent): Result<TimelineItem> = guarded { actor ->
        validateSource(event.targetId, event.scope, event.source, event.engagementId, event.sourceRevision)
        requireWrite(actor, event.targetId, event.scope, event.source.sourceType, event.engagementId)
        val ref = collection(event.targetId, namespace(event.scope)).document(itemId(event.source))
        firestore.runTransaction { transaction ->
            requireActor(actor)
            val snapshot = transaction.get(ref)
            val current = snapshot.toItem(event.targetId)
            if (current?.event == event) return@runTransaction current
            val revision = snapshot.getLong("sourceRevision")
            if (revision != null && event.sourceRevision <= revision) throw ContractError.Conflict(revision)
            val createdBy = snapshot.getString("createdByAccountId") ?: actor
            val next = TimelineItem(ref.id, event, actor, createdBy)
            transaction.set(ref, record(
                event.scope, event.source, event.sourceRevision, event.engagementId,
                createdBy, actor, event.timestampUtcEpochMillis, event.summary,
            ))
            next
        }.await()
    }

    override suspend fun withdraw(withdrawal: TimelineWithdrawal): Result<Unit> = guarded { actor ->
        val (target, scope, source, revision, engagement) = withdrawal
        validateSource(target, scope, source, engagement, revision)
        requireWrite(actor, target, scope, source.sourceType, engagement)
        val ref = collection(target, namespace(scope)).document(itemId(source))
        firestore.runTransaction { transaction ->
            requireActor(actor)
            val snapshot = transaction.get(ref)
            val previousRevision = snapshot.getLong("sourceRevision")
            if (previousRevision != null && previousRevision >= revision) {
                if (snapshot.getBoolean("withdrawn") == true) return@runTransaction
                if (previousRevision > revision) throw ContractError.Conflict(previousRevision)
            }
            transaction.set(ref, record(
                scope, source, revision, engagement, snapshot.getString("createdByAccountId"),
                actor, null, null,
            ))
        }.await()
    }

    override suspend fun timeline(query: TimelineQuery): Result<TimelinePage> = guarded { actor ->
        validatePath(query.targetId)
        if (query.limit <= 0) throw ContractError.Conflict(message = "limit must be positive")
        val grants = access.listVisibleProfiles(actor).getOrThrow().filter { it.profileId == query.targetId }
        if (grants.isEmpty()) throw ContractError.Forbidden()
        val sourceTypes = query.sourceTypes.ifEmpty { SourceType.entries.toSet() }
        val relevantScopes = sourceTypes.flatMapTo(mutableSetOf()) { it.allowedScopes } - CareScope.CARE_CHAT
        val items = mutableListOf<TimelineItem>()
        for (grant in grants) {
            for ((scope, actions) in grant.scopes) {
                if (scope !in relevantScopes || CareAction.READ !in actions) continue
                val namespace = namespace(scope)
                if (grant.grantId != GrantTargetType.buildGrantDocId(namespace, query.targetId, actor)) continue
                requireActor(actor)
                val scoped = collection(query.targetId, namespace).whereEqualTo("scope", scope.name)
                val queries = if (grant.engagementId == null && grant.role != CareRole.EXTERNAL_HELPER) {
                    listOf(scoped)
                } else {
                    listOfNotNull(
                        scoped.whereEqualTo("engagementId", null),
                        grant.engagementId?.let { scoped.whereEqualTo("engagementId", it) },
                    )
                }
                for (read in queries) {
                    val rows = read.get(Source.SERVER).await().documents
                    rows.mapNotNullTo(items) { it.toItem(query.targetId) }
                }
            }
        }
        timelinePage(items, query)
    }

    private suspend fun validateSource(
        target: String,
        scope: CareScope,
        source: SourceRef,
        engagementId: String?,
        revision: Long,
    ) {
        validatePath(target)
        if (source.sourceId.isBlank() || revision < 0 || scope !in source.sourceType.allowedScopes) {
            throw ContractError.Conflict(message = "Invalid timeline source, revision or scope")
        }
        namespace(scope)
        if (source.sourceType == SourceType.DOCUMENT) {
            val document = documents.document(source.sourceId).getOrThrow()
            if (document.targetId != target || document.scope != scope || document.engagementId != engagementId) {
                throw ContractError.Conflict(message = "Timeline item does not match its document")
            }
        }
    }

    private fun validatePath(target: String) {
        if (target.isBlank() || '/' in target || target == "." || target == "..") {
            throw ContractError.Conflict(message = "Invalid timeline target")
        }
    }

    private suspend fun requireWrite(
        actor: String,
        target: String,
        scope: CareScope,
        sourceType: SourceType,
        engagement: String?,
    ) {
        val grants = access.listVisibleProfiles(actor, scope).getOrThrow()
        val id = GrantTargetType.buildGrantDocId(namespace(scope), target, actor)
        val grant = grants.firstOrNull { it.grantId == id } ?: throw ContractError.Forbidden()
        val actions = grant.scopes[scope].orEmpty()
        val allowed = CareAction.WRITE in actions ||
            (sourceType == SourceType.MEDICATION_INTAKE && CareAction.CONFIRM_INTAKE in actions)
        val engagementMatches = (grant.engagementId == null && grant.role != CareRole.EXTERNAL_HELPER) ||
            (engagement != null && grant.engagementId == engagement)
        if (!allowed || !engagementMatches) throw ContractError.Forbidden()
    }

    private fun namespace(scope: CareScope): GrantTargetType {
        // Channel history needs C25 membership and join-time checks before it can be exposed.
        if (scope == CareScope.CARE_CHAT) throw ContractError.NotFound("Channel timeline is unavailable")
        return GrantTargetType.forScope(scope)
    }

    private fun collection(target: String, type: GrantTargetType) = firestore
        .collection(if (type == GrantTargetType.PROFILE) "profiles" else "households")
        .document(target).collection("timeline")

    private fun actorId(): String {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.needsEmailVerification || session.uid.isBlank()) {
            throw ContractError.Unauthenticated()
        }
        return session.uid
    }

    private fun requireActor(expected: String) {
        if (actorId() != expected) throw ContractError.Unauthenticated()
    }

    private suspend fun <T> guarded(action: suspend (String) -> T): Result<T> = try {
        val actor = actorId()
        val value = action(actor)
        requireActor(actor)
        Result.success(value)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        val causes = generateSequence<Throwable>(error) { it.cause }.take(8).toList()
        val contract = causes.filterIsInstance<ContractError>().firstOrNull()
        val code = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()?.code
        Result.failure(contract ?: when (code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> ContractError.Forbidden()
            FirebaseFirestoreException.Code.UNAUTHENTICATED -> ContractError.Unauthenticated()
            FirebaseFirestoreException.Code.UNAVAILABLE -> ContractError.Network()
            else -> ContractError.Retryable("Could not access Firestore timeline")
        })
    }
}

internal fun timelinePage(items: List<TimelineItem>, query: TimelineQuery): TimelinePage {
    val after = query.after
    val matched = items.asSequence()
        .filter { query.sourceTypes.isEmpty() || it.event.source.sourceType in query.sourceTypes }
        .filter {
            val time = it.event.timestampUtcEpochMillis
            (query.fromInclusiveEpochMillis == null || time >= query.fromInclusiveEpochMillis) &&
                (query.untilExclusiveEpochMillis == null || time < query.untilExclusiveEpochMillis) &&
                (after == null || time < after.timestampUtcEpochMillis ||
                    (time == after.timestampUtcEpochMillis && it.itemId > after.itemId))
        }
        .sortedWith(compareByDescending<TimelineItem> { it.event.timestampUtcEpochMillis }.thenBy { it.itemId })
        .toList()
    val page = matched.take(query.limit)
    val next = page.lastOrNull()?.takeIf { page.size < matched.size }
        ?.let { TimelineCursor(it.event.timestampUtcEpochMillis, it.itemId) }
    return TimelinePage(page, next)
}

// The source ID is opaque and may contain Firestore path separators.
private fun itemId(source: SourceRef): String = MessageDigest.getInstance("SHA-256")
    .digest("${source.sourceType.name}:${source.sourceId}".toByteArray())
    .joinToString("") { "%02x".format(it) }

private fun record(
    scope: CareScope,
    source: SourceRef,
    revision: Long,
    engagement: String?,
    createdBy: String?,
    publishedBy: String,
    timestamp: Long?,
    summary: String?,
) = mapOf(
    "scope" to scope.name,
    "sourceType" to source.sourceType.name,
    "sourceId" to source.sourceId,
    "sourceRevision" to revision,
    "engagementId" to engagement,
    "createdByAccountId" to createdBy,
    "publishedByAccountId" to publishedBy,
    "timestampUtcEpochMillis" to timestamp,
    "summary" to summary,
    "withdrawn" to (timestamp == null),
)

private fun DocumentSnapshot.toItem(target: String): TimelineItem? {
    if (!exists() || getBoolean("withdrawn") != false) return null
    val type = SourceType.entries.firstOrNull { it.name == getString("sourceType") } ?: return null
    val scope = CareScope.entries.firstOrNull { it.name == getString("scope") } ?: return null
    val event = TimelineEvent(
        target, scope,
        SourceRef(type, getString("sourceId") ?: return null),
        getLong("sourceRevision") ?: return null,
        getLong("timestampUtcEpochMillis") ?: return null,
        getString("summary"),
        getString("engagementId"),
    )
    return TimelineItem(id, event, getString("publishedByAccountId") ?: return null,
        getString("createdByAccountId") ?: return null)
}
