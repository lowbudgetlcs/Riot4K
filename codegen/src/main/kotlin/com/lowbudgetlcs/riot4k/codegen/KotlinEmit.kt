package com.lowbudgetlcs.riot4k.codegen

const val CORE = "$BASE_PACKAGE.core"
const val API = "$BASE_PACKAGE.api"

fun emitDto(dto: Dto): String {
    val pkg = modelsPackage(dto.endpoint)
    val imports = mutableSetOf("kotlinx.serialization.Serializable")
    val props = dto.properties.map { p ->
        val kotlinName = kotlinPropertyName(p.jsonName)
        imports += p.type.imports(pkg)
        if (kotlinName != p.jsonName) imports += "kotlinx.serialization.SerialName"
        buildString {
            append(kdoc(p.description, indent = "    "))
            if (kotlinName != p.jsonName) appendLine("    @SerialName(\"${p.jsonName}\")")
            val type = p.type.kotlin()
            if (p.required) appendLine("    val $kotlinName: $type,") else appendLine("    val $kotlinName: $type? = null,")
        }
    }
    val body = buildString {
        append(kdoc(dto.description))
        appendLine("@Serializable")
        if (props.isEmpty()) {
            appendLine("public class ${dto.name}")
        } else {
            appendLine("public data class ${dto.name}(")
            props.forEach(::append)
            appendLine(")")
        }
    }
    return kotlinFile(pkg, imports, body)
}

private data class Param(val kotlinName: String, val type: TypeRef, val required: Boolean, val description: String?)

private fun Operation.params(): Triple<List<Param>, Param?, List<Param>> {
    val path = pathParams.map { Param(kotlinPropertyName(it.name), it.type, true, it.description) }
    val body = body?.let { Param("body", it, true, null) }
    val query = queryParams.sortedByDescending { it.required }
        .map { Param(kotlinPropertyName(it.name), it.type, it.required, it.description) }
    return Triple(path, body, query)
}

private fun Operation.docs(): String {
    val lines = mutableListOf(summary, "", "`$httpMethod $path`")
    if (description != null) lines += listOf("", description)
    val paramDocs = (pathParams + queryParams).filter { it.description != null || it.enumValues.isNotEmpty() }
    if (paramDocs.isNotEmpty()) lines += ""
    paramDocs.forEach { p ->
        val legal = p.enumValues.takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = " Legal values: ", postfix = ".")
        lines += "@param ${kotlinPropertyName(p.name)} ${p.description.orEmpty()}${legal.orEmpty()}".trimEnd()
    }
    if (nullable404) lines += listOf("", "Returns [RiotResult.NotFound] when the resource does not exist.")
    if (docsUrl != null) lines += listOf("", "[Official API Reference]($docsUrl)")
    return kdoc(*lines.toTypedArray(), indent = "    ")
}

