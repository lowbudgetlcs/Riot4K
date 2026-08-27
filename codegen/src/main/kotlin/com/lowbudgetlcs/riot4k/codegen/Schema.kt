package com.lowbudgetlcs.riot4k.codegen

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import kotlin.io.path.readText

sealed interface TypeRef {
    data class Primitive(val kotlin: String, val ts: String) : TypeRef
    data class ListOf(val item: TypeRef) : TypeRef
    data class MapOf(val key: TypeRef, val value: TypeRef) : TypeRef
    data class Ref(val endpoint: String, val name: String) : TypeRef
    data object Untyped : TypeRef
}

enum class RouteKind(val kotlinType: String, val jsParser: String) {
    REGIONAL("RegionalRoute", "regionalRoute"),
    PLATFORM("PlatformRoute", "platformRoute"),
    VAL_PLATFORM("ValPlatformRoute", "valPlatformRoute"),
}

data class Property(
    val jsonName: String,
    val type: TypeRef,
    val required: Boolean,
    val description: String?,
)

data class Dto(
    val endpoint: String,
    val name: String,
    val description: String?,
    val properties: List<Property>,
)

data class Parameter(
    val name: String,
    val type: TypeRef,
    val required: Boolean,
    val description: String?,
    val enumValues: List<String>,
)

data class Operation(
    val id: String,
    val endpoint: String,
    val httpMethod: String,
    val path: String,
    val summary: String,
    val description: String?,
    val docsUrl: String?,
    val route: RouteKind,
    val pathParams: List<Parameter>,
    val queryParams: List<Parameter>,
    val body: TypeRef?,
    val response: TypeRef?,
    val nullable404: Boolean,
    val platformsAvailable: List<String>,
) {
    val name: String get() = id.substringAfter('.')
    val pathSegments: List<String> get() = path.trim('/').split('/')
}

data class Endpoint(val name: String, val operations: List<Operation>, val dtos: List<Dto>)

data class RouteEntry(
    val subdomain: String,
    val id: Int,
    val description: String,
    val deprecated: Boolean,
    val regionalRoute: String?,
    val regionalRouteLor: String?,
    val tournamentRegion: String?,
    val altName: String?,
)

data class RoutesTable(
    val regional: List<RouteEntry>,
    val platform: List<RouteEntry>,
    val valPlatform: List<RouteEntry>,
)

class Schema(val endpoints: List<Endpoint>, val routes: RoutesTable, val hash: String) {
    val dtos: Map<TypeRef.Ref, Dto> = endpoints.flatMap { it.dtos }.associateBy { TypeRef.Ref(it.endpoint, it.name) }

