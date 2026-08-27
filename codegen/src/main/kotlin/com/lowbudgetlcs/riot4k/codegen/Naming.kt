package com.lowbudgetlcs.riot4k.codegen

const val BASE_PACKAGE = "com.lowbudgetlcs.riot4k"

/** `champion-mastery-v4` → `ChampionMasteryV4`. */
fun endpointClassName(endpoint: String): String =
    endpoint.split('-').joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }

/** `champion-mastery-v4` → `championMasteryV4`. */
fun endpointAccessorName(endpoint: String): String = endpointClassName(endpoint).replaceFirstChar(Char::lowercaseChar)

/** `champion-mastery-v4` → `models.championmastery.v4`. */
fun modelsPackage(endpoint: String): String {
    val version = endpoint.substringAfterLast('-')
    val name = endpoint.substringBeforeLast('-').replace("-", "")
    return "$BASE_PACKAGE.models.$name.$version"
}

fun kotlinPropertyName(jsonName: String): String {
    if (jsonName.matches(IDENTIFIER) && jsonName !in HARD_KEYWORDS) return jsonName
    val camel = jsonName.split('-', ' ').filter { it.isNotEmpty() }
        .mapIndexed { i, part -> if (i == 0) part else part.replaceFirstChar(Char::uppercaseChar) }
        .joinToString("")
        .filter { it.isLetterOrDigit() || it == '_' }
    return if (camel.first().isDigit()) "n$camel" else camel
}

/** Property names valid in TypeScript without quoting. */
fun tsPropertyName(jsonName: String): String =
    if (jsonName.matches(IDENTIFIER)) jsonName else "\"$jsonName\""

private val IDENTIFIER = Regex("[A-Za-z_][A-Za-z0-9_]*")
private val HARD_KEYWORDS = setOf(
    "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface", "is",
    "null", "object", "package", "return", "super", "this", "throw", "true", "try", "typealias", "typeof",
    "val", "var", "when", "while",
)

fun gameOf(endpoint: String): String = when {
    endpoint.startsWith("account") -> "Riot Account"
    endpoint.startsWith("riftbound") -> "Riftbound"
    endpoint.startsWith("lor-") -> "Legends of Runeterra"
    endpoint.startsWith("tft-") || endpoint.startsWith("spectator-tft") -> "Teamfight Tactics"
    endpoint.startsWith("val-") -> "Valorant"
    else -> "League of Legends"
}
