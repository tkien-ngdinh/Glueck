package com.glueck.app.features.g2_medication.data

import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DavCatalogRepository @Inject constructor(private val dao: DavCatalogDao) {
    suspend fun prepare() = withContext(Dispatchers.IO) { dao.prepare() }

    suspend fun searchTopFive(query: String): List<DavCatalogDrug> = searchTopFive(query, DavScope.ALL)

    suspend fun searchTopFive(query: String, scope: DavScope): List<DavCatalogDrug> =
        withContext(Dispatchers.IO) { dao.search(query, scope) }

    suspend fun findBySourceId(sourceId: Long): DavCatalogDrug? =
        withContext(Dispatchers.IO) { dao.findBySourceId(sourceId) }
}
