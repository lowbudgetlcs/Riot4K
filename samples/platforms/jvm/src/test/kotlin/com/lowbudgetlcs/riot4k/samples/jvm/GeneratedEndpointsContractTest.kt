package com.lowbudgetlcs.riot4k.samples.jvm

import com.lowbudgetlcs.riot4k.api.Riot4K
import com.lowbudgetlcs.riot4k.core.config.Riot4KConfig
import com.lowbudgetlcs.riot4k.core.result.RiotResult
import com.lowbudgetlcs.riot4k.core.routes.PlatformRoute
import com.lowbudgetlcs.riot4k.core.routes.RegionalRoute
import com.lowbudgetlcs.riot4k.mockserver.MockRiotServer
import com.lowbudgetlcs.riot4k.models.summoner.v4.SummonerDTO
import kotlinx.coroutines.runBlocking
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Contract tests for generated endpoints beyond account-v1: query parameters
 * and platform routing over real HTTP against the shared mock Riot server.
 */
class GeneratedEndpointsContractTest {
    private lateinit var server: MockRiotServer
    private lateinit var riot4k: Riot4K

    @BeforeTest
    fun setUp() {
        server = MockRiotServer(Path.of(System.getProperty("fixturesDir")))
        val port = server.start()
        riot4k = Riot4K(
            Riot4KConfig.Builder("test-key")
                .baseUrlTemplate("http://127.0.0.1:$port")
                .maxRetries(0)
                .build(),
        )
    }

    @AfterTest
    fun tearDown() {
        riot4k.close()
        server.close()
    }

    @Test
    fun queryParametersLimitTheMatchList() = runBlocking<Unit> {
        val ids = riot4k.matchV5().getMatchIdsByPUUID(RegionalRoute.ASIA, "p-1", count = 2)
        assertEquals(RiotResult.Success(listOf("KR_7000000001", "KR_7000000002")), ids)
    }

    @Test
    fun platformRoutedSummonerLookupDecodesAndMapsNotFound() = runBlocking<Unit> {
        val summoner = assertIs<RiotResult.Success<SummonerDTO>>(
            riot4k.summonerV4().getByPUUID(PlatformRoute.KR, "p-1"),
        )
        assertEquals(512L, summoner.data.summonerLevel)
        assertEquals(RiotResult.NotFound, riot4k.summonerV4().getByPUUID(PlatformRoute.KR, "unknown"))
    }
}
