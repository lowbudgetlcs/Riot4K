package com.lowbudgetlcs.riot4k.core

import com.lowbudgetlcs.riot4k.core.config.Riot4KConfig
import com.lowbudgetlcs.riot4k.core.ratelimit.HeaderRateLimiter
import com.lowbudgetlcs.riot4k.core.ratelimit.RateLimitHeaders
import com.lowbudgetlcs.riot4k.core.ratelimit.RateLimiter
import com.lowbudgetlcs.riot4k.core.result.RiotResult
import com.lowbudgetlcs.riot4k.core.routes.Route
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.util.reflect.TypeInfo
import io.ktor.util.reflect.typeInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json

/**
 * Transport layer shared by every endpoint: authentication, routing, rate
 * limiting, and retries. Only 429s, 5xx responses, and transport errors are
 * retried (honoring `Retry-After`); all other 4xx responses fail immediately.
 *
 * The [rateLimiter] and [httpClient] parameters exist for tests (MockEngine)
 * and advanced consumers (custom engines/plugins); the defaults are production-ready.
 */
public class RiotHttpClient(
    private val config: Riot4KConfig,
    private val rateLimiter: RateLimiter =
        HeaderRateLimiter(config.clock, config.burstFactor, config.durationOverheadMs),
    private val httpClient: HttpClient = defaultHttpClient(),
) {
    /**
     * Executes an authenticated GET against `pathSegments` (individually URL-encoded)
     * on [route]'s host and decodes the body as [T]. [methodId] (e.g.
     * `"account-v1.getByRiotId"`) keys the per-method rate-limit bucket.
     */
    public suspend inline fun <reified T : Any> get(
        route: Route,
        methodId: String,
        vararg pathSegments: String,
    ): RiotResult<T> = request<T, Unit>(HttpMethod.Get, route, methodId, pathSegments.toList())

    /**
     * Executes an authenticated request and decodes the body as [T]. Null [query]
     * values are omitted; [body], when non-null, is sent as JSON. A 204 decodes
     * as [Unit] when [T] is `Unit` and as [RiotResult.NotFound] otherwise.
     */
    public suspend inline fun <reified T : Any, reified B : Any> request(
        method: HttpMethod,
        route: Route,
        methodId: String,
        pathSegments: List<String>,
        query: Map<String, String?> = emptyMap(),
        body: B? = null,
    ): RiotResult<T> {
        val outcome = execute(method, route, methodId, pathSegments, query, body, body?.let { typeInfo<B>() })
        return when (outcome) {
            is RequestOutcome.Ok -> if (T::class == Unit::class) {
                @Suppress("UNCHECKED_CAST")
                RiotResult.Success(Unit as T)
            } else {
                decode(outcome)
            }
            is RequestOutcome.NoContent -> if (T::class == Unit::class) {
                @Suppress("UNCHECKED_CAST")
                RiotResult.Success(Unit as T)
            } else {
                RiotResult.NotFound
            }
            is RequestOutcome.NotFound -> RiotResult.NotFound
            is RequestOutcome.Failed -> outcome.failure
        }
    }

    @PublishedApi
    internal suspend inline fun <reified T : Any> decode(outcome: RequestOutcome.Ok): RiotResult<T> = try {
        RiotResult.Success(outcome.response.body<T>())
    } catch (e: CancellationException) {
        throw e
    } catch (
        // Decode failures vary by engine and serializer; all become Failure values.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        RiotResult.Failure(
            statusCode = outcome.response.status.value,
            retries = outcome.retries,
            rateLimitType = null,
            message = "Failed to decode response body: ${e.message}",
            cause = e,
        )
    }

    @PublishedApi
    @Suppress("LongParameterList")
    internal suspend fun execute(
        method: HttpMethod,
        route: Route,
        methodId: String,
        pathSegments: List<String>,
        query: Map<String, String?>,
        body: Any?,
        bodyType: TypeInfo?,
    ): RequestOutcome {
        val baseUrl = config.baseUrlTemplate.replace("{route}", route.subdomain)
        var attempt = 0
        while (true) {
            rateLimiter.acquire(route.subdomain, methodId)
            val (response, cause) = send(baseUrl) {
                this.method = method
                url {
                    appendPathSegments(pathSegments)
                    query.forEach { (name, value) -> if (value != null) parameters.append(name, value) }
                }
                if (body != null && bodyType != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body, bodyType)
                }
            }
            if (response != null) {
                rateLimiter.onResponse(route.subdomain, methodId, response.status.value) { name ->
                    response.headers[name]
                }
            }
            val outcome = classify(response, cause, attempt)
            if (outcome != null) return outcome
            delay(retryDelayMs(response, attempt))
            attempt++
        }
    }

    /** Sends one request; transport failures are returned as the cause, not thrown. */
    private suspend fun send(
        baseUrl: String,
        configure: HttpRequestBuilder.() -> Unit,
    ): Pair<HttpResponse?, Throwable?> = try {
        httpClient.request(baseUrl) {
            configure()
            header(RIOT_KEY_HEADER, config.apiKey)
        } to null
    } catch (e: CancellationException) {
        throw e
    } catch (
        // Transport failures vary by engine; all are treated as retryable.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        null to e
    }

    /** Maps a response to its outcome, or `null` when the attempt should be retried. */
    private fun classify(response: HttpResponse?, cause: Throwable?, attempt: Int): RequestOutcome? {
        val status = response?.status?.value
        val retryable = status == null || status == HTTP_TOO_MANY_REQUESTS || status in SERVER_ERROR_RANGE
        return when {
            status == HTTP_NO_CONTENT -> RequestOutcome.NoContent
            status == HTTP_NOT_FOUND -> RequestOutcome.NotFound
            status != null && status in SUCCESS_RANGE -> RequestOutcome.Ok(response, attempt)
            retryable && attempt < config.maxRetries -> null
            else -> RequestOutcome.Failed(
                RiotResult.Failure(
                    statusCode = status,
                    retries = attempt,
                    rateLimitType = if (retryable) response?.headers?.get(RateLimitHeaders.RATE_LIMIT_TYPE) else null,
                    message = failureMessage(status, attempt, cause),
                    cause = cause,
                ),
            )
        }
    }

    private fun retryDelayMs(response: HttpResponse?, attempt: Int): Long {
        val retryAfterSeconds = response?.headers?.get(RateLimitHeaders.RETRY_AFTER)?.trim()?.toLongOrNull()
        return retryAfterSeconds?.times(MS_PER_SECOND) ?: (INITIAL_BACKOFF_MS shl attempt)
    }

    private fun failureMessage(status: Int?, retries: Int, cause: Throwable?): String = when {
        status != null -> "Riot API request failed with status $status after $retries retries"
        else -> "Riot API request failed without a response after $retries retries: ${cause?.message}"
    }

    /** Releases the underlying HTTP engine's resources. */
    public fun close() {
        httpClient.close()
    }

    @PublishedApi
    internal sealed class RequestOutcome {
        class Ok(val response: HttpResponse, val retries: Int) : RequestOutcome()
        data object NoContent : RequestOutcome()
        data object NotFound : RequestOutcome()
        class Failed(val failure: RiotResult.Failure) : RequestOutcome()
    }

    public companion object {
        public const val RIOT_KEY_HEADER: String = "X-Riot-Token"

        private const val HTTP_NO_CONTENT = 204
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private val SUCCESS_RANGE = 200..299
        private val SERVER_ERROR_RANGE = 500..599
        private const val MS_PER_SECOND = 1000L
        private const val INITIAL_BACKOFF_MS = 500L

        internal fun defaultHttpClient(): HttpClient = HttpClient {
            expectSuccess = false
            install(ContentNegotiation) {
                json(
                    Json {
                        ignoreUnknownKeys = true
                        explicitNulls = false
                    },
                )
            }
        }
    }
}
