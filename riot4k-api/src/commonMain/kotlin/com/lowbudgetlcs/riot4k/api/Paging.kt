package com.lowbudgetlcs.riot4k.api

import com.lowbudgetlcs.riot4k.api.endpoints.MatchV5
import com.lowbudgetlcs.riot4k.api.endpoints.TftMatchV1
import com.lowbudgetlcs.riot4k.core.result.RiotResult
import com.lowbudgetlcs.riot4k.core.result.getOrThrow
import com.lowbudgetlcs.riot4k.core.routes.RegionalRoute
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Riot's maximum `count` for match-id listings. */
public const val MAX_MATCH_ID_PAGE: Int = 100

/**
 * Streams every match id for [puuid], newest first, fetching [pageSize] ids
 * per request until a short page arrives. Collect lazily (`take`, `first`)
 * to stop early. Failures surface as [com.lowbudgetlcs.riot4k.core.errors.RiotApiException].
 */
@Suppress("LongParameterList")
public fun MatchV5.matchIdsFlow(
    route: RegionalRoute,
    puuid: String,
    startTime: Long? = null,
    endTime: Long? = null,
    queue: Int? = null,
    type: String? = null,
    pageSize: Int = MAX_MATCH_ID_PAGE,
): Flow<String> = paged(pageSize) { start, count ->
    getMatchIdsByPUUID(route, puuid, startTime, endTime, queue, type, start, count)
}

/** TFT counterpart of [matchIdsFlow]. */
public fun TftMatchV1.matchIdsFlow(
    route: RegionalRoute,
    puuid: String,
    startTime: Long? = null,
    endTime: Long? = null,
    pageSize: Int = MAX_MATCH_ID_PAGE,
): Flow<String> = paged(pageSize) { start, count ->
    getMatchIdsByPUUID(route, puuid, start = start, endTime = endTime, startTime = startTime, count = count)
}

internal fun <T> paged(
    pageSize: Int,
    fetch: suspend (start: Int, count: Int) -> RiotResult<List<T>>,
): Flow<T> = flow {
    require(pageSize in 1..MAX_MATCH_ID_PAGE) { "pageSize must be in 1..$MAX_MATCH_ID_PAGE, was $pageSize" }
    var start = 0
    while (true) {
        val page = fetch(start, pageSize).getOrThrow()
        page.forEach { emit(it) }
        if (page.size < pageSize) return@flow
        start += pageSize
    }
}
