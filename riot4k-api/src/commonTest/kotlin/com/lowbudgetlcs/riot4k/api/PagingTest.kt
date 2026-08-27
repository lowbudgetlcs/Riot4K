package com.lowbudgetlcs.riot4k.api

import com.lowbudgetlcs.riot4k.core.errors.RiotApiException
import com.lowbudgetlcs.riot4k.core.result.RiotResult
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PagingTest {
    @Test
    fun stopsAfterAShortPage() = runTest {
        val requests = mutableListOf<Pair<Int, Int>>()
        val ids = paged(2) { start, count ->
            requests += start to count
            RiotResult.Success(listOf("a", "b", "c").drop(start).take(count))
        }.toList()
        assertEquals(listOf("a", "b", "c"), ids)
        assertEquals(listOf(0 to 2, 2 to 2), requests)
    }

    @Test
    fun collectsLazily() = runTest {
        var calls = 0
        val first = paged(1) { start, _ ->
            calls++
            RiotResult.Success(listOf("id-$start"))
        }.take(2).toList()
        assertEquals(listOf("id-0", "id-1"), first)
        assertEquals(2, calls)
    }

    @Test
    fun failuresThrow() = runTest {
        assertFailsWith<RiotApiException> {
            paged<String>(10) { _, _ -> RiotResult.Failure(500, 0, null, "boom") }.toList()
        }
    }
}
