import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    sourceSets {
        jvmMain.dependencies {
            implementation(projects.composeApp)
            implementation(projects.shared.data)
            implementation(compose.desktop.currentOs)
            implementation(project.dependencies.platform(libs.koin.bom))
            implementation(libs.koin.core)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.kotlinx.coroutines.swing)
            implementation(libs.kotlinx.serialization.json)
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.verto.desktop.MainKt"
        // Packaging needs a JDK that ships jpackage; Android Studio's bundled one doesn't. Pass one with
        // -Pverto.packageJdk=/path/to/jdk/Contents/Home when building the .dmg.
        providers.gradleProperty("verto.packageJdk").orNull?.let { javaHome = it }
        nativeDistributions {
            targetFormats(TargetFormat.Dmg)
            packageName = "Verto"
            packageVersion = "1.0.0"
            // From suggestRuntimeModules, plus jdk.crypto.ec: the API's TLS needs elliptic-curve ciphers,
            // which a trimmed runtime leaves out and `gradlew run` never shows.
            modules("java.instrument", "java.management", "java.prefs", "jdk.unsupported", "jdk.crypto.ec")
            macOS {
                bundleID = "com.verto.desktop"
                iconFile.set(project.file("Verto.icns"))
            }
        }
    }
}
