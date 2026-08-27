package com.lowbudgetlcs.riot4k.codegen

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeneratorTest {
    private val schema = Schema.load(Path.of("../schema"))

    @Test
    fun endpointNaming() {
        assertEquals("ChampionMasteryV4", endpointClassName("champion-mastery-v4"))
        assertEquals("championMasteryV4", endpointAccessorName("champion-mastery-v4"))
        assertEquals("com.lowbudgetlcs.riot4k.models.championmastery.v4", modelsPackage("champion-mastery-v4"))
    }

    @Test
    fun propertyNamesBecomeIdentifiers() {
        assertEquals("arAE", kotlinPropertyName("ar-AE"))
        assertEquals("n19", kotlinPropertyName("1-9"))
        assertEquals("maintenance_status", kotlinPropertyName("maintenance_status"))
        assertEquals("\"ar-AE\"", tsPropertyName("ar-AE"))
    }

    @Test
    fun accountV1MatchesTheReferenceImplementation() {
        val accountV1 = schema.endpoints.first { it.name == "account-v1" }
        val source = emitEndpoint(accountV1)
        assertContains(source, "public suspend fun getByRiotId(")
        assertContains(source, "listOf(\"riot\", \"account\", \"v1\", \"accounts\", \"by-riot-id\", gameName, tagLine)")
        assertContains(source, "\"account-v1.getByRiotId\"")
        assertContains(emitDto(accountV1.dtos.first { it.name == "AccountDto" }), "val gameName: String? = null")
    }

    @Test
    fun queryParametersAndBodiesAreWired() {
        val matchV5 = emitEndpoint(schema.endpoints.first { it.name == "match-v5" })
        assertContains(matchV5, "\"startTime\" to startTime?.toString()")
        val tournament = emitEndpoint(schema.endpoints.first { it.name == "tournament-v5" })
        assertContains(tournament, "HttpMethod.Post")
        assertContains(tournament, "body = body")
        assertContains(tournament, "RiotResult<Unit> = client.request<Unit, TournamentCodeUpdateParametersV5>")
    }

    @Test
    fun javaScriptFacadeConvertsLongsAndBodies() {
        val js = emitJsEndpoint(schema.endpoints.first { it.name == "match-v5" })
        assertContains(js, "startTime: Double? = null")
        assertContains(js, "startTime?.toLong()")
        val ts = emitTypeScript(schema)
        val endpoint = ts.getValue("endpoints/match-v5.ts")
        assertContains(endpoint, "options: { startTime?: number;")
        assertContains(endpoint, "Promise<RiotResult<string[]>>")
        assertTrue(ts.getValue("models/match-v5.ts").contains("export interface MatchDto {"))
    }

    @Test
    fun routesComeFromTheRoutesTable() {
        val routes = emitRoutes(schema.routes)
        assertContains(routes.getValue("PlatformRoute.kt"), "NA1(\"na1\", RegionalRoute.AMERICAS")
        assertContains(routes.getValue("ValPlatformRoute.kt"), "LATAM(\"latam\")")
    }
}
