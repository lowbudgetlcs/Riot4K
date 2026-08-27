@file:OptIn(ExperimentalJsExport::class, ExperimentalSerializationApi::class)

package com.lowbudgetlcs.riot4k.api.js

import com.lowbudgetlcs.riot4k.core.result.RiotResult
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromDynamic
import kotlinx.serialization.json.encodeToDynamic

/**
 * Outcome of an API call, flattened for JavaScript consumers as a tagged
 * object: switch on [type] (`"success"` | `"notFound"` | `"failure"`).
 *
 * [data] is a plain JavaScript value (object, array, or primitive) exactly
 * when [type] is `"success"`; the failure fields ([statusCode], [rateLimitType],
 * [message]) are populated only for `"failure"`. The `@lowbudgetlcs/riot4k`
 * TypeScript package narrows this into a discriminated union per endpoint.
 */
@JsExport
public class RiotResultJs internal constructor(
    public val type: String,
    public val data: Any?,
    public val statusCode: Int?,
    public val retries: Int,
    public val rateLimitType: String?,
    public val message: String?,
)

internal val jsJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

internal fun <T> RiotResult<T>.toJs(serializer: KSerializer<T>): RiotResultJs = when (this) {
    is RiotResult.Success -> RiotResultJs(
        type = "success",
        data = if (data is Unit) null else jsJson.encodeToDynamic(serializer, data),
        statusCode = null,
        retries = 0,
        rateLimitType = null,
        message = null,
    )
    is RiotResult.NotFound -> RiotResultJs("notFound", null, null, 0, null, null)
    is RiotResult.Failure -> RiotResultJs("failure", null, statusCode, retries, rateLimitType, message)
}

internal fun <T> fromJs(serializer: KSerializer<T>, value: Any?): T =
    jsJson.decodeFromDynamic(serializer, value.asDynamic())
