plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.plugin.kotlin)
    implementation(libs.plugin.android)
    implementation(libs.plugin.detekt)
    implementation(libs.plugin.ktlint)
    implementation(libs.plugin.dokka)
    implementation(libs.plugin.publish)
    implementation(libs.plugin.serialization)
}