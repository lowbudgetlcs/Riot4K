package com.lowbudgetlcs.riot4k.codegen

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

private const val PACKAGE_DIR = "com/lowbudgetlcs/riot4k"

fun main(args: Array<String>) {
    val root = Path.of(args.firstOrNull() ?: ".").toAbsolutePath().normalize()
    val schema = Schema.load(root.resolve("schema"))

    val outputs = linkedMapOf<Path, String>()
    val models = root.resolve("riot4k-models/src/commonMain/generated/kotlin")
    val api = root.resolve("riot4k-api/src/commonMain/generated/kotlin/$PACKAGE_DIR/api")
    val java = root.resolve("riot4k-api/src/jvmMain/generated/kotlin/$PACKAGE_DIR/api/java")
    val js = root.resolve("riot4k-api/src/jsMain/generated/kotlin/$PACKAGE_DIR/api/js")
    val core = root.resolve("riot4k-core/src/commonMain/generated/kotlin/$PACKAGE_DIR/core/routes")

    schema.endpoints.forEach { endpoint ->
        val pkgDir = modelsPackage(endpoint.name).replace('.', '/')
        endpoint.dtos.forEach { dto -> outputs[models.resolve("$pkgDir/${dto.name}.kt")] = emitDto(dto) }
        if (endpoint.operations.isEmpty()) return@forEach
        val cls = endpointClassName(endpoint.name)
        outputs[api.resolve("endpoints/$cls.kt")] = emitEndpoint(endpoint)
        outputs[java.resolve("${cls}Async.kt")] = emitAsyncEndpoint(endpoint)
        outputs[js.resolve("${cls}Js.kt")] = emitJsEndpoint(endpoint)
    }
    outputs[api.resolve("Riot4K.kt")] = emitRiot4K(schema)
    outputs[java.resolve("Riot4KAsync.kt")] = emitRiot4KAsync(schema)
    outputs[js.resolve("Riot4KJs.kt")] = emitRiot4KJs(schema)
    emitRoutes(schema.routes).forEach { (name, content) -> outputs[core.resolve(name)] = content }
    emitTypeScript(schema).forEach { (name, content) -> outputs[root.resolve("riot4k-ts/src/generated/$name")] = content }

    listOf(
        root.resolve("riot4k-models/src/commonMain/generated"),
        root.resolve("riot4k-api/src/commonMain/generated"),
        root.resolve("riot4k-api/src/jvmMain/generated"),
        root.resolve("riot4k-api/src/jsMain/generated"),
        root.resolve("riot4k-core/src/commonMain/generated"),
        root.resolve("riot4k-ts/src/generated"),
    ).forEach(::deleteRecursively)

    outputs.forEach { (path, content) ->
        path.parent.createDirectories()
        path.writeText(content)
    }
    updateReadme(root.resolve("README.md"), emitReadmeTable(schema))

    val ops = schema.endpoints.sumOf { it.operations.size }
    println("Generated ${outputs.size} files: ${schema.endpoints.size} endpoints, $ops operations, ${schema.dtos.size} DTOs (schema ${schema.hash})")
}

private fun deleteRecursively(dir: Path) {
    if (!dir.exists()) return
    Files.walk(dir).sorted(Comparator.reverseOrder()).forEach(Files::delete)
}

private fun updateReadme(readme: Path, table: String) {
    val text = readme.readText()
    val start = text.indexOf("| API Endpoint")
    require(start >= 0) { "README.md has no coverage table" }
    var end = start
    while (end < text.length) {
        val lineEnd = text.indexOf('\n', end).let { if (it < 0) text.length else it + 1 }
        if (!text.substring(end, lineEnd).startsWith("|")) break
        end = lineEnd
    }
    readme.writeText(text.substring(0, start) + table + text.substring(end))
}
