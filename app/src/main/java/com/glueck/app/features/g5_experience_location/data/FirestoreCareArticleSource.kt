package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.database.ArticleReadHistoryEntity
import com.glueck.app.core.database.ArticleReadingStateEntity
import com.glueck.app.core.database.CareArticleDao
import com.glueck.app.core.database.CareArticleEntity
import com.glueck.app.core.database.TopicPreferenceEntity
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.glueck.app.features.g5_experience_location.model.ArticleReadingState
import com.glueck.app.features.g5_experience_location.model.ReadingTopic
import com.glueck.app.features.g5_experience_location.model.TopicPreference
import com.glueck.app.features.g5_experience_location.model.TrustedArticle
import com.glueck.app.features.g5_experience_location.model.TrustedReadingRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

interface CareArticleRemoteGateway {
    suspend fun fetchModeratedArticles(): Result<List<TrustedArticle>>
}

@Singleton
class FirestoreCareArticleRemoteGateway @Inject constructor(
    private val clients: G4FirebaseClients,
) : CareArticleRemoteGateway {

    override suspend fun fetchModeratedArticles(): Result<List<TrustedArticle>> =
        try {
            val snap = clients.firestore
                .collection(COLLECTION_CARE_ARTICLES)
                .whereEqualTo(FIELD_IS_MODERATED, true)
                .get()
                .await()

            val articles = snap.documents.mapNotNull { doc ->
                val title = doc.getString(FIELD_TITLE)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val topicName = doc.getString(FIELD_TOPIC).orEmpty()
                val topic = ReadingTopic.entries.firstOrNull { it.name == topicName } ?: ReadingTopic.ELDERLY_CARE
                val sourceOrg = (doc.getString(FIELD_SOURCE_ORGANIZATION)
                    ?: doc.getString(FIELD_SOURCE_NAME))
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: return@mapNotNull null
                TrustedArticle(
                    articleId = doc.id,
                    title = title,
                    summary = doc.getString(FIELD_SUMMARY).orEmpty(),
                    body = doc.getString(FIELD_BODY).orEmpty(),
                    topic = topic,
                    sourceOrganization = sourceOrg,
                    verifiedBy = doc.getString(FIELD_VERIFIED_BY).orEmpty(),
                    publishedDateLabel = doc.getString(FIELD_PUBLISHED_DATE_LABEL).orEmpty(),
                    referenceCode = doc.getString(FIELD_REFERENCE_CODE).orEmpty(),
                    readMinutes = (doc.getLong(FIELD_READ_MINUTES) ?: 3L).toInt().coerceAtLeast(1),
                    sourceUrl = doc.getString(FIELD_SOURCE_URL).orEmpty(),
                    targetAgeGroup = doc.getString(FIELD_TARGET_AGE_GROUP) ?: "ALL",
                )
            }
            Result.success(articles)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            val err = when (e.code) {
                FirebaseFirestoreException.Code.UNAUTHENTICATED -> ContractError.Unauthenticated(e.message.orEmpty())
                FirebaseFirestoreException.Code.PERMISSION_DENIED -> ContractError.Forbidden(e.message.orEmpty())
                else -> ContractError.Network(e.message.orEmpty())
            }
            Result.failure(err)
        } catch (e: Throwable) {
            Result.failure(ContractError.Network(e.message ?: "Lỗi kết nối Firestore"))
        }

    private companion object {
        const val COLLECTION_CARE_ARTICLES = "care_articles"
        const val FIELD_IS_MODERATED = "isModerated"
        const val FIELD_TITLE = "title"
        const val FIELD_SUMMARY = "summary"
        const val FIELD_BODY = "body"
        const val FIELD_TOPIC = "topic"
        const val FIELD_SOURCE_ORGANIZATION = "sourceOrganization"
        const val FIELD_SOURCE_NAME = "sourceName"
        const val FIELD_SOURCE_URL = "sourceUrl"
        const val FIELD_VERIFIED_BY = "verifiedBy"
        const val FIELD_PUBLISHED_DATE_LABEL = "publishedDateLabel"
        const val FIELD_REFERENCE_CODE = "referenceCode"
        const val FIELD_READ_MINUTES = "readMinutes"
        const val FIELD_TARGET_AGE_GROUP = "targetAgeGroup"
    }
}