fun emitEndpoint(endpoint: Endpoint): String {
    val pkg = "$API.endpoints"
    val className = endpointClassName(endpoint.name)
    val imports = mutableSetOf("$CORE.RiotHttpClient", "$CORE.result.RiotResult", "io.ktor.http.HttpMethod")
    val functions = endpoint.operations.map { op ->
        val (path, body, query) = op.params()
        imports += "$CORE.routes.${op.route.kotlinType}"
        (path + listOfNotNull(body) + query).forEach { imports += it.type.imports(pkg) }
        op.response?.let { imports += it.imports(pkg) }
        buildString {
            append(op.docs())
            appendLine("    public suspend fun ${op.name}(")
            appendLine("        route: ${op.route.kotlinType},")
            (path + listOfNotNull(body) + query).forEach { p ->
                val type = p.type.kotlin()
                if (p.required) appendLine("        ${p.kotlinName}: $type,") else appendLine("        ${p.kotlinName}: $type? = null,")
            }
            val bodyType = body?.type?.kotlin() ?: "Unit"
            appendLine("    ): RiotResult<${op.response.kotlinOrUnit()}> = client.request<${op.response.kotlinOrUnit()}, $bodyType>(")
            appendLine("        HttpMethod.${op.httpMethod.lowercase().replaceFirstChar(Char::uppercaseChar)},")
            appendLine("        route,")
            appendLine("        \"${op.id}\",")
            val segments = op.pathSegments.joinToString(", ") { seg ->
                if (seg.startsWith("{")) {
                    val p = path.first { it.kotlinName == kotlinPropertyName(seg.trim('{', '}')) }
                    if (p.type is TypeRef.Primitive && p.type.kotlin == "String") p.kotlinName else "${p.kotlinName}.toString()"
                } else {
                    "\"$seg\""
                }
            }
            appendLine("        listOf($segments),")
            if (query.isNotEmpty()) {
                appendLine("        query = mapOf(")
                query.forEach { q ->
                    val expr = if (q.type is TypeRef.Primitive && q.type.kotlin == "String" && q.required) {
                        q.kotlinName
                    } else {
                        "${q.kotlinName}?.toString()"
                    }
                    appendLine("            \"${op.queryParams.first { kotlinPropertyName(it.name) == q.kotlinName }.name}\" to $expr,")
                }
                appendLine("        ),")
            }
            if (body != null) appendLine("        body = body,")
            appendLine("    )")
        }
    }
    val body = buildString {
        append(kdoc("${endpoint.name} endpoints. Obtain via [$API.Riot4K.${endpointAccessorName(endpoint.name)}]."))
        appendLine("public class $className internal constructor(")
        appendLine("    private val client: RiotHttpClient,")
        appendLine(") {")
        append(functions.joinToString("\n"))
        appendLine("}")
    }
    return kotlinFile(pkg, imports, body)
}

fun emitRiot4K(schema: Schema): String {
    val imports = mutableSetOf("$CORE.RiotHttpClient", "$CORE.config.Riot4KConfig")
    schema.endpoints.forEach { imports += "$API.endpoints.${endpointClassName(it.name)}" }
    val body = buildString {
        append(
            kdoc(
                "Entry point of the SDK. Create one instance per API key and share it: it owns",
                "the HTTP client and the rate limiter, both of which must be shared for rate",
                "limits to be enforced correctly across concurrent calls.",
                "",
                "```kotlin",
                "val riot4k = Riot4K.create(apiKey)",
                "when (val account = riot4k.accountV1().getByRiotId(RegionalRoute.AMERICAS, \"gameName\", \"tagLine\")) {",
                "    is RiotResult.Success -> println(account.data.puuid)",
                "    is RiotResult.NotFound -> println(\"No such riot ID\")",
                "    is RiotResult.Failure -> println(\"Request failed: \${account.message}\")",
                "}",
                "```",
            ),
        )
        appendLine("public class Riot4K(private val client: RiotHttpClient) {")
        appendLine("    public constructor(config: Riot4KConfig) : this(RiotHttpClient(config))")
        appendLine()
        schema.endpoints.forEach { e ->
            val cls = endpointClassName(e.name)
            val acc = endpointAccessorName(e.name)
            appendLine("    private val $acc: $cls = $cls(client)")
        }
        schema.endpoints.forEach { e ->
            val cls = endpointClassName(e.name)
            val acc = endpointAccessorName(e.name)
            appendLine()
            appendLine("    /** ${e.name} endpoints. */")
            appendLine("    public fun $acc(): $cls = $acc")
        }
        appendLine()
        appendLine("    /** Releases the underlying HTTP engine's resources. */")
        appendLine("    public fun close() {")
        appendLine("        client.close()")
        appendLine("    }")
        appendLine()
        appendLine("    public companion object {")
        appendLine("        /** Creates a client with default configuration for [apiKey]. */")
        appendLine("        public fun create(apiKey: String): Riot4K = Riot4K(Riot4KConfig.of(apiKey))")
        appendLine("    }")
        appendLine("}")
    }
    return kotlinFile(API, imports, body)
}

