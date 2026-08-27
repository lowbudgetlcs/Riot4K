plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.kotlin.plugin.serialization)
    application
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.kotlin.test)
}

application {
    mainClass.set("com.lowbudgetlcs.riot4k.codegen.MainKt")
}

tasks.named<JavaExec>("run") {
    args(rootDir.parentFile.absolutePath)
}

tasks.test {
    useJUnitPlatform()
}