    companion object {
        fun load(schemaDir: Path): Schema {
            val json = Json { ignoreUnknownKeys = true }
            val spec = json.parseToJsonElement(schemaDir.resolve("openapi-3.0.0.json").readText()).jsonObject
            val routes = json.parseToJsonElement(schemaDir.resolve("routesTable.json").readText()).jsonObject
            val hash = schemaDir.resolve("hash.txt").readText().trim()
            return Schema(parseEndpoints(spec), parseRoutes(routes), hash)
        }

        private fun parseEndpoints(spec: JsonObject): List<Endpoint> {
            val dtos = spec["components"]!!.jsonObject["schemas"]!!.jsonObject
                .filterKeys { it.contains('.') }
                .map { (key, value) -> parseDto(key.substringBefore('.'), key.substringAfter('.'), value.jsonObject) }
                .groupBy { it.endpoint }
            val operations = spec["paths"]!!.jsonObject.flatMap { (path, item) ->
                item.jsonObject
                    .filterKeys { it in HTTP_METHODS }
                    .map { (method, op) -> parseOperation(path, method, op.jsonObject) }
            }.groupBy { it.endpoint }
            return (operations.keys + dtos.keys).sorted().map { name ->
                Endpoint(name, operations[name].orEmpty(), dtos[name].orEmpty().sortedBy { it.name })
            }
        }

        private fun parseDto(endpoint: String, name: String, obj: JsonObject): Dto {
            val required = obj["required"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty()
            val properties = obj["properties"]?.jsonObject.orEmpty().map { (propName, prop) ->
                val p = prop.jsonObject
                Property(propName, parseType(p), propName in required, p.text("description"))
            }
            return Dto(endpoint, name, obj.text("description"), properties)
        }

        private fun parseOperation(path: String, method: String, op: JsonObject): Operation {
            val params = op["parameters"]?.jsonArray?.map { it.jsonObject }.orEmpty()
            fun param(p: JsonObject): Parameter {
                val schema = p["schema"]!!.jsonObject
                return Parameter(
                    name = p.text("name")!!,
                    type = parseType(schema),
                    required = p["required"]?.jsonPrimitive?.boolean ?: false,
                    description = p.text("description"),
                    enumValues = schema["enum"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(),
                )
            }
            val pathParams = params.filter { it.text("in") == "path" }.map(::param)
            val orderedPathParams = PATH_PARAM_REGEX.findAll(path).map { m -> m.groupValues[1] }
                .map { n -> pathParams.first { it.name == n } }.toList()
            val queryParams = params.filter { it.text("in") == "query" }.map(::param)
            val responseSchema = op["responses"]!!.jsonObject["200"]!!.jsonObject["content"]
                ?.jsonObject?.get("application/json")?.jsonObject?.get("schema")?.jsonObject
            val bodySchema = op["requestBody"]?.jsonObject?.get("content")
                ?.jsonObject?.get("application/json")?.jsonObject?.get("schema")?.jsonObject
            return Operation(
                id = op.text("operationId")!!,
                endpoint = op.text("x-endpoint")!!,
                httpMethod = method.uppercase(),
                path = path,
                summary = op.text("summary") ?: op.text("operationId")!!,
                description = op.text("description")?.takeIf { it != op.text("summary") },
                docsUrl = op["externalDocs"]?.jsonObject?.text("url"),
                route = when (val r = op.text("x-route-enum")) {
                    "regional" -> RouteKind.REGIONAL
                    "platform" -> RouteKind.PLATFORM
                    "val-platform" -> RouteKind.VAL_PLATFORM
                    else -> error("Unknown x-route-enum '$r' on ${op.text("operationId")}")
                },
                pathParams = orderedPathParams,
                queryParams = queryParams,
                body = bodySchema?.let(::parseType),
                response = responseSchema?.let(::parseType),
                nullable404 = op["x-nullable-404"]?.jsonPrimitive?.boolean ?: false,
                platformsAvailable = op["x-platforms-available"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(),
            )
        }

        private fun parseType(schema: JsonObject): TypeRef {
            schema.text("\$ref")?.let { ref ->
                val key = ref.substringAfterLast('/')
                return TypeRef.Ref(key.substringBefore('.'), key.substringAfter('.'))
            }
            return when (schema.text("type")) {
                "string" -> TypeRef.Primitive("String", "string")
                "boolean" -> TypeRef.Primitive("Boolean", "boolean")
                "integer" -> if (schema.text("format") == "int64") {
                    TypeRef.Primitive("Long", "number")
                } else {
                    TypeRef.Primitive("Int", "number")
                }
                "number" -> if (schema.text("format") == "float") {
                    TypeRef.Primitive("Float", "number")
                } else {
                    TypeRef.Primitive("Double", "number")
                }
                "array" -> TypeRef.ListOf(parseType(schema["items"]!!.jsonObject))
                "object" -> {
                    val values = schema["additionalProperties"]?.jsonObject ?: return TypeRef.Untyped
                    val key = schema["x-key"]?.jsonObject?.let(::parseType) ?: TypeRef.Primitive("String", "string")
                    TypeRef.MapOf(key, parseType(values))
                }
                else -> TypeRef.Untyped
            }
        }

        private fun parseRoutes(table: JsonObject): RoutesTable {
            fun entries(key: String): List<RouteEntry> = table[key]!!.jsonObject.map { (subdomain, v) ->
                val o = v.jsonObject
                RouteEntry(
                    subdomain = subdomain,
                    id = o["id"]!!.jsonPrimitive.content.toInt(),
                    description = o.text("description").orEmpty(),
                    deprecated = o["deprecated"]?.jsonPrimitive?.boolean ?: false,
                    regionalRoute = o.text("regionalRoute"),
                    regionalRouteLor = o.text("regionalRouteLor"),
                    tournamentRegion = o.text("tournamentRegion"),
                    altName = o.text("altName"),
                )
            }
            return RoutesTable(entries("regional"), entries("platform"), entries("val-platform"))
        }

        private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

        private val HTTP_METHODS = setOf("get", "post", "put", "delete", "patch")
        private val PATH_PARAM_REGEX = Regex("\\{([^}]+)}")
    }
}