fun emitAsyncEndpoint(endpoint: Endpoint): String {
    val pkg = "$API.java"
    val className = endpointClassName(endpoint.name)
    val imports = mutableSetOf(
        "$API.endpoints.$className",
        "$CORE.result.RiotResult",
        "kotlinx.coroutines.CoroutineScope",
        "kotlinx.coroutines.future.future",
        "java.util.concurrent.CompletableFuture",
    )
    val functions = endpoint.operations.map { op ->
        val (path, body, query) = op.params()
        val all = path + listOfNotNull(body) + query
        imports += "$CORE.routes.${op.route.kotlinType}"
        all.forEach { imports += it.type.imports(pkg) }
        op.response?.let { imports += it.imports(pkg) }
        buildString {
            append(op.docs())
            if (query.any { !it.required }) appendLine("    @JvmOverloads")
            appendLine("    public fun ${op.name}Async(")
            appendLine("        route: ${op.route.kotlinType},")
            all.forEach { p ->
                val type = p.type.kotlin()
                if (p.required) appendLine("        ${p.kotlinName}: $type,") else appendLine("        ${p.kotlinName}: $type? = null,")
            }
            appendLine("    ): CompletableFuture<RiotResult<${op.response.kotlinOrUnit()}>> =")
            appendLine("        scope.future { delegate.${op.name}(${(listOf("route") + all.map { it.kotlinName }).joinToString(", ")}) }")
        }
    }
    val body = buildString {
        append(kdoc("${endpoint.name} endpoints for Java consumers. Obtain via [Riot4KAsync.${endpointAccessorName(endpoint.name)}]."))
        appendLine("public class ${className}Async internal constructor(")
        appendLine("    private val scope: CoroutineScope,")
        appendLine("    private val delegate: $className,")
        appendLine(") {")
        append(functions.joinToString("\n"))
        appendLine("}")
    }
    return kotlinFile(pkg, imports, body)
}

fun emitRiot4KAsync(schema: Schema): String {
    val pkg = "$API.java"
    val imports = mutableSetOf(
        "$API.Riot4K",
        "$CORE.config.Riot4KConfig",
        "kotlinx.coroutines.CoroutineScope",
        "kotlinx.coroutines.Dispatchers",
        "kotlinx.coroutines.SupervisorJob",
        "kotlinx.coroutines.cancel",
    )
    val body = buildString {
        append(
            kdoc(
                "Entry point of the SDK for Java consumers: every endpoint method returns a",
                "[java.util.concurrent.CompletableFuture] carrying a",
                "[$CORE.result.RiotResult], so API errors stay typed",
                "values rather than exceptions. Pattern-match the result:",
                "",
                "```java",
                "try (var riot4k = Riot4KAsync.create(apiKey)) {",
                "    var result = riot4k.accountV1()",
                "        .getByRiotIdAsync(RegionalRoute.AMERICAS, \"gameName\", \"tagLine\")",
                "        .join();",
                "    if (result instanceof RiotResult.Success<AccountDto> success) {",
                "        System.out.println(success.getData().getPuuid());",
                "    } else if (result instanceof RiotResult.NotFound) {",
                "        System.out.println(\"No such riot ID\");",
                "    } else if (result instanceof RiotResult.Failure failure) {",
                "        System.out.println(\"Failed with status \" + failure.getStatusCode());",
                "    }",
                "}",
                "```",
                "",
                "Create one instance per API key and share it; [close] cancels in-flight",
                "requests and releases the HTTP engine.",
            ),
        )
        appendLine("public class Riot4KAsync(private val riot4k: Riot4K) : AutoCloseable {")
        appendLine("    public constructor(config: Riot4KConfig) : this(Riot4K(config))")
        appendLine()
        appendLine("    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)")
        schema.endpoints.forEach { e ->
            val acc = endpointAccessorName(e.name)
            appendLine("    private val $acc = ${endpointClassName(e.name)}Async(scope, riot4k.$acc())")
        }
        schema.endpoints.forEach { e ->
            val acc = endpointAccessorName(e.name)
            appendLine()
            appendLine("    /** ${e.name} endpoints. */")
            appendLine("    public fun $acc(): ${endpointClassName(e.name)}Async = $acc")
        }
        appendLine()
        appendLine("    override fun close() {")
        appendLine("        scope.cancel()")
        appendLine("        riot4k.close()")
        appendLine("    }")
        appendLine()
        appendLine("    public companion object {")
        appendLine("        /** Creates a client with default configuration for [apiKey]. */")
        appendLine("        @JvmStatic")
        appendLine("        public fun create(apiKey: String): Riot4KAsync = Riot4KAsync(Riot4KConfig.of(apiKey))")
        appendLine("    }")
        appendLine("}")
    }
    return kotlinFile(pkg, imports, body)
}

