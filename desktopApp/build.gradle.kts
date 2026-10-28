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

// Builds the app and puts it in /Applications, replacing the installed one, so updating is one command:
// ./gradlew :desktopApp:installMac -Pverto.packageJdk=...  (packageDmg only builds the .dmg; it installs nothing).
tasks.register<Exec>("installMac") {
    group = "distribution"
    description = "Quits Verto if it's running and installs the freshly built Verto.app in /Applications."
    dependsOn("createDistributable")
    val built = layout.buildDirectory.dir("compose/binaries/main/app/Verto.app")
    // Closing the window leaves Verto in the menu bar, so it is quit for real before its files are replaced.
    commandLine(
        "sh", "-c",
        "osascript -e 'quit app \"Verto\"' >/dev/null 2>&1; sleep 1; " +
            "rm -rf /Applications/Verto.app && ditto \"\$0\" /Applications/Verto.app && echo 'Verto atualizado em /Applications'",
        built.get().asFile.absolutePath,
    )
}
