package com.lowbudgetlcs.riot4k.api.integration

import com.lowbudgetlcs.riot4k.api.Riot4K
import com.lowbudgetlcs.riot4k.core.result.getOrThrow
import com.lowbudgetlcs.riot4k.core.routes.PlatformRoute
import com.lowbudgetlcs.riot4k.core.routes.RegionalRoute
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Live match-v5 and summoner-v4 checks: a query-parameterised regional call, a
 * platform-routed call, and a large generated DTO decoding end to end. Skipped
 * unless `RIOT_API_KEY` is set.
 */
class MatchV5IntegrationTest {
    private val apiKey = System.getenv("RIOT_API_KEY")

    private fun riotId(): Pair<String, String> {
        val id = System.getenv("RIOT4K_TEST_RIOT_ID") ?: "Hide on bush#KR1"
        return id.substringBefore('#') to id.substringAfter('#')
    }

    @Test
    fun matchIdsRespectCountAndDecodeAFullMatch() {
        if (apiKey.isNullOrBlank()) return
        val riot4k = Riot4K.create(apiKey)
        try {
            runBlocking {
                val (gameName, tagLine) = riotId()
                val puuid = riot4k.accountV1().getByRiotId(RegionalRoute.ASIA, gameName, tagLine).getOrThrow().puuid
                val ids = riot4k.matchV5().getMatchIdsByPUUID(RegionalRoute.ASIA, puuid, count = 2).getOrThrow()
                assertTrue(ids.size <= 2)
                if (ids.isEmpty()) return@runBlocking
                val match = riot4k.matchV5().getMatch(RegionalRoute.ASIA, ids.first()).getOrThrow()
                assertEquals(ids.first(), match.metadata.matchId)
                assertTrue(match.info.participants.isNotEmpty())
            }
        } finally {
            riot4k.close()
        }
    }

    @Test
    fun summonerLookupIsPlatformRouted() {
        if (apiKey.isNullOrBlank()) return
        val riot4k = Riot4K.create(apiKey)
        try {
            runBlocking {
                val (gameName, tagLine) = riotId()
                val puuid = riot4k.accountV1().getByRiotId(RegionalRoute.ASIA, gameName, tagLine).getOrThrow().puuid
                val summoner = riot4k.summonerV4().getByPUUID(PlatformRoute.KR, puuid).getOrThrow()
                assertEquals(puuid, summoner.puuid)
                assertTrue(summoner.summonerLevel > 0)
            }
        } finally {
            riot4k.close()
        }
    }
}