private const val JS_FILE_ANNOTATION = "@file:OptIn(ExperimentalJsExport::class)\n"

fun emitJsEndpoint(endpoint: Endpoint): String {
    val pkg = "$API.js"
    val className = endpointClassName(endpoint.name)
    val imports = mutableSetOf(
        "$API.endpoints.$className",
        "kotlinx.coroutines.CoroutineScope",
        "kotlinx.coroutines.promise",
        "kotlin.js.Promise",
    )
    val functions = endpoint.operations.map { op ->
        val (path, body, query) = op.params()
        val all = path + listOfNotNull(body) + query
        all.forEach { p -> if (p.type !is TypeRef.Primitive) imports += p.type.imports(pkg) + p.type.serializerImports() }
        imports += op.response.serializerImports()
        op.response?.let { imports += it.imports(pkg) }
        buildString {
            append(op.docs())
            appendLine("    public fun ${op.name}(")
            appendLine("        route: String,")
            all.forEach { p ->
                val type = p.type.jsParamKotlin()
                when {
                    type == "Any?" -> appendLine("        ${p.kotlinName}: Any?,")
                    p.required -> appendLine("        ${p.kotlinName}: $type,")
                    else -> appendLine("        ${p.kotlinName}: $type? = null,")
                }
            }
            appendLine("    ): Promise<RiotResultJs> = scope.promise {")
            val args = listOf("${op.route.jsParser}(route)") + all.map { p ->
                when {
                    p.type is TypeRef.Primitive && p.type.kotlin == "Long" -> if (p.required) "${p.kotlinName}.toLong()" else "${p.kotlinName}?.toLong()"
                    p.type is TypeRef.Primitive -> p.kotlinName
                    else -> "fromJs(${p.type.serializer()}, ${p.kotlinName})"
                }
            }
            appendLine("        delegate.${op.name}(${args.joinToString(", ")}).toJs(${op.response.serializer()})")
            appendLine("    }")
        }
    }
    val body = buildString {
        append(kdoc("${endpoint.name} endpoints for JavaScript consumers. Obtain via [Riot4KJs.${endpointAccessorName(endpoint.name)}]."))
        appendLine("@JsExport")
        appendLine("public class ${className}Js internal constructor(")
        appendLine("    private val scope: CoroutineScope,")
        appendLine("    private val delegate: $className,")
        appendLine(") {")
        append(functions.joinToString("\n"))
        appendLine("}")
    }
    return kotlinFile(pkg, imports, body, JS_FILE_ANNOTATION)
}

fun emitRiot4KJs(schema: Schema): String {
    val pkg = "$API.js"
    val imports = mutableSetOf(
        "$API.Riot4K",
        "$CORE.config.Riot4KConfig",
        "kotlinx.coroutines.CoroutineScope",
        "kotlinx.coroutines.SupervisorJob",
        "kotlinx.coroutines.cancel",
    )
    val body = buildString {
        append(
            kdoc(
                "Entry point of the SDK for JavaScript/TypeScript consumers. Create one",
                "instance per API key and share it; call [close] when done to release the",
                "HTTP engine and cancel in-flight requests.",
            ),
        )
        appendLine("@JsExport")
        appendLine("public class Riot4KJs(")
        appendLine("    apiKey: String,")
        appendLine("    baseUrlTemplate: String? = null,")
        appendLine("    maxRetries: Int? = null,")
        appendLine(") {")
        appendLine("    private val riot4k: Riot4K = Riot4K(")
        appendLine("        Riot4KConfig.Builder(apiKey)")
        appendLine("            .apply {")
        appendLine("                baseUrlTemplate?.let { baseUrlTemplate(it) }")
        appendLine("                maxRetries?.let { maxRetries(it) }")
        appendLine("            }")
        appendLine("            .build(),")
        appendLine("    )")
        appendLine("    private val scope = CoroutineScope(SupervisorJob())")
        schema.endpoints.forEach { e ->
            val acc = endpointAccessorName(e.name)
            appendLine("    private val $acc = ${endpointClassName(e.name)}Js(scope, riot4k.$acc())")
        }
        schema.endpoints.forEach { e ->
            val acc = endpointAccessorName(e.name)
            appendLine()
            appendLine("    /** ${e.name} endpoints. */")
            appendLine("    public fun $acc(): ${endpointClassName(e.name)}Js = $acc")
        }
        appendLine()
        appendLine("    /** Cancels in-flight requests and releases the underlying HTTP engine. */")
        appendLine("    public fun close() {")
        appendLine("        scope.cancel()")
        appendLine("        riot4k.close()")
        appendLine("    }")
        appendLine("}")
    }
    return kotlinFile(pkg, imports, body, JS_FILE_ANNOTATION)
}

