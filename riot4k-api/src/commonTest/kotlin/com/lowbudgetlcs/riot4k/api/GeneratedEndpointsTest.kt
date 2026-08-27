package com.lowbudgetlcs.riot4k.api

import com.lowbudgetlcs.riot4k.core.RiotHttpClient
import com.lowbudgetlcs.riot4k.core.config.Riot4KConfig
import com.lowbudgetlcs.riot4k.core.ratelimit.RateLimiter
import com.lowbudgetlcs.riot4k.core.result.RiotResult
import com.lowbudgetlcs.riot4k.core.routes.PlatformRoute
import com.lowbudgetlcs.riot4k.core.routes.RegionalRoute
import com.lowbudgetlcs.riot4k.core.routes.ValPlatformRoute
import com.lowbudgetlcs.riot4k.models.summoner.v4.SummonerDTO
import com.lowbudgetlcs.riot4k.models.tournament.v5.TournamentCodeUpdateParametersV5
import com.lowbudgetlcs.riot4k.models.tournament.v5.TournamentRegistrationParametersV5
import com.lowbudgetlcs.riot4k.models.valcontent.v1.ContentDto
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.content.TextContent
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private object PassThroughRateLimiter : RateLimiter {
    override suspend fun acquire(routeKey: String, methodKey: String) = Unit
    override suspend fun onResponse(
        routeKey: String,
        methodKey: String,
        statusCode: Int,
        headers: (String) -> String?,
    ) = Unit
}

/** Generated endpoints exercised on every target: routing, query strings, bodies, and decoding. */
class GeneratedEndpointsTest {
    private fun riot4k(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): Riot4K {
        val http = HttpClient(MockEngine(handler)) {
            expectSuccess = false
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }
        return Riot4K(RiotHttpClient(Riot4KConfig.of("test-key"), PassThroughRateLimiter, http))
    }

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf("Content-Type", "application/json"))

    @Test
    fun optionalQueryParametersAreOmittedWhenNull() = runTest {
        val riot4k = riot4k { request ->
            assertEquals(
                "https://asia.api.riotgames.com/lol/match/v5/matches/by-puuid/p-1/ids?type=ranked&count=5",
                request.url.toString(),
            )
            json("""["KR_1","KR_2"]""")
        }
        val ids = riot4k.matchV5().getMatchIdsByPUUID(RegionalRoute.ASIA, "p-1", count = 5, type = "ranked")
        assertEquals(RiotResult.Success(listOf("KR_1", "KR_2")), ids)
    }

    @Test
    fun platformAndValorantRoutesSelectTheHost() = runTest {
        val summoners = riot4k { request ->
            assertEquals("https://kr.api.riotgames.com/lol/summoner/v4/summoners/by-puuid/p-1", request.url.toString())
            json("""{"puuid":"p-1","profileIconId":1,"revisionDate":2,"summonerLevel":300}""")
        }
        val summoner = assertIs<RiotResult.Success<SummonerDTO>>(
            summoners.summonerV4().getByPUUID(PlatformRoute.KR, "p-1"),
        )
        assertEquals(300L, summoner.data.summonerLevel)

        val valorant = riot4k { request ->
            assertEquals("https://latam.api.riotgames.com/val/content/v1/contents?locale=es-MX", request.url.toString())
            json(
                """{"version":"1","characters":[],"maps":[],"chromas":[],"skins":[],"skinLevels":[],"equips":[],""" +
                    """"gameModes":[],"sprays":[],"sprayLevels":[],"charms":[],"charmLevels":[],"playerCards":[],""" +
                    """"playerTitles":[],"acts":[]}""",
            )
        }
        val content = assertIs<RiotResult.Success<ContentDto>>(
            valorant.valContentV1().getContent(ValPlatformRoute.LATAM, locale = "es-MX"),
        )
        assertEquals("1", content.data.version)
    }

    @Test
    fun bodiesAreSentAsJson() = runTest {
        val riot4k = riot4k { request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("https://americas.api.riotgames.com/lol/tournament/v5/tournaments", request.url.toString())
            val content = assertIs<TextContent>(request.body)
            assertEquals(
                Json.parseToJsonElement("""{"providerId":7,"name":"Weekly"}"""),
                Json.parseToJsonElement(content.text),
            )
            json("42")
        }
        val id = riot4k.tournamentV5().registerTournament(
            RegionalRoute.AMERICAS,
            TournamentRegistrationParametersV5(providerId = 7, name = "Weekly"),
        )
        assertEquals(RiotResult.Success(42), id)
    }

    @Test
    fun voidEndpointsTreatNoContentAsSuccess() = runTest {
        val riot4k = riot4k { request ->
            assertEquals(HttpMethod.Put, request.method)
            respond("", HttpStatusCode.NoContent)
        }
        val result = riot4k.tournamentV5().updateCode(
            RegionalRoute.AMERICAS,
            "CODE",
            TournamentCodeUpdateParametersV5(
                pickType = "BLIND_PICK",
                mapType = "SUMMONERS_RIFT",
                spectatorType = "ALL",
            ),
        )
        assertEquals(RiotResult.Success(Unit), result)
    }

    @Test
    fun nonStringMapKeysDecode() = runTest {
        val riot4k = riot4k { json("""{"1":{"IRON":0.5,"GOLD":0.1},"2":{"IRON":0.9}}""") }
        val percentiles = assertIs<RiotResult.Success<Map<Long, Map<String, Double>>>>(
            riot4k.lolChallengesV1().getAllChallengePercentiles(PlatformRoute.NA1),
        )
        assertEquals(0.1, percentiles.data.getValue(1L).getValue("GOLD"))
    }
}
