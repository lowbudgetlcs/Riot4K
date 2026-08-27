plugins {
    alias(libs.plugins.kotlinJvm)
    application
}

dependencies {
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.kotlinx.serialization.json)
    runtimeOnly(libs.slf4j.simple)
}

application {
    mainClass = "com.lowbudgetlcs.riot4k.mockserver.MainKt"
}

kotlin {
    jvmToolchain(21)
}
