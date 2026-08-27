pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "riot4k"
includeBuild("codegen")
include(":riot4k-core")
include(":riot4k-models")
include(":riot4k-api")
