import com.android.build.api.dsl.androidLibrary
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    iosArm64()
    iosSimulatorArm64()
    macosArm64()
    linuxX64()
    androidLibrary {
        namespace = "com.lowbudgetlcs." + project.name.replace('-', '.')
        withHostTestBuilder {}.configure {}
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
        compileSdk = catalog.findVersion("android-compileSdk").get().toString().toInt()
        minSdk = catalog.findVersion("android-minSdk").get().toString().toInt()
    }
    js {
        compilerOptions {
            target.set("es2015")
        }
        nodejs {
            testTask {
                useMocha { timeout = "60s" }
            }
        }
        useEsModules()
    }
    sourceSets {
        commonTest {
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}

group = "com.lowbudgetlcs"
version = providers.gradleProperty("riot4k.version").get()