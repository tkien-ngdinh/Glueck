package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PrivacyConsentProvider
import com.glueck.app.core.database.ArticleAiSummaryEntity
import com.glueck.app.core.database.ArticleReadHistoryEntity
import com.glueck.app.core.database.ArticleReadingStateEntity
import com.glueck.app.core.database.CareArticleDao
import com.glueck.app.core.database.CareArticleEntity
import com.glueck.app.core.database.TopicPreferenceEntity
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.glueck.app.features.g5_experience_location.model.AiConsentRequiredException
import com.glueck.app.features.g5_experience_location.model.ArticleAiSummary
import com.glueck.app.features.g5_experience_location.model.ArticleReadingState
import com.glueck.app.features.g5_experience_location.model.ReadingTopic
import com.glueck.app.features.g5_experience_location.model.TopicPreference
import com.glueck.app.features.g5_experience_location.model.TrustedArticle
import com.glueck.app.features.g5_experience_location.model.TrustedReadingRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import java.security.MessageDigest
import java.text.Normalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

internal const val MIN_ARTICLE_SUMMARY_BODY_CHARS = 80
private val OPAQUE_VERSION_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$")
private val INVALID_VERSION_CHARS = Regex("[^A-Za-z0-9._-]+")

internal fun computeArticleVersion(article: TrustedArticle): String {
    val combined = "${article.referenceCode}-${article.publishedDateLabel}"
        .trim()
        .replace(INVALID_VERSION_CHARS, "_")
        .trim('_', '.', '-')
        .take(120)
    return if (combined.isNotEmpty() && OPAQUE_VERSION_REGEX.matches(combined) && !combined.contains("..")) {
        combined
    } else {
        "v1"
    }
}

internal fun computeArticleBodySha256(rawBody: String): String {
    val normalized = Normalizer.normalize(rawBody, Normalizer.Form.NFC).trim()
    val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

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

private object AlwaysAllowPrivacyConsentProvider : PrivacyConsentProvider {
    override suspend fun aiConsent(): Result<Boolean> = Result.success(true)
}

@Singleton
class FirestoreCareArticleRepository internal constructor(
    private val careArticleDao: CareArticleDao,
    private val remote: CareArticleRemoteGateway,
    private val seedFallback: FakeTrustedReadingRepository,
    private val aiGatewayClient: AiGatewayClient = NoOpAiGatewayClient,
    private val privacyConsentProvider: PrivacyConsentProvider = AlwaysAllowPrivacyConsentProvider,
    private val clock: () -> Long,
) : TrustedReadingRepository {

    @Inject
    constructor(
        careArticleDao: CareArticleDao,
        remote: CareArticleRemoteGateway,
        seedFallback: FakeTrustedReadingRepository,
        aiGatewayClient: AiGatewayClient,
        privacyConsentProvider: PrivacyConsentProvider,
    ) : this(
        careArticleDao = careArticleDao,
        remote = remote,
        seedFallback = seedFallback,
        aiGatewayClient = aiGatewayClient,
        privacyConsentProvider = privacyConsentProvider,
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

    override suspend fun getCachedSummary(
        article: TrustedArticle,
        language: String,
    ): ArticleAiSummary? {
        val lang = if (language == "en") "en" else "vi"
        val version = computeArticleVersion(article)
        val bodyHash = computeArticleBodySha256(article.body)
        val cached = careArticleDao.getAiSummary(article.articleId, version, lang) ?: return null
        if (cached.articleId != article.articleId ||
            cached.contentHash != bodyHash ||
            cached.summaryText.isBlank()
        ) {
            return null
        }
        return ArticleAiSummary(
            articleId = cached.articleId,
            version = cached.version,
            language = cached.language,
            contentHash = cached.contentHash,
            summaryText = cached.summaryText,
            fromCache = true,
            model = cached.model,
            generatedAtEpochMs = cached.generatedAtEpochMs,
        )
    }

    override suspend fun summarizeArticle(
        article: TrustedArticle,
        language: String,
        forceRefresh: Boolean,
    ): Result<ArticleAiSummary> {
        val lang = if (language == "en") "en" else "vi"
        if (!forceRefresh) {
            getCachedSummary(article, lang)?.let { return Result.success(it) }
        }

        // C16 consent gate: fail closed on both `false` and `Result.failure`.
        val consented = privacyConsentProvider.aiConsent().getOrDefault(false)
        if (!consented) {
            return Result.failure(AiConsentRequiredException())
        }

        val normalizedBody = Normalizer.normalize(article.body, Normalizer.Form.NFC).trim()
        if (normalizedBody.length < MIN_ARTICLE_SUMMARY_BODY_CHARS) {
            return Result.failure(
                InsufficientArticleContentException(
                    "Article body must contain at least $MIN_ARTICLE_SUMMARY_BODY_CHARS characters.",
                ),
            )
        }

        val version = computeArticleVersion(article)
        val bodyHash = computeArticleBodySha256(normalizedBody)
        val response = aiGatewayClient.summarizeArticle(
            SummarizeArticleRequest(
                articleId = article.articleId,
                title = article.title,
                body = normalizedBody,
                version = version,
                language = lang,
                sourceOrganization = article.sourceOrganization,
            ),
        ).getOrElse { return Result.failure(it) }

        if (response.articleId != article.articleId || response.summary.isBlank()) {
            return Result.failure(ContractError.Conflict(message = "Summary articleId or content mismatch"))
        }
        if (response.contentHash.isNotBlank() && !response.contentHash.equals(bodyHash, ignoreCase = true)) {
            return Result.failure(ContractError.Conflict(message = "Summary content hash mismatch"))
        }

        val now = clock()
        val entity = ArticleAiSummaryEntity(
            cacheKey = "${article.articleId}::$version::$lang",
            articleId = article.articleId,
            version = version,
            language = lang,
            contentHash = bodyHash,
            summaryText = response.summary.trim(),
            model = response.model,
            generatedAtEpochMs = now,
        )
        careArticleDao.upsertAiSummary(entity)
        return Result.success(
            ArticleAiSummary(
                articleId = entity.articleId,
                version = entity.version,
                language = entity.language,
                contentHash = entity.contentHash,
                summaryText = entity.summaryText,
                fromCache = false,
                model = entity.model,
                generatedAtEpochMs = entity.generatedAtEpochMs,
            ),
        )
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