fun emitRoutes(routes: RoutesTable): Map<String, String> {
    val pkg = "$CORE.routes"
    fun constName(subdomain: String) = subdomain.uppercase()
    fun entryDoc(e: RouteEntry) = kdoc(e.description, indent = "    ")
    val regional = kotlinFile(
        pkg,
        emptyList(),
        buildString {
            append(
                kdoc(
                    "Regional routing values, used by account-v1, match-v5, LoR, Riftbound content,",
                    "and tournament endpoints.",
                ),
            )
            appendLine("public enum class RegionalRoute(override val subdomain: String) : Route {")
            routes.regional.forEach { e ->
                append(entryDoc(e))
                if (e.deprecated) appendLine("    @Deprecated(\"Deprecated by Riot.\")")
                appendLine("    ${constName(e.subdomain)}(\"${e.subdomain}\"),")
            }
            appendLine("}")
        },
    )
    val platform = kotlinFile(
        pkg,
        emptyList(),
        buildString {
            append(
                kdoc(
                    "Platform (shard) routing values, used by per-platform endpoints such as",
                    "summoner-v4 and league-v4. [regional] is the regional cluster serving each",
                    "platform for match-v5 and account-v1; [regionalLor] the one for LoR.",
                ),
            )
            appendLine("public enum class PlatformRoute(")
            appendLine("    override val subdomain: String,")
            appendLine("    public val regional: RegionalRoute,")
            appendLine("    public val regionalLor: RegionalRoute,")
            appendLine("    /** Region identifier used by the tournament endpoints, if any. */")
            appendLine("    public val tournamentRegion: String?,")
            appendLine(") : Route {")
            routes.platform.forEach { e ->
                append(entryDoc(e))
                if (e.deprecated) appendLine("    @Deprecated(\"Deprecated by Riot.\")")
                val regional = "RegionalRoute.${constName(requireNotNull(e.regionalRoute) { "${e.subdomain} has no regionalRoute" })}"
                val lor = "RegionalRoute.${constName(e.regionalRouteLor ?: e.regionalRoute!!)}"
                val tr = e.tournamentRegion?.let { "\"$it\"" } ?: "null"
                appendLine("    ${constName(e.subdomain)}(\"${e.subdomain}\", $regional, $lor, $tr),")
            }
            appendLine("    ;")
            appendLine()
            appendLine("    public fun toRegional(): RegionalRoute = regional")
            appendLine("}")
        },
    )
    val valPlatform = kotlinFile(
        pkg,
        emptyList(),
        buildString {
            append(kdoc("Valorant platform routing values, used by the val-* endpoints."))
            appendLine("public enum class ValPlatformRoute(override val subdomain: String) : Route {")
            routes.valPlatform.forEach { e ->
                append(entryDoc(e))
                if (e.deprecated) appendLine("    @Deprecated(\"Deprecated by Riot.\")")
                appendLine("    ${constName(e.subdomain)}(\"${e.subdomain}\"),")
            }
            appendLine("}")
        },
    )
    return mapOf("RegionalRoute.kt" to regional, "PlatformRoute.kt" to platform, "ValPlatformRoute.kt" to valPlatform)
}

fun emitReadmeTable(schema: Schema): String = buildString {
    appendLine("| API Endpoint | Game | Methods | JVM | Android | iOS | macOS | Linux | JS |")
    appendLine("| ------------ | ---- | ------: | --- | ------- | --- | ----- | ----- | -- |")
    schema.endpoints.forEach { e ->
        appendLine("| `${e.name}` | ${gameOf(e.name)} | ${e.operations.size} | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |")
    }
}