@Singleton
class FirestoreCareArticleRepository internal constructor(
    private val careArticleDao: CareArticleDao,
    private val remote: CareArticleRemoteGateway,
    private val seedFallback: FakeTrustedReadingRepository,
    private val clock: () -> Long,
) : TrustedReadingRepository {

    @Inject
    constructor(
        careArticleDao: CareArticleDao,
        remote: CareArticleRemoteGateway,
        seedFallback: FakeTrustedReadingRepository,
    ) : this(
        careArticleDao = careArticleDao,
        remote = remote,
        seedFallback = seedFallback,
        clock = { System.currentTimeMillis() },
    )

    override suspend fun listArticles(
        topic: ReadingTopic,
        ageGroup: String?,
    ): Result<List<TrustedArticle>> {
        val now = clock()
        val remoteResult = remote.fetchModeratedArticles()
        if (remoteResult.isFailure) {
            val err = remoteResult.exceptionOrNull()
            if (err is ContractError.Unauthenticated || err is ContractError.Forbidden) {
                return Result.failure(err)
            }
        }

        val remoteArticles = remoteResult.getOrNull().orEmpty()
        val baseList = if (remoteResult.isSuccess && remoteArticles.isNotEmpty()) {
            careArticleDao.replaceAllArticles(remoteArticles.map { it.toEntity(now) })
            remoteArticles
        } else {
            val cached = careArticleDao.getAll().map { it.toDomain() }
            if (cached.isNotEmpty()) {
                cached
            } else {
                val seeded = seedFallback.listArticles(ReadingTopic.ALL).getOrDefault(emptyList())
                if (seeded.isNotEmpty()) {
                    careArticleDao.replaceAllArticles(seeded.map { it.toEntity(now) })
                }
                seeded
            }
        }

        val readIds = careArticleDao.getReadArticleIds().toSet()
        val normalizedAge = ageGroup?.trim()?.uppercase()?.takeIf { it.isNotEmpty() && it != "ALL" }

        val filtered = baseList.filter { article ->
            val hasSource = article.sourceOrganization.isNotBlank()
            val matchesTopic = topic == ReadingTopic.ALL || article.topic == topic
            val matchesAge = normalizedAge == null ||
                article.targetAgeGroup.equals("ALL", ignoreCase = true) ||
                article.targetAgeGroup.equals(normalizedAge, ignoreCase = true)
            hasSource && matchesTopic && matchesAge
        }.map { it.copy(isRead = it.articleId in readIds) }

        return Result.success(filtered)
    }

    override suspend fun markArticleRead(articleId: String): Result<Unit> {
        careArticleDao.markRead(
            ArticleReadHistoryEntity(
                articleId = articleId,
                readAtEpochMs = clock(),
            ),
        )
        return Result.success(Unit)
    }

    override suspend fun getReadingStates(): Map<String, ArticleReadingState> =
        careArticleDao.getReadingStates().associate { entity ->
            entity.articleId to ArticleReadingState(
                articleId = entity.articleId,
                isBookmarked = entity.isBookmarked,
                scrollItemIndex = entity.scrollItemIndex,
                scrollOffsetPx = entity.scrollOffsetPx,
            )
        }

    override suspend fun setBookmarked(articleId: String, bookmarked: Boolean): Result<Unit> {
        val existing = careArticleDao.getReadingState(articleId)
        careArticleDao.upsertReadingState(
            ArticleReadingStateEntity(
                articleId = articleId,
                isBookmarked = bookmarked,
                scrollItemIndex = existing?.scrollItemIndex ?: 0,
                scrollOffsetPx = existing?.scrollOffsetPx ?: 0,
                updatedAtEpochMs = clock(),
            ),
        )
        return Result.success(Unit)
    }

    override suspend fun saveScrollPosition(
        articleId: String,
        itemIndex: Int,
        offsetPx: Int,
    ): Result<Unit> {
        val existing = careArticleDao.getReadingState(articleId)
        careArticleDao.upsertReadingState(
            ArticleReadingStateEntity(
                articleId = articleId,
                isBookmarked = existing?.isBookmarked ?: false,
                scrollItemIndex = itemIndex.coerceAtLeast(0),
                scrollOffsetPx = offsetPx.coerceAtLeast(0),
                updatedAtEpochMs = clock(),
            ),
        )
        return Result.success(Unit)
    }

    override suspend fun getTopicPreferences(): Map<ReadingTopic, TopicPreference> =
        careArticleDao.getTopicPreferences().mapNotNull { entity ->
            val topic = ReadingTopic.entries.firstOrNull { it.name == entity.topic } ?: return@mapNotNull null
            topic to TopicPreference(
                topic = topic,
                hidden = entity.hidden,
                reducedFrequency = entity.reducedFrequency,
                reasonLabel = entity.reasonLabel,
            )
        }.toMap()

    override suspend fun setTopicPreference(preference: TopicPreference): Result<Unit> {
        careArticleDao.upsertTopicPreference(
            TopicPreferenceEntity(
                topic = preference.topic.name,
                hidden = preference.hidden,
                reducedFrequency = preference.reducedFrequency,
                reasonLabel = preference.reasonLabel,
                updatedAtEpochMs = clock(),
            ),
        )
        return Result.success(Unit)
    }

    override suspend fun clearTopicPreference(topic: ReadingTopic): Result<Unit> {
        careArticleDao.deleteTopicPreference(topic.name)
        return Result.success(Unit)
    }

    private fun TrustedArticle.toEntity(cachedAt: Long): CareArticleEntity =
        CareArticleEntity(
            articleId = articleId,
            title = title,
            summary = summary,
            body = body,
            topic = topic.name,
            sourceOrganization = sourceOrganization,
            sourceUrl = sourceUrl,
            verifiedBy = verifiedBy,
            publishedDateLabel = publishedDateLabel,
            referenceCode = referenceCode,
            readMinutes = readMinutes,
            targetAgeGroup = targetAgeGroup,
            cachedAtEpochMs = cachedAt,
        )

    private fun CareArticleEntity.toDomain(): TrustedArticle =
        TrustedArticle(
            articleId = articleId,
            title = title,
            summary = summary,
            body = body,
            topic = ReadingTopic.entries.firstOrNull { it.name == topic } ?: ReadingTopic.ELDERLY_CARE,
            sourceOrganization = sourceOrganization,
            verifiedBy = verifiedBy,
            publishedDateLabel = publishedDateLabel,
            referenceCode = referenceCode,
            readMinutes = readMinutes,
            sourceUrl = sourceUrl,
            targetAgeGroup = targetAgeGroup,
        )
}
